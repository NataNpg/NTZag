package com.natanpg.ntzag

/** Tipo de conteúdo de um item: canal ao vivo, filme (VOD) ou série. */
enum class MediaType { LIVE, MOVIE, SERIES }

/**
 * Nome de categoria que indica filme/VOD mesmo sem a palavra "filme" no grupo — muitos
 * painéis (M3U e Xtream) organizam filmes por gênero (Drama, Ação, Terror, UHD|4K...) em
 * vez de marcar explicitamente como "Filmes". Usado tanto pelo parser M3U quanto pelo Xtream.
 */
internal val movieGenreGroupRegex = Regex(
    "(?i)\\b(drama|com[ée]dia|a[çc][ãa]o|terror|animac?[ãa]o|document[áa]rio|suspense|romance|" +
        "fic[çc][ãa]o\\s*cient[íi]fica|crime|fantasia|lan[çc]amentos|uhd|legendados?|dublados?|faroeste|guerra|fam[íi]lia|nacionais|reels|shorts|infantil|aventura|musicais?|biografia)\\b"
)

/** Categoria que já se declara canal ao vivo (ex: "CANAIS | UHD 4K") — nunca reclassifica como filme/série,
 * mesmo que também bata com uma palavra de gênero (ex: "uhd"). Essa checagem tem prioridade. */
internal val liveChannelCategoryRegex = Regex("(?i)\\bcanais?\\b")

/** Nome "puro de canal": um nome curto seguido só da qualidade (FHD/HD/SD/4K/UHD), às vezes com um
 * numerozinho sobrescrito pra diferenciar duplicatas (ex: "A&E FHD", "AMC HD¹", "ESPN 1 4K"). Filme ou
 * série de verdade tem mais que isso no nome (título, ano, episódio) — isso é sempre canal ao vivo. */
internal val channelLookingNameRegex = Regex(
    "(?i)^[\\p{L}0-9&.!+\\-\\s]{1,28}\\s(FHD|HD|SD)( H26[45])?[¹²³⁴⁵⁶⁷⁸⁹⁰]?$"
)

/**
 * Modelo de um item reproduzível (canal ao vivo, filme ou episódio), ou — quando
 * [mediaType] é [MediaType.SERIES] e [streamUrl] está vazio — uma "capa" de série
 * que ainda não tem os episódios carregados (precisa abrir pra buscar).
 */
data class Channel(
    val id: String,
    val name: String,
    val logoUrl: String?,
    val groupTitle: String,
    val streamUrl: String,
    val mediaType: MediaType = MediaType.LIVE,
    /** Id da série no painel Xtream, usado pra buscar os episódios sob demanda. */
    val seriesId: String? = null,
    /** Pra séries vindas de lista M3U: os episódios já vêm prontos (sem precisar buscar depois). */
    val embeddedEpisodes: List<Channel>? = null,
    /** Quando o item foi adicionado no painel (segundos Unix), se o painel informar — usado em "Recentes". */
    val addedAt: Long? = null,
    /** Só para episódios: temporada e número do episódio. */
    val season: Int? = null,
    val episode: Int? = null,
    /** Só para episódios (Xtream): sinopse e duração que o painel mandar. */
    val plot: String? = null,
    val duration: String? = null,
)

/** Informações extras de filme/série (sinopse etc.), buscadas só quando o usuário abre o item. */
data class MediaDetails(
    val plot: String? = null,
    val releaseDate: String? = null,
    val genre: String? = null,
    val rating: String? = null,
    val duration: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val cover: String? = null,
    val backdrop: String? = null,
)

/**
 * Listas M3U geradas por painel Xtream trazem usuário/senha no endereço do vídeo
 * (ex: http://host:porta/movie/USUARIO/SENHA/123.mp4). Com isso dá pra pedir a sinopse
 * ao próprio painel mesmo quando a lista foi importada como M3U.
 */
data class XtreamRef(val host: String, val user: String, val pass: String, val kind: String, val id: String)

private val xtreamUrlRegex = Regex("^(https?://[^/]+)/(movie|series|live)/([^/]+)/([^/]+)/(\\d+)(\\.[A-Za-z0-9]+)?$")

