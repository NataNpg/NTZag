package com.natanpg.ntzag

import org.json.JSONArray
import org.json.JSONObject

/**
 * Cliente simples para o protocolo Xtream Codes (painéis de IPTV).
 * Busca canais ao vivo e filmes (VOD) e monta as URLs de reprodução.
 */
object Xtream {

    private fun base(host: String): String {
        var h = host.trim()
        if (!h.startsWith("http://") && !h.startsWith("https://")) {
            h = "http://$h"
        }
        return h.trimEnd('/')
    }

    fun fetchChannels(host: String, user: String, pass: String): List<Channel> {
        val b = base(host)
        val result = mutableListOf<Channel>()

        // Categorias (para nomear os grupos)
        val liveCategories = fetchCategoryMap(b, user, pass, "get_live_categories")
        val vodCategories = fetchCategoryMap(b, user, pass, "get_vod_categories")

        // Canais ao vivo
        runCatching {
            val url = "$b/player_api.php?username=$user&password=$pass&action=get_live_streams"
            val arr = JSONArray(Net.getText(url))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val streamId = o.optInt("stream_id")
                val name = o.optString("name", "Canal $streamId")
                val logo = o.optString("stream_icon", null)
                val catId = o.optString("category_id", "")
                val group = liveCategories[catId] ?: "Canais"
                val streamUrl = "$b/live/$user/$pass/$streamId.m3u8"
                result.add(Channel("live_$streamId", name, logo.ifBlank { null }, group, streamUrl))
            }
        }

        // Filmes (VOD)
        runCatching {
            val url = "$b/player_api.php?username=$user&password=$pass&action=get_vod_streams"
            val arr = JSONArray(Net.getText(url))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val streamId = o.optInt("stream_id")
                val name = o.optString("name", "Filme $streamId")
                val logo = o.optString("stream_icon", null)
                val catId = o.optString("category_id", "")
                val group = vodCategories[catId] ?: "Filmes"
                val ext = o.optString("container_extension", "mp4").ifBlank { "mp4" }
                val streamUrl = "$b/movie/$user/$pass/$streamId.$ext"
                result.add(Channel("vod_$streamId", name, logo.ifBlank { null }, group, streamUrl))
            }
        }

        return result
    }

    private fun fetchCategoryMap(base: String, user: String, pass: String, action: String): Map<String, String> {
        return runCatching {
            val url = "$base/player_api.php?username=$user&password=$pass&action=$action"
            val arr = JSONArray(Net.getText(url))
            val map = mutableMapOf<String, String>()
            for (i in 0 until arr.length()) {
                val o: JSONObject = arr.getJSONObject(i)
                map[o.optString("category_id")] = o.optString("category_name")
            }
            map
        }.getOrDefault(emptyMap())
    }
}
