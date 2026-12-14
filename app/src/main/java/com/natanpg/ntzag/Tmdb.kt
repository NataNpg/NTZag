package com.natanpg.ntzag

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/** Capa/fundo/nota do TMDB para um título da lista. */
data class TmdbArt(
    val tmdbId: Int,
    val isTv: Boolean,
    val poster: String?,
    val backdrop: String?,
    val vote: Double?,
)

data class TmdbDetails(
    val overview: String?,
    val genres: List<String>,
    val runtimeMin: Int?,
    val releaseDate: String?,
    val vote: Double?,
    val cast: List<String>,
    val director: String?,
    val imdbId: String?,
    val seasons: Int?,
    val tagline: String?,
)

data class TmdbEpisode(
    val episode: Int,
    val name: String?,
    val overview: String?,
    val still: String?,
    val runtimeMin: Int?,
)

/**
 * Busca capas originais, sinopse e notas no TMDB (themoviedb.org).
 * Precisa de uma chave (grátis) — sem ela, o app continua usando as capas do painel.
 * O IMDb não tem API pública: o código IMDb de cada título vem do próprio TMDB.
 */
object Tmdb {
    private const val API = "https://api.themoviedb.org/3"
    private const val IMG = "https://image.tmdb.org/t/p/"
    private const val LANG = "pt-BR"

    @Volatile private var key: String = ""
    private lateinit var cache: SharedPreferences
    private val mem = ConcurrentHashMap<String, TmdbArt?>()
    private val detailsMem = ConcurrentHashMap<String, TmdbDetails?>()
    private val seasonMem = ConcurrentHashMap<String, List<TmdbEpisode>>()
    private val gate = Semaphore(6)

    fun init(context: Context, apiKey: String) {
        cache = context.getSharedPreferences("tmdb_cache", Context.MODE_PRIVATE)
        setKey(apiKey)
    }

    fun setKey(apiKey: String) {
        val k = apiKey.trim()
        if (k != key) {
            key = k
            mem.clear()
        }
    }

    val enabled: Boolean get() = key.isNotBlank()

    fun posterUrl(path: String?, size: String = "w342") = path?.let { IMG + size + it }
    fun backdropUrl(path: String?, size: String = "w1280") = path?.let { IMG + size + it }

    // ---------- limpeza do nome ----------

    private val prefixRegex = Regex("^\\s*(\\|[^|]{1,6}\\||\\[[^\\]]{1,12}\\]|[A-Z]{2,3}\\s*[★☆:|\\-•◆♦]|[★☆◆♦])\\s*")
    private val bracketRegex = Regex("\\[[^\\]]*\\]")
    private val parenNoiseRegex = Regex("(?i)\\((leg|dub|legendado|dublado|nacional|dual|4k|hd|fhd|uhd|l|d)\\)")
    private val yearRegex = Regex("[\\(\\[]?\\b(19[2-9]\\d|20[0-3]\\d)\\b[\\)\\]]?")
    private val noiseRegex = Regex(
        "(?i)\\b(4k|uhd|fhd|hd|sd|hdr10\\+?|hdr|dv|dolby\\s*vision|h\\.?26[45]|hevc|x26[45]|1080p|720p|2160p|480p|" +
            "dublado|legendado|dual\\s*[áa]udio|dub|leg|nacional|cinema|cam|ts|hdcam|imax|remux|web[- ]?dl|bluray|" +
            "vers[ãa]o estendida|extended|director'?s cut)\\b"
    )
    private val seRegex = Regex("(?i)\\bS\\d{1,2}\\s*[\\. ]?E\\d{1,3}\\b|\\b\\d{1,2}x\\d{1,3}\\b|\\b(temporada|season)\\s*\\d+")

