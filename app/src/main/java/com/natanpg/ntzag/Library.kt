package com.natanpg.ntzag

/**
 * Modelo de um item reproduzível (canal ao vivo, filme ou episódio).
 */
data class Channel(
    val id: String,
    val name: String,
    val logoUrl: String?,
    val groupTitle: String,
    val streamUrl: String,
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

    fun parse(content: String): List<Channel> = parse(content.byteInputStream())

    fun parse(input: java.io.InputStream): List<Channel> {
        val result = mutableListOf<Channel>()
        var counter = 0
        var pendingName: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null

        input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("#EXTINF", ignoreCase = true)) {
                    val info = line.substringAfter(":", "")
                    pendingName = info.substringAfterLast(",").trim().ifEmpty { "Sem nome" }
                    pendingLogo = tvgLogoRegex.find(info)?.groupValues?.get(1)
                    pendingGroup = groupTitleRegex.find(info)?.groupValues?.get(1) ?: "Geral"
                } else if (!line.startsWith("#")) {
                    if (pendingName != null) {
                        counter++
                        result.add(
                            Channel(
                                id = "m3u_$counter",
                                name = pendingName ?: "Sem nome",
                                logoUrl = pendingLogo,
                                groupTitle = pendingGroup ?: "Geral",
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
        return result
    }
}
