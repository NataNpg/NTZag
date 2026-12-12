package com.natanpg.ntzag

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStreamReader

/**
 * Cliente simples para o protocolo Xtream Codes (painéis de IPTV).
 * Busca canais ao vivo e filmes (VOD) e monta as URLs de reprodução.
 *
 * O parsing é feito em streaming (JsonReader), item por item, em vez de carregar
 * a lista inteira em memória de uma vez — painéis grandes (dezenas de milhares de
 * canais) derrubavam o app com OutOfMemoryError ao montar a árvore JSON completa.
 */
object Xtream {

    private fun base(host: String): String {
        return Net.normalizeUrl(host).trimEnd('/')
    }

    private fun nextStringOrNull(reader: JsonReader): String? {
        return if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            null
        } else {
            runCatching { reader.nextString() }.getOrElse {
                // campo com tipo inesperado (objeto/array) — ignora e segue
                reader.skipValue()
                null
            }
        }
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
            streamItems(url) { reader ->
                var streamId: String? = null
                var name: String? = null
                var logo: String? = null
                var catId: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "stream_id" -> streamId = nextStringOrNull(reader)
                        "name" -> name = nextStringOrNull(reader)
                        "stream_icon" -> logo = nextStringOrNull(reader)
                        "category_id" -> catId = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                val id = streamId
                if (id != null) {
                    val group = liveCategories[catId] ?: "Canais"
                    val streamUrl = "$b/live/$user/$pass/$id.m3u8"
                    result.add(Channel("live_$id", name ?: "Canal $id", logo?.ifBlank { null }, group, streamUrl))
                }
            }
        }

        // Filmes (VOD)
        runCatching {
            val url = "$b/player_api.php?username=$user&password=$pass&action=get_vod_streams"
            streamItems(url) { reader ->
                var streamId: String? = null
                var name: String? = null
                var logo: String? = null
                var catId: String? = null
                var ext: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "stream_id" -> streamId = nextStringOrNull(reader)
                        "name" -> name = nextStringOrNull(reader)
                        "stream_icon" -> logo = nextStringOrNull(reader)
                        "category_id" -> catId = nextStringOrNull(reader)
                        "container_extension" -> ext = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                val id = streamId
                if (id != null) {
                    val group = vodCategories[catId] ?: "Filmes"
                    val extension = ext?.ifBlank { "mp4" } ?: "mp4"
                    val streamUrl = "$b/movie/$user/$pass/$id.$extension"
                    result.add(Channel("vod_$id", name ?: "Filme $id", logo?.ifBlank { null }, group, streamUrl))
                }
            }
        }

        return result
    }

    private fun fetchCategoryMap(base: String, user: String, pass: String, action: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val url = "$base/player_api.php?username=$user&password=$pass&action=$action"
            streamItems(url) { reader ->
                var id: String? = null
                var name: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "category_id" -> id = nextStringOrNull(reader)
                        "category_name" -> name = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                if (id != null) map[id!!] = name ?: ""
            }
        }
        return map
    }

    /** Lê um array JSON do servidor item por item, sem montar a árvore inteira em memória. */
    private fun streamItems(url: String, onItem: (JsonReader) -> Unit) {
        Net.openStream(url).use { resp ->
            val body = resp.body ?: return
            JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return // painel respondeu erro/objeto, não lista
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                        onItem(reader)
                    } else {
                        reader.skipValue()
                    }
                }
                reader.endArray()
            }
        }
    }

    private fun readObjectFields(reader: JsonReader, onField: (String) -> Unit) {
        reader.beginObject()
        while (reader.hasNext()) {
            val field = reader.nextName()
            onField(field)
        }
        reader.endObject()
    }
}
