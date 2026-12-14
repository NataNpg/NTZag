package com.natanpg.ntzag

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class Screen {
    data object Pairing : Screen()
    data object Home : Screen()
    data object Contact : Screen()
    /** [parent] = série dona do episódio; [playlist] = episódios da temporada (pra "próximo episódio"). */
    data class Player(val channel: Channel, val parent: Channel? = null, val playlist: List<Channel> = emptyList()) : Screen()
}

/** Estado geral do app: qual tela está em foco, canais carregados, etc. */
class AppState(private val context: Context, private val scope: CoroutineScope) {
    private val store = Store(context)

    var screen by mutableStateOf<Screen>(Screen.Pairing)
        private set

    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set

    /** Listas já separadas/ordenadas (calculadas fora da thread da tela). */
    var catalog by mutableStateOf(Catalog.EMPTY)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var loadError by mutableStateOf<String?>(null)
        private set

    var pairingServer: PairingServer? = null
        private set

    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set

    var profiles by mutableStateOf<List<String>>(emptyList())
        private set

    var activeProfile by mutableStateOf("Perfil 1")
        private set

    /** Validade da conta no painel (Xtream) — null se não tiver essa informação (ex: lista M3U). */
    var accountValidity by mutableStateOf<String?>(null)
        private set

    /** Histórico do perfil ativo: onde parou em cada filme/episódio/canal. */
    var watch by mutableStateOf<Map<String, WatchEntry>>(emptyMap())
        private set

    var tmdbKey by mutableStateOf("")
        private set

    /** Servidorzinho pra digitar a chave TMDB pelo celular (Configurações). */
    var keyServer: PairingServer? = null
        private set

    /** Lista em uso no momento — guardada pra poder buscar episódios de série sob demanda. */
    private var currentSource: PlaylistSource? = null

    fun start() {
        var loadedProfiles = store.getProfiles()
        if (loadedProfiles.isEmpty()) {
            loadedProfiles = listOf("Perfil 1")
            store.saveProfiles(loadedProfiles)
        }
        profiles = loadedProfiles
        activeProfile = store.getActiveProfile()?.takeIf { it in loadedProfiles } ?: loadedProfiles.first()
        favorites = store.getFavorites(activeProfile)
        watch = store.getWatch(activeProfile)
        tmdbKey = store.getTmdbKey().ifBlank { BuildConfig.TMDB_API_KEY }
        Tmdb.init(context, tmdbKey)

        val saved = store.loadPlaylist()
        if (saved != null) {
            loadPlaylist(saved, isAutoLoad = true)
        } else {
            startPairingServer()
        }
    }

    fun toggleFavorite(channelId: String) {
        favorites = if (channelId in favorites) favorites - channelId else favorites + channelId
        store.saveFavorites(activeProfile, favorites)
    }

    /** Troca de perfil ativo — cada perfil tem seus próprios favoritos. */
    fun switchProfile(name: String) {
        if (name == activeProfile) return
        activeProfile = name
        store.setActiveProfile(name)
        favorites = store.getFavorites(name)
        watch = store.getWatch(name)
    }

    fun updateTmdbKey(k: String) {
        tmdbKey = k.trim()
        store.setTmdbKey(tmdbKey)
        Tmdb.setKey(tmdbKey)
    }

    fun startKeyServer() {
        if (keyServer != null) return
        val server = PairingServer(8081, onPlaylistReceived = {}, onTmdbKey = { k ->
            scope.launch(Dispatchers.Main) {
                updateTmdbKey(k)
                stopKeyServer()
            }
        })
        runCatching { server.start(5000, true) }
        keyServer = server
    }

    fun stopKeyServer() {
        keyServer?.stop()
        keyServer = null
    }

    /** Abre o player. Para episódio, passa a série e a lista da temporada (pra "próximo episódio"). */
    fun play(item: Channel, parent: Channel? = null, playlist: List<Channel> = emptyList()) {
        screen = Screen.Player(item, parent, playlist)
    }

    /** Onde retomar (ms) — só se já viu um pedaço e não terminou. */
    fun resumePosition(item: Channel): Long {
        val e = watch[item.id] ?: return 0L
        return if (e.positionMs > 30_000 && !e.finished) e.positionMs else 0L
    }

