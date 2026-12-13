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
        "fic[çc][ãa]o\\s*cient[íi]fica|crime|fantasia|lan[çc]amentos|uhd|legendados?|dublados?|faroeste|guerra|religios[oa]s?|fam[íi]lia|nacionais|reels|shorts|infantil|aventura|musicais?|biografia)\\b"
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
)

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
                                mediaType = classify(group, pendingName ?: "", line),
                            )
                        )
                        pendingName = null
                        pendingLogo = null
                        pendingGroup = null
                    }
                }
            }
        }
        return groupSeries(raw)
    }

    private val vodExtRegex = Regex("(?i)\\.(mp4|mkv|avi|mov|wmv|flv|m4v|webm)(\\?.*)?$")

    /**
     * Classifica cada item. Ordem de confiança:
     * 1) o endereço do vídeo (/movie/, /series/, extensão .mp4/.mkv = VOD) — é o sinal mais
     *    confiável, porque é o próprio painel dizendo de onde o arquivo vem;
     * 2) se o endereço não decide (formato de canal ao vivo), usa nome e grupo como desempate.
     */
    private fun classify(groupTitle: String, name: String, url: String): MediaType {
        val u = url.lowercase()
        if (u.contains("/series/")) return MediaType.SERIES
        if (u.contains("/movie/") || u.contains("/movies/") || u.contains("/vod/")) {
            return if (seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name)) MediaType.SERIES else MediaType.MOVIE
        }
        if (vodExtRegex.containsMatchIn(u)) {
            return if (seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name) ||
                Regex("(?i)s[ée]rie|series|novela").containsMatchIn(groupTitle)) MediaType.SERIES else MediaType.MOVIE
        }
        // Daqui pra baixo o endereço tem formato de canal ao vivo; nome/grupo só desempatam.
        return classifyByText(groupTitle, name)
    }

    private fun classifyByText(groupTitle: String, name: String): MediaType {
        if (liveChannelCategoryRegex.containsMatchIn(groupTitle)) return MediaType.LIVE
        if (channelLookingNameRegex.matches(name.trim())) return MediaType.LIVE
        return when {
            Regex("(?i)s[ée]rie|series").containsMatchIn(groupTitle) -> MediaType.SERIES
            Regex("(?i)filme|movie|v[oó]d").containsMatchIn(groupTitle) -> MediaType.MOVIE
            movieGenreGroupRegex.containsMatchIn(groupTitle) -> MediaType.MOVIE
            seasonEpisodeRegex.containsMatchIn(name) || seasonEpisodeAltRegex.containsMatchIn(name) -> MediaType.SERIES
            else -> MediaType.LIVE
        }
    }

    /** Junta episódios da mesma série (pelo nome, tirando o "SxxEyy") numa única entrada com os episódios dentro. */
    private fun groupSeries(items: List<Channel>): List<Channel> {
        val notSeries = items.filter { it.mediaType != MediaType.SERIES }
        val seriesItems = items.filter { it.mediaType == MediaType.SERIES }

        val bySeriesName = LinkedHashMap<String, MutableList<Channel>>()
        for (ch in seriesItems) {
            val baseName = (seasonEpisodeRegex.replace(ch.name, "") .ifEmpty { ch.name })
                .let { seasonEpisodeAltRegex.replace(it, "") }
                .trim(' ', '-', '–', ':')
                .ifBlank { ch.name }
            bySeriesName.getOrPut(baseName) { mutableListOf() }.add(ch)
        }

        val seriesContainers = bySeriesName.map { (seriesName, episodes) ->
            val sorted = episodes.sortedWith(compareBy(
                { seasonOf(it.name) ?: 0 },
                { episodeOf(it.name) ?: 0 },
            )).map { ep ->
                val season = seasonOf(ep.name)
                ep.copy(groupTitle = if (season != null) "Temporada $season" else ep.groupTitle)
            }
            Channel(
                id = "m3u_series_${seriesName.hashCode()}",
                name = seriesName,
                logoUrl = sorted.firstOrNull()?.logoUrl,
                groupTitle = episodes.first().groupTitle,
                streamUrl = "",
                mediaType = MediaType.SERIES,
                embeddedEpisodes = sorted,
            )
        }

        return notSeries + seriesContainers
    }

    private fun seasonOf(name: String): Int? =
        seasonEpisodeRegex.find(name)?.groupValues?.get(1)?.toIntOrNull()
            ?: seasonEpisodeAltRegex.find(name)?.groupValues?.get(1)?.toIntOrNull()

    private fun episodeOf(name: String): Int? =
        seasonEpisodeRegex.find(name)?.groupValues?.get(2)?.toIntOrNull()
            ?: seasonEpisodeAltRegex.find(name)?.groupValues?.get(2)?.toIntOrNull()
}
