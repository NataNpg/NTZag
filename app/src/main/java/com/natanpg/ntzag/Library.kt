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
 */
object M3uParser {
    fun parse(content: String): List<Channel> {
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val result = mutableListOf<Channel>()
        var i = 0
        var counter = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val info = line.substringAfter(":", "")
                val name = info.substringAfterLast(",").trim().ifEmpty { "Sem nome" }
                val logo = Regex("tvg-logo=\"([^\"]*)\"").find(info)?.groupValues?.get(1)
                val group = Regex("group-title=\"([^\"]*)\"").find(info)?.groupValues?.get(1) ?: "Geral"

                var url: String? = null
                var j = i + 1
                while (j < lines.size) {
                    val next = lines[j]
                    if (!next.startsWith("#")) {
                        url = next
                        break
                    }
                    j++
                }
                if (url != null) {
                    counter++
                    result.add(
                        Channel(
                            id = "m3u_$counter",
                            name = name,
                            logoUrl = logo,
                            groupTitle = group,
                            streamUrl = url,
                        )
                    )
                    i = j
                }
            }
            i++
        }
        return result
    }
}