    /** Salva o progresso (chamado pelo player a cada poucos segundos e ao sair). */
    fun recordProgress(item: Channel, parent: Channel?, positionMs: Long, durationMs: Long, newSession: Boolean) {
        val old = watch[item.id]
        val e = WatchEntry(
            id = item.id,
            positionMs = positionMs,
            durationMs = durationMs,
            lastWatched = System.currentTimeMillis(),
            count = (old?.count ?: 0) + if (newSession) 1 else 0,
            name = item.name,
            logo = item.logoUrl ?: parent?.logoUrl,
            url = item.streamUrl,
            type = item.mediaType,
            parentId = parent?.id,
            season = item.season,
            episode = item.episode,
            group = item.groupTitle,
        )
        watch = watch + (item.id to e)
        store.saveWatch(activeProfile, e)
        if (parent != null) {
            // a série também entra no histórico (pra aparecer em "Continuar assistindo" com a capa dela)
            val pe = WatchEntry(
                id = parent.id, positionMs = positionMs, durationMs = durationMs, lastWatched = e.lastWatched,
                count = (watch[parent.id]?.count ?: 0) + if (newSession) 1 else 0,
                name = parent.name, logo = parent.logoUrl, url = "", type = MediaType.SERIES,
                parentId = null, season = item.season, episode = item.episode, group = parent.groupTitle,
            )
            watch = watch + (parent.id to pe)
            store.saveWatch(activeProfile, pe)
        }
    }

    /** Cria um novo perfil (se já não existir um com esse nome) e troca pra ele. */
    fun addProfile(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        if (trimmed !in profiles) {
            profiles = profiles + trimmed
            store.saveProfiles(profiles)
        }
        switchProfile(trimmed)
    }

    fun startPairingServer() {
        if (pairingServer != null) return
        val server = PairingServer(8080, onPlaylistReceived = { source ->
            store.savePlaylist(source)
            scope.launch(Dispatchers.Main) {
                stopPairingServer()
                loadPlaylist(source)
            }
        })
        runCatching { server.start(5000, true) }
        pairingServer = server
    }

    fun stopPairingServer() {
        pairingServer?.stop()
        pairingServer = null
    }

    /** Usada quando a lista é digitada direto na TV, ao lado do QR code. */
    fun submitManual(source: PlaylistSource) {
        store.savePlaylist(source)
        stopPairingServer()
        loadPlaylist(source)
    }

    fun loadPlaylist(source: PlaylistSource, isAutoLoad: Boolean = false) {
        isLoading = true
        loadError = null
        scope.launch {
            // Na primeira carga automática (app recém-aberto), a rede da TV às vezes ainda não
            // subiu — sem isso, um erro passageiro de rede derrubava pra tela de pareamento, o
            // que parecia "esqueceu minha lista" mesmo com os dados ainda salvos. Tenta mais
            // algumas vezes com espera antes de desistir, só quando é a carga automática.
            val maxAttempts = if (isAutoLoad) 4 else 1
            var result: Result<List<Channel>>
            var attempt = 0
            do {
                result = withContext(Dispatchers.IO) {
                    runCatching {
                        when (source.type) {
                            SourceType.M3U -> Net.openStream(source.m3uUrl!!).use { resp ->
                                M3uParser.parse(resp.body?.byteStream() ?: ByteArray(0).inputStream())
                            }
                            SourceType.XTREAM -> Xtream.fetchChannels(
                                source.xtreamHost!!, source.xtreamUser!!, source.xtreamPass!!
                            )
                        }
                    }
                }
                attempt++
                if (result.isFailure && isAutoLoad && isInvalidUrlError(result.exceptionOrNull()!!).not() && attempt < maxAttempts) {
                    kotlinx.coroutines.delay(2000L * attempt)
                }
            } while (result.isFailure && isAutoLoad && isInvalidUrlError(result.exceptionOrNull()!!).not() && attempt < maxAttempts)
            val built = result.getOrNull()?.let { list -> withContext(Dispatchers.Default) { Catalog.build(list) } }
            result.onSuccess {
                catalog = built ?: Catalog.build(it)
                channels = it
                currentSource = source
                isLoading = false
                screen = Screen.Home
                accountValidity = null
                if (source.type == SourceType.XTREAM) {
                    scope.launch {
                        val validity = withContext(Dispatchers.IO) {
                            runCatching {
                                Xtream.fetchAccountValidity(source.xtreamHost!!, source.xtreamUser!!, source.xtreamPass!!)
                            }.getOrNull()
                        }
                        accountValidity = validity
                    }
                }
            }.onFailure {
                isLoading = false
                val tried = when (source.type) {
                    SourceType.M3U -> source.m3uUrl
                    SourceType.XTREAM -> source.xtreamHost
                }
                val origin = if (isAutoLoad) "[lista salva antes]" else "[lista que você acabou de mandar]"
                val triedSuffix = if (isInvalidUrlError(it)) " $origin (\"${tried ?: ""}\")" else " $origin"
                loadError = "Não deu pra carregar a lista: ${friendlyError(it)}$triedSuffix"
                screen = Screen.Pairing
                if (isInvalidUrlError(it)) {
                    // Endereço com formato inválido nunca vai funcionar sozinho de novo:
                    // apaga a lista salva pra não ficar repetindo o mesmo erro toda vez
                    // que o app abre, e deixa o usuário digitar/escanear de novo.
                    store.clear()
                }
                startPairingServer()
            }
        }
    }

