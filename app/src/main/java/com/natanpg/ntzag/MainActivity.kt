package com.natanpg.ntzag

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            val appState = remember { AppState(applicationContext, scope) }
            // Guarda o estado da tela inicial (aba, grupo, título aberto) enquanto o player está na frente.
            val stateHolder = rememberSaveableStateHolder()
            var localIp by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                appState.start()
                // tenta achar o IP local algumas vezes (a rede pode demorar pra subir)
                repeat(10) {
                    val ip = Net.localIpAddress()
                    if (ip != null) {
                        localIp = ip
                        return@LaunchedEffect
                    }
                    delay(1000)
                }
            }

            val previousScreen = remember { mutableStateOf<Screen>(Screen.Pairing) }
            BackHandler(enabled = appState.screen !is Screen.Pairing && appState.screen !is Screen.Home) {
                appState.goTo(previousScreen.value)
            }

            when (val screen = appState.screen) {
                is Screen.Pairing -> PairingScreen(
                    ip = localIp,
                    port = 8080,
                    error = appState.loadError,
                    onOpenContact = {
                        previousScreen.value = Screen.Pairing
                        appState.goTo(Screen.Contact)
                    },
                    onManualSubmit = { source -> appState.submitManual(source) }
                )
                is Screen.Home -> stateHolder.SaveableStateProvider("home") { HomeScreen(
                    channels = appState.channels,
                    favorites = appState.favorites,
                    onToggleFavorite = { channel -> appState.toggleFavorite(channel.id) },
                    profiles = appState.profiles,
                    activeProfile = appState.activeProfile,
                    onSwitchProfile = { name -> appState.switchProfile(name) },
                    onAddProfile = { name -> appState.addProfile(name) },
                    accountValidity = appState.accountValidity,
                    onPlay = { channel ->
                        previousScreen.value = Screen.Home
                        appState.goTo(Screen.Player(channel))
                    },
                    onLoadSeriesEpisodes = { series, onResult -> appState.loadSeriesEpisodes(series, onResult) },
                    onLoadDetails = { item, onResult -> appState.loadDetails(item, onResult) },
                    onForgetPlaylist = { appState.forgetPlaylist() },
                    onOpenContact = {
                        previousScreen.value = Screen.Home
                        appState.goTo(Screen.Contact)
                    }
                ) }
                is Screen.Contact -> ContatoTeste(onBack = { appState.goTo(previousScreen.value) })
                is Screen.Player -> PlayerScreen(
                    channel = screen.channel,
                    onBack = { appState.goTo(Screen.Home) }
                )
            }
        }
    }
}