    /** "BR ★ Pedro Páramo 4K [DV][HDR] (2024)" → ("Pedro Páramo", 2024) */
    fun cleanTitle(raw: String): Pair<String, Int?> {
        var s = raw
        repeat(3) { s = s.replace(prefixRegex, "") }
        val year = yearRegex.findAll(s).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { s.replace(yearRegex, "").isNotBlank() }
        s = s.replace(bracketRegex, " ")
            .replace(parenNoiseRegex, " ")
            .replace(seRegex, " ")
            .replace(yearRegex, " ")
            .replace(noiseRegex, " ")
            .replace(Regex("[¹²³⁴⁵⁶⁷⁸⁹⁰]"), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '–', ':', '|', '★', '•', '.', ',', '(', ')')
        return (s.ifBlank { raw.trim() }) to year
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace(Regex("[^a-z0-9]"), "")

    // ---------- busca ----------

    private fun get(path: String, params: String = ""): JSONObject? {
        val k = key
        if (k.isBlank()) return null
        val bearer = k.startsWith("eyJ")
        val sep = if (path.contains('?')) '&' else '?'
        val url = API + path + sep + "language=$LANG" + params + if (bearer) "" else "&api_key=$k"
        val req = Request.Builder().url(url).apply {
            if (bearer) header("Authorization", "Bearer $k")
            header("Accept", "application/json")
        }.build()
        Net.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return JSONObject(resp.body?.string() ?: return null)
        }
    }

