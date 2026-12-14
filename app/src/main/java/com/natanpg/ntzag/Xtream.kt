package com.natanpg.ntzag

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                var added: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "stream_id" -> streamId = nextStringOrNull(reader)
                        "name" -> name = nextStringOrNull(reader)
                        "stream_icon" -> logo = nextStringOrNull(reader)
                        "category_id" -> catId = nextStringOrNull(reader)
                        "added" -> added = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                val id = streamId
                if (id != null) {
                    val group = liveCategories[catId] ?: "Canais"
                    val streamUrl = "$b/live/$user/$pass/$id.m3u8"
                    result.add(Channel("live_$id", name ?: "Canal $id", logo?.ifBlank { null }, group, streamUrl, mediaType = MediaType.LIVE, addedAt = added?.toLongOrNull()))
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
                var added: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "stream_id" -> streamId = nextStringOrNull(reader)
                        "name" -> name = nextStringOrNull(reader)
                        "stream_icon" -> logo = nextStringOrNull(reader)
                        "category_id" -> catId = nextStringOrNull(reader)
                        "container_extension" -> ext = nextStringOrNull(reader)
                        "added" -> added = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                val id = streamId
                if (id != null) {
                    val group = vodCategories[catId] ?: "Filmes"
                    val extension = ext?.ifBlank { "mp4" } ?: "mp4"
                    val streamUrl = "$b/movie/$user/$pass/$id.$extension"
                    result.add(Channel("vod_$id", name ?: "Filme $id", logo?.ifBlank { null }, group, streamUrl, mediaType = MediaType.MOVIE, addedAt = added?.toLongOrNull()))
                }
            }
        }

        // Séries: busca só a lista (capa + nome), sem os episódios — isso evita
        // fazer uma chamada de rede por série (painéis grandes têm milhares).
        // Os episódios de cada série só são buscados quando o usuário abre ela.
        runCatching {
            val seriesCategories = fetchCategoryMap(b, user, pass, "get_series_categories")
            val url = "$b/player_api.php?username=$user&password=$pass&action=get_series"
            streamItems(url) { reader ->
                var seriesId: String? = null
                var name: String? = null
                var logo: String? = null
                var catId: String? = null
                var added: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "series_id" -> seriesId = nextStringOrNull(reader)
                        "name" -> name = nextStringOrNull(reader)
                        "cover" -> logo = nextStringOrNull(reader)
                        "category_id" -> catId = nextStringOrNull(reader)
                        "last_modified" -> added = nextStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                val id = seriesId
                if (id != null) {
                    val group = seriesCategories[catId] ?: "Séries"
                    result.add(
                        Channel(
                            id = "series_$id",
                            name = name ?: "Série $id",
                            logoUrl = logo?.ifBlank { null },
                            groupTitle = group,
                            streamUrl = "",
                            mediaType = MediaType.SERIES,
                            seriesId = id,
                            addedAt = added?.toLongOrNull(),
                        )
                    )
                }
            }
        }

        // Alguns painéis colocam filmes inteiros dentro do catálogo "ao vivo" (get_live_streams),
        // em categorias com nome de gênero (Drama, Ação, Terror, 4K...) — sem isso, o Filmes
        // fica vazio e os filmes aparecem no Ao vivo. Reclassifica pelo nome da categoria.
        // Também acontece o inverso: o catálogo de séries (get_series) vem com canais ao vivo
        // misturados (ex: "A&E FHD", "AMC HD¹") — nome de canal puro, sem título de episódio.
        // Esses "canais" não têm URL de transmissão própria aqui (só dá pra buscar via
        // get_series_info), e o canal de verdade já existe na lista de Ao vivo — então em vez de
        // criar uma entrada "ao vivo" sem link que só travaria o app, essas entradas são removidas.
        // Só tenta adivinhar filme pelo nome da categoria quando o painel não entregou filme
        // nenhum pela rota própria (get_vod_streams vazio); senão confia no painel.
        val panelHasVod = result.any { it.mediaType == MediaType.MOVIE }
        return result.map { if (panelHasVod) it else reclassifyByCategory(it) }
            .filterNot { it.mediaType == MediaType.SERIES && channelLookingNameRegex.matches(it.name.trim()) }
    }

    /**
     * Filmes vindos do catálogo "ao vivo" (categoria de gênero) viram MOVIE de verdade — mas só
     * quando o item em si não tem cara de canal (nome "Rede + qualidade", ex: "AMC 4K") e a
     * categoria não se declara canal (ex: "CANAIS | UHD 4K") — isso sempre fica como canal ao vivo.
     */
    private fun reclassifyByCategory(ch: Channel): Channel {
        if (ch.mediaType == MediaType.LIVE &&
            movieGenreGroupRegex.containsMatchIn(ch.groupTitle) &&
            !liveChannelCategoryRegex.containsMatchIn(ch.groupTitle) &&
            !channelLookingNameRegex.matches(ch.name.trim())
        ) {
            return ch.copy(mediaType = MediaType.MOVIE)
        }
        return ch
    }

    /** Busca os episódios (por temporada) de uma série específica — chamado só quando o usuário abre a série. */
    fun fetchSeriesEpisodes(host: String, user: String, pass: String, seriesId: String): List<Channel> {
        val b = base(host)
        val result = mutableListOf<Channel>()
        runCatching {
            val url = "$b/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=$seriesId"
            Net.openStream(url).use { resp ->
                val body = resp.body ?: return@use
                JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) return@use
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "episodes" -> readEpisodesBySeason(reader, b, user, pass, result)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
        }
        return result
    }

    private fun readEpisodesBySeason(reader: JsonReader, base: String, user: String, pass: String, out: MutableList<Channel>) {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue()
            return
        }
        reader.beginObject()
        while (reader.hasNext()) {
            val seasonName = reader.nextName()
            val seasonNumber = seasonName.toIntOrNull()
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue()
                continue
            }
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var episodeId: String? = null
                var title: String? = null
                var episodeNum: String? = null
                var ext: String? = null
                var plot: String? = null
                var image: String? = null
                var duration: String? = null
                readObjectFields(reader) { field ->
                    when (field) {
                        "id" -> episodeId = nextStringOrNull(reader)
                        "title" -> title = nextStringOrNull(reader)
                        "episode_num" -> episodeNum = nextStringOrNull(reader)
                        "container_extension" -> ext = nextStringOrNull(reader)
                        "info" -> if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            readObjectFields(reader) { f ->
                                when (f) {
                                    "plot" -> plot = nextStringOrNull(reader)
                                    "movie_image" -> image = nextStringOrNull(reader)
                                    "duration" -> duration = nextStringOrNull(reader)
                                    else -> reader.skipValue()
                                }
                            }
                        } else reader.skipValue()
                        else -> reader.skipValue()
                    }
                }
                val id = episodeId
                if (id != null) {
                    val extension = ext?.ifBlank { "mp4" } ?: "mp4"
                    val streamUrl = "$base/series/$user/$pass/$id.$extension"
                    val epLabel = episodeNum?.let { "E$it" } ?: ""
                    val name = listOfNotNull(epLabel.ifBlank { null }, title).joinToString(" - ").ifBlank { "Episódio $id" }
                    out.add(
                        Channel(
                            id = "series_ep_$id",
                            name = name,
                            logoUrl = image?.ifBlank { null },
                            groupTitle = if (seasonNumber != null) "Temporada $seasonNumber" else seasonName,
                            season = seasonNumber,
                            episode = episodeNum?.toIntOrNull(),
                            plot = plot?.ifBlank { null },
                            duration = duration?.ifBlank { null },
                            streamUrl = streamUrl,
                            mediaType = MediaType.SERIES,
                        )
                    )
                }
            }
            reader.endArray()
        }
        reader.endObject()
    }

    /** Sinopse/capa de um filme (get_vod_info). null se o painel não tiver. */
    fun fetchVodDetails(host: String, user: String, pass: String, vodId: String): MediaDetails? =
        fetchInfoObject("${base(host)}/player_api.php?username=$user&password=$pass&action=get_vod_info&vod_id=$vodId")

    /** Sinopse/capa de uma série (get_series_info). null se o painel não tiver. */
    fun fetchSeriesDetails(host: String, user: String, pass: String, seriesId: String): MediaDetails? =
        fetchInfoObject("${base(host)}/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=$seriesId")

    /** Lê só o objeto "info" da resposta (ignora "episodes", "movie_data" etc.). */
    private fun fetchInfoObject(url: String): MediaDetails? {
        var details: MediaDetails? = null
        runCatching {
            Net.openStream(url).use { resp ->
                val body = resp.body ?: return@use
                JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) return@use
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() == "info" && reader.peek() == JsonToken.BEGIN_OBJECT) {
                            val f = HashMap<String, String>()
                            readObjectFields(reader) { field ->
                                when (reader.peek()) {
                                    JsonToken.STRING, JsonToken.NUMBER -> f[field] = reader.nextString()
                                    JsonToken.BEGIN_ARRAY -> {
                                        // backdrop_path vem como lista; pega só o primeiro
                                        reader.beginArray()
                                        var first: String? = null
                                        while (reader.hasNext()) {
                                            if (first == null && reader.peek() == JsonToken.STRING) first = reader.nextString() else reader.skipValue()
                                        }
                                        reader.endArray()
                                        if (first != null) f[field] = first
                                    }
                                    else -> reader.skipValue()
                                }
                            }
                            fun g(vararg keys: String) = keys.firstNotNullOfOrNull { k -> f[k]?.trim()?.takeIf { it.isNotEmpty() && it != "null" } }
                            details = MediaDetails(
                                plot = g("plot", "description"),
                                releaseDate = g("releasedate", "releaseDate", "release_date"),
                                genre = g("genre"),
                                rating = g("rating")?.takeIf { it != "0" },
                                duration = g("duration"),
                                cast = g("cast", "actors"),
                                director = g("director"),
                                cover = g("cover_big", "movie_image", "cover"),
                                backdrop = g("backdrop_path"),
                            )
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
        }
        return details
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

    /**
     * Busca a validade da conta no painel (campo exp_date do player_api.php base).
     * Retorna null se o painel não mandar essa informação (alguns não mandam).
     */
    fun fetchAccountValidity(host: String, user: String, pass: String): String? {
        val b = base(host)
        var expDate: String? = null
        runCatching {
            val url = "$b/player_api.php?username=$user&password=$pass"
            Net.openStream(url).use { resp ->
                val body = resp.body ?: return@use
                JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) return@use
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() == "user_info") {
                            readObjectFields(reader) { field ->
                                if (field == "exp_date") expDate = nextStringOrNull(reader) else reader.skipValue()
                            }
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
        }
        val seconds = expDate?.toLongOrNull() ?: return null
        if (seconds <= 0) return "Ilimitada"
        return SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(seconds * 1000))
    }
}
