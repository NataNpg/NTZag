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
    data class Player(val channel: Channel) : Screen()
}

/** Estado geral do app: qual tela está em foco, canais carregados, etc. */
class AppState(private val context: Context, private val scope: CoroutineScope) {
    private val store = Store(context)

    var screen by mutableStateOf<Screen>(Screen.Pairing)
        private set

    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set

    var isLoading by mutableStateOf(false)
        private set

    var loadError by mutableStateOf<String?>(null)
        private set

    var pairingServer: PairingServer? = null
        private set

    fun start() {
        val saved = store.loadPlaylist()
        if (saved != null) {
            loadPlaylist(saved)
        } else {
            startPairingServer()
        }
    }

    fun startPairingServer() {
        if (pairingServer != null) return
        val server = PairingServer(8080) { source ->
            store.savePlaylist(source)
            scope.launch(Dispatchers.Main) {
                stopPairingServer()
                loadPlaylist(source)
            }
        }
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

    fun loadPlaylist(source: PlaylistSource) {
        isLoading = true
        loadError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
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
            result.onSuccess {
                channels = it
                isLoading = false
                screen = Screen.Home
            }.onFailure {
                isLoading = false
                loadError = "Não deu pra carregar a lista: ${it.message ?: "erro desconhecido"}"
                screen = Screen.Pairing
                startPairingServer()
            }
        }
    }

    fun forgetPlaylist() {
        store.clear()
        channels = emptyList()
        screen = Screen.Pairing
        startPairingServer()
    }

    fun goTo(s: Screen) {
        screen = s
    }
}