    /** Capa/fundo/nota para um item da lista. Usa cache em disco; null se não achar. */
    suspend fun art(item: Channel): TmdbArt? {
        if (!enabled) return null
        val isTv = item.mediaType == MediaType.SERIES
        val (title, year) = cleanTitle(item.name)
        val ck = (if (isTv) "t|" else "m|") + norm(title) + "|" + (year ?: "")
        if (mem.containsKey(ck)) return mem[ck]
        readCache(ck)?.let { cached ->
            val v = cached.getOrNull()
            mem[ck] = v
            return v
        }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                val found = runCatching { search(title, year, isTv) }.getOrElse { return@withPermit null }
                writeCache(ck, found)
                mem[ck] = found
                found
            }
        }
    }

    private fun search(title: String, year: Int?, isTv: Boolean): TmdbArt? {
        val q = URLEncoder.encode(title, "UTF-8")
        val path = if (isTv) "/search/tv" else "/search/movie"
        var results = get(path, "&query=$q&include_adult=false")?.optJSONArray("results") ?: return null
        if (results.length() == 0 && title.contains(':')) {
            val q2 = URLEncoder.encode(title.substringBefore(':'), "UTF-8")
            results = get(path, "&query=$q2&include_adult=false")?.optJSONArray("results") ?: return null
        }
        if (results.length() == 0) return null
        val target = norm(title)
        var best: JSONObject? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 0 until minOf(results.length(), 10)) {
            val r = results.getJSONObject(i)
            val names = listOf(r.optString(if (isTv) "name" else "title"), r.optString(if (isTv) "original_name" else "original_title")).map(::norm)
            val date = r.optString(if (isTv) "first_air_date" else "release_date")
            val ry = date.take(4).toIntOrNull()
            var score = 0.0
            if (names.any { it == target }) score += 4 else if (names.any { it.startsWith(target) || target.startsWith(it) }) score += 1.5
            if (year != null && ry != null) score += when (kotlin.math.abs(year - ry)) { 0 -> 3.0; 1 -> 1.5; else -> -1.0 }
            if (r.optString("poster_path").isNotBlank()) score += 0.5
            score += minOf(r.optDouble("popularity", 0.0), 200.0) / 200.0
            score -= i * 0.15
            if (score > bestScore) { bestScore = score; best = r }
        }
        val r = best ?: return null
        return TmdbArt(
            tmdbId = r.optInt("id"),
            isTv = isTv,
            poster = r.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
            backdrop = r.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" },
            vote = r.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
        )
    }

    suspend fun details(art: TmdbArt): TmdbDetails? {
        val ck = (if (art.isTv) "tv" else "mv") + art.tmdbId
        if (detailsMem.containsKey(ck)) return detailsMem[ck]
        return withContext(Dispatchers.IO) {
            val d = runCatching {
                val path = (if (art.isTv) "/tv/" else "/movie/") + art.tmdbId
                val j = get(path, "&append_to_response=credits,external_ids") ?: return@runCatching null
                var overview = j.optString("overview").takeIf { it.isNotBlank() }
                if (overview == null) {
                    // sem sinopse em português: pega a em inglês
                    overview = runCatching {
                        val en = Request.Builder().url("$API$path?language=en-US" + if (key.startsWith("eyJ")) "" else "&api_key=$key")
                            .apply { if (key.startsWith("eyJ")) header("Authorization", "Bearer $key") }.build()
                        Net.client.newCall(en).execute().use { r -> JSONObject(r.body?.string() ?: "{}").optString("overview").takeIf { it.isNotBlank() } }
                    }.getOrNull()
                }
                val genres = j.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("name") } } ?: emptyList()
                val credits = j.optJSONObject("credits")
                val cast = credits?.optJSONArray("cast")?.let { a -> (0 until minOf(a.length(), 6)).map { a.getJSONObject(it).optString("name") } } ?: emptyList()
                val director = credits?.optJSONArray("crew")?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("job") == "Director" }?.optString("name")
                } ?: j.optJSONArray("created_by")?.let { a -> (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("name") }.ifBlank { null } }
                TmdbDetails(
                    overview = overview,
                    genres = genres,
                    runtimeMin = if (art.isTv) j.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 } else j.optInt("runtime").takeIf { it > 0 },
                    releaseDate = j.optString(if (art.isTv) "first_air_date" else "release_date").takeIf { it.isNotBlank() },
                    vote = j.optDouble("vote_average", 0.0).takeIf { it > 0 },
                    cast = cast,
                    director = director,
                    imdbId = j.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.startsWith("tt") }
                        ?: j.optString("imdb_id").takeIf { it.startsWith("tt") },
                    seasons = if (art.isTv) j.optInt("number_of_seasons").takeIf { it > 0 } else null,
                    tagline = j.optString("tagline").takeIf { it.isNotBlank() },
                )
            }.getOrNull()
            detailsMem[ck] = d
            d
        }
    }

    suspend fun season(tvId: Int, season: Int): List<TmdbEpisode> {
        val ck = "$tvId|$season"
        seasonMem[ck]?.let { return it }
        return withContext(Dispatchers.IO) {
            val list = runCatching {
                val j = get("/tv/$tvId/season/$season") ?: return@runCatching emptyList()
                val a = j.optJSONArray("episodes") ?: return@runCatching emptyList()
                (0 until a.length()).map { i ->
                    val e = a.getJSONObject(i)
                    TmdbEpisode(
                        episode = e.optInt("episode_number"),
                        name = e.optString("name").takeIf { it.isNotBlank() },
                        overview = e.optString("overview").takeIf { it.isNotBlank() },
                        still = e.optString("still_path").takeIf { it.isNotBlank() && it != "null" },
                        runtimeMin = e.optInt("runtime").takeIf { it > 0 },
                    )
                }
            }.getOrElse { emptyList() }
            if (list.isNotEmpty()) seasonMem[ck] = list
            list
        }
    }

    /** Testa se a chave funciona (usado na tela de Configurações). */
    suspend fun testKey(k: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bearer = k.startsWith("eyJ")
            val req = Request.Builder().url("$API/configuration" + if (bearer) "" else "?api_key=$k")
                .apply { if (bearer) header("Authorization", "Bearer $k") }.build()
            Net.client.newCall(req).execute().use { it.isSuccessful }
        }.getOrElse { false }
    }

    // ---------- cache em disco ----------
    // valor: "id|tv|poster|backdrop|vote" ou "-|<quando>" (não achou; tenta de novo depois de 7 dias)

    private fun readCache(k: String): Result<TmdbArt?>? {
        if (!::cache.isInitialized) return null
        val v = cache.getString(k, null) ?: return null
        val p = v.split('|')
        if (p[0] == "-") {
            val ts = p.getOrNull(1)?.toLongOrNull() ?: 0L
            return if (System.currentTimeMillis() - ts < 7L * 24 * 3600 * 1000) Result.success(null) else null
        }
        return runCatching {
            TmdbArt(p[0].toInt(), p[1] == "1", p[2].ifBlank { null }, p[3].ifBlank { null }, p[4].toDoubleOrNull())
        }
    }

    private fun writeCache(k: String, a: TmdbArt?) {
        if (!::cache.isInitialized) return
        val v = if (a == null) "-|${System.currentTimeMillis()}"
        else "${a.tmdbId}|${if (a.isTv) 1 else 0}|${a.poster ?: ""}|${a.backdrop ?: ""}|${a.vote ?: ""}"
        cache.edit().putString(k, v).apply()
    }

    fun clearCache() {
        mem.clear(); detailsMem.clear(); seasonMem.clear()
        if (::cache.isInitialized) cache.edit().clear().apply()
    }
}