fun parseXtreamUrl(url: String): XtreamRef? {
    val m = xtreamUrlRegex.find(url.trim()) ?: return null
    val (host, kind, user, pass, id) = m.destructured
    return XtreamRef(host, user, pass, kind, id)
}

/** Ano no nome (ex: "A Arena (2026)") — usado como desempate em "Recentes" quando o painel não informa a data. */
fun yearInName(name: String): Int? =
    Regex("\\((19|20)\\d{2}\\)").find(name)?.value?.trim('(', ')')?.toIntOrNull()

enum class SourceType { M3U, XTREAM }

data class PlaylistSource(
    val type: SourceType,
    // M3U
    val m3uUrl: String? = null,
    // Xtream Codes
    val xtreamHost: String? = null,
    val xtreamUser: String? = null,
    val xtreamPass: String? = null,
)

/**
 * Parser simples de listas M3U (#EXTM3U / #EXTINF).
 * Lê linha por linha (streaming) em vez de carregar a lista inteira em memória de
 * uma vez — listas de dezenas de milhares de canais podem ser grandes demais pra
 * virar uma única String.
 */
object M3uParser {
    private val tvgLogoRegex = Regex("tvg-logo=\"([^\"]*)\"")
    private val groupTitleRegex = Regex("group-title=\"([^\"]*)\"")

    // Padrão "S01E02" (com ou sem espaço/separador) pra achar temporada/episódio no nome.
    private val seasonEpisodeRegex = Regex("(?i)\\bS(\\d{1,2})\\s*[\\. ]?E(\\d{1,3})\\b")
    // Padrão alternativo "1x02".
    private val seasonEpisodeAltRegex = Regex("\\b(\\d{1,2})x(\\d{1,3})\\b")

    fun parse(content: String): List<Channel> = parse(content.byteInputStream())