    /** true quando o erro é de endereço mal formado (nunca vai se resolver sozinho numa nova tentativa). */
    private fun isInvalidUrlError(e: Throwable): Boolean {
        val msg = e.message ?: ""
        return msg.contains("Invalid URL host", ignoreCase = true) ||
            msg.contains("Expected URL scheme", ignoreCase = true) ||
            msg.contains("unexpected url", ignoreCase = true)
    }

    /** Traduz exceções técnicas (OkHttp, rede) em mensagens simples, em português. */
    private fun friendlyError(e: Throwable): String {
        val msg = e.message ?: ""
        return when {
            isInvalidUrlError(e) ->
                "o endereço digitado não é um link válido. Confira e digite de novo (ex: http://seuservidor.com:8080)."
            e is java.net.UnknownHostException ->
                "não encontrei esse servidor. Confira o endereço e a internet da TV."
            e is java.net.SocketTimeoutException ->
                "o servidor demorou demais pra responder. Tenta de novo."
            msg.contains("HTTP 401") || msg.contains("HTTP 403") ->
                "usuário ou senha incorretos."
            msg.contains("HTTP 404") ->
                "endereço não encontrado nesse servidor (confira se a porta está certa)."
            else -> msg.ifBlank { "erro desconhecido" }
        }
    }

    /**
     * Busca os episódios de uma série (painel Xtream) sob demanda, quando o usuário abre ela.
     * Chama [onResult] na thread principal com a lista de episódios (vazia se der erro).
     */
    private val episodesCache = HashMap<String, List<Channel>>()

    fun loadSeriesEpisodes(series: Channel, onResult: (List<Channel>) -> Unit) {
        series.embeddedEpisodes?.let { onResult(it); return }
        episodesCache[series.id]?.let { onResult(it); return }
        val source = currentSource
        val seriesId = series.seriesId
        if (source?.type != SourceType.XTREAM || seriesId == null) {
            onResult(emptyList())
            return
        }
        scope.launch {
            val episodes = withContext(Dispatchers.IO) {
                runCatching {
                    Xtream.fetchSeriesEpisodes(source.xtreamHost!!, source.xtreamUser!!, source.xtreamPass!!, seriesId)
                }.getOrElse { emptyList() }
            }
            if (episodes.isNotEmpty()) episodesCache[series.id] = episodes
            onResult(episodes)
        }
    }

    private val detailsCache = HashMap<String, MediaDetails?>()

    /**
     * Busca sinopse/capa de um filme ou série sob demanda. Funciona com Xtream e também com
     * listas M3U geradas por painel (usuário/senha vêm no próprio endereço do vídeo).
     * Chama [onResult] com null quando o painel não tem essa informação.
     */
    fun loadDetails(item: Channel, onResult: (MediaDetails?) -> Unit) {
        if (detailsCache.containsKey(item.id)) { onResult(detailsCache[item.id]); return }
        val source = currentSource
        scope.launch {
            val details = withContext(Dispatchers.IO) {
                runCatching {
                    val xtream = source?.takeIf { it.type == SourceType.XTREAM }
                    when {
                        xtream != null && item.mediaType == MediaType.MOVIE && item.id.startsWith("vod_") ->
                            Xtream.fetchVodDetails(xtream.xtreamHost!!, xtream.xtreamUser!!, xtream.xtreamPass!!, item.id.removePrefix("vod_"))
                        xtream != null && item.mediaType == MediaType.SERIES && item.seriesId != null ->
                            Xtream.fetchSeriesDetails(xtream.xtreamHost!!, xtream.xtreamUser!!, xtream.xtreamPass!!, item.seriesId)
                        item.mediaType == MediaType.MOVIE -> parseXtreamUrl(item.streamUrl)
                            ?.takeIf { it.kind == "movie" }
                            ?.let { Xtream.fetchVodDetails(it.host, it.user, it.pass, it.id) }
                        else -> null
                    }
                }.getOrNull()
            }
            detailsCache[item.id] = details
            onResult(details)
        }
    }

    fun forgetPlaylist() {
        store.clear()
        channels = emptyList()
        catalog = Catalog.EMPTY
        currentSource = null
        screen = Screen.Pairing
        startPairingServer()
    }

    /** Só pra pré-visualização das telas (testes de imagem); não é usado no app. */
    internal fun setForPreview(list: List<Channel>, favs: Set<String>, history: Map<String, WatchEntry>) {
        channels = list; catalog = Catalog.build(list); favorites = favs; watch = history; profiles = listOf("Perfil 1")
    }

    fun goTo(s: Screen) {
        screen = s
    }
}