    fun parse(input: java.io.InputStream): List<Channel> {
        val raw = mutableListOf<Channel>()
        var counter = 0
        var pendingName: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null

        input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line0 in lines) {
                val line = line0.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("#EXTINF", ignoreCase = true)) {
                    val info = line.substringAfter(":", "")
                    pendingName = info.substringAfterLast(",").trim().ifEmpty { "Sem nome" }
                    pendingLogo = tvgLogoRegex.find(info)?.groupValues?.get(1)
                    pendingGroup = groupTitleRegex.find(info)?.groupValues?.get(1) ?: "Geral"
                } else if (!line.startsWith("#")) {
                    if (pendingName != null) {
                        counter++
                        val group = pendingGroup ?: "Geral"
                        raw.add(
                            Channel(
                                id = "m3u_$counter",
                                name = pendingName ?: "Sem nome",
                                logoUrl = pendingLogo,
                                groupTitle = group,
                                streamUrl = line,
                            )
                        )
                        pendingName = null
                        pendingLogo = null
                        pendingGroup = null
                    }
                }
            }
        }
        // Lista "estruturada": o painel já marca filme com /movie/ e série com /series/ no endereço.
        // Nesse caso o endereço é a verdade e TODO o resto é canal ao vivo — o nome da categoria
        // engana (ex.: "24 Horas | Series" e "RELIGIOSO" são canais). Só quando a lista não tem
        // essa marcação é que o app tenta adivinhar pelo nome do grupo.
        val vodByUrl = raw.count { isVodUrl(it.streamUrl.lowercase()) }
        val structured = vodByUrl >= 20 || (raw.isNotEmpty() && vodByUrl * 100 >= raw.size)
        val classified = raw.map { it.copy(mediaType = classify(it.groupTitle, it.name, it.streamUrl, structured)) }
        return groupSeries(classified)
    }

    private fun isVodUrl(u: String) =
        u.contains("/series/") || u.contains("/movie/") || u.contains("/movies/") || u.contains("/vod/") || vodExtRegex.containsMatchIn(u)

    private val seriesGroupRegex = Regex("(?i)s[ée]rie|series|novela")
    private val seriesWordRegex = Regex("(?i)s[ée]rie|series")
    private val movieWordRegex = Regex("(?i)filme|movie|v[oó]d")

    private val vodExtRegex = Regex("(?i)\\.(mp4|mkv|avi|mov|wmv|flv|m4v|webm)(\\?.*)?$")

    /**
     * Classifica cada item. Ordem de confiança:
     * 1) o endereço do vídeo (/movie/, /series/, extensão .mp4/.mkv = VOD) — é o sinal mais
     *    confiável, porque é o próprio painel dizendo de onde o arquivo vem;
     * 2) se o endereço não decide (formato de canal ao vivo), usa nome e grupo como desempate.
     */
    private fun classify(groupTitle: String, name: String, url: String, structured: Boolean): MediaType {
        val u = url.lowercase()
        if (u.contains("/series/")) return MediaType.SERIES
        if (u.contains("/movie/") || u.contains("/movies/") || u.contains("/vod/")) {
            return if (seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name)) MediaType.SERIES else MediaType.MOVIE
        }
        if (vodExtRegex.containsMatchIn(u)) {
            return if (seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name) ||
                seriesGroupRegex.containsMatchIn(groupTitle)) MediaType.SERIES else MediaType.MOVIE
        }
        if (structured) return MediaType.LIVE
        // Lista sem marcação no endereço: nome/grupo desempatam.
        return classifyByText(groupTitle, name)
    }

    private fun classifyByText(groupTitle: String, name: String): MediaType {
        if (liveChannelCategoryRegex.containsMatchIn(groupTitle)) return MediaType.LIVE
        if (channelLookingNameRegex.matches(name.trim())) return MediaType.LIVE
        return when {
            seriesWordRegex.containsMatchIn(groupTitle) -> MediaType.SERIES
            movieWordRegex.containsMatchIn(groupTitle) -> MediaType.MOVIE
            movieGenreGroupRegex.containsMatchIn(groupTitle) -> MediaType.MOVIE
            seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name) -> MediaType.SERIES
            else -> MediaType.LIVE
        }
    }

    /** Junta episódios da mesma série (pelo nome, tirando o "SxxEyy") numa única entrada com os episódios dentro. */
    private fun groupSeries(items: List<Channel>): List<Channel> {
        // Agrupa episódios da mesma série, mas mantém a ORDEM DO SERVIDOR: a série entra
        // na lista no lugar do primeiro episódio dela.
        fun baseNameOf(ch: Channel) = (seasonEpisodeRegex.replace(ch.name, "").ifEmpty { ch.name })
            .let { seasonEpisodeAltRegex.replace(it, "") }
            .trim(' ', '-', '–', ':')
            .ifBlank { ch.name }

        val bySeriesName = LinkedHashMap<String, MutableList<Channel>>()
        for (ch in items) if (ch.mediaType == MediaType.SERIES) {
            bySeriesName.getOrPut(baseNameOf(ch)) { mutableListOf() }.add(ch)
        }

        val containers = bySeriesName.mapValues { (seriesName, episodes) ->
            val sorted = episodes.sortedWith(compareBy(
                { seasonOf(it.name) ?: 0 },
                { episodeOf(it.name) ?: 0 },
            )).map { ep ->
                val season = seasonOf(ep.name)
                ep.copy(
                    groupTitle = if (season != null) "Temporada $season" else ep.groupTitle,
                    season = season,
                    episode = episodeOf(ep.name),
                )
            }
            Channel(
                id = "m3u_series_${seriesName.hashCode()}",
                name = seriesName,
                logoUrl = episodes.firstNotNullOfOrNull { it.logoUrl },
                groupTitle = episodes.first().groupTitle,
                streamUrl = "",
                mediaType = MediaType.SERIES,
                embeddedEpisodes = sorted,
            )
        }

        val out = ArrayList<Channel>(items.size)
        val emitted = HashSet<String>()
        for (ch in items) {
            if (ch.mediaType != MediaType.SERIES) { out.add(ch); continue }
            val key = baseNameOf(ch)
            if (emitted.add(key)) containers[key]?.let { out.add(it) }
        }
        return out
    }

    private fun seasonOf(name: String): Int? =
        seasonEpisodeRegex.find(name)?.groupValues?.get(1)?.toIntOrNull()
            ?: seasonEpisodeAltRegex.find(name)?.groupValues?.get(1)?.toIntOrNull()

    private fun episodeOf(name: String): Int? =
        seasonEpisodeRegex.find(name)?.groupValues?.get(2)?.toIntOrNull()
            ?: seasonEpisodeAltRegex.find(name)?.groupValues?.get(2)?.toIntOrNull()
}
