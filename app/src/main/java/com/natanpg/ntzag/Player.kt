package com.natanpg.ntzag

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tela de reprodução. Motor: ExoPlayer (Media3) + extensão FFmpeg — não trocar por libVLC.
 * Configuração copiada do NTPlay-gree, que já roda 4K/H.265 no box do usuário:
 * user-agent de VLC (painéis bloqueiam o do ExoPlayer), OkHttp (segue redirecionamento
 * http→https, comum em filmes), fallback de decodificador, buffer maior pra filme/série.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(channel: Channel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val live = channel.mediaType == MediaType.LIVE
    var error by remember(channel.streamUrl) { mutableStateOf<String?>(null) }
    var retries by remember(channel.streamUrl) { mutableIntStateOf(0) }

    BackHandler { onBack() }

    val exoPlayer = remember(channel.streamUrl) {
        val dataSource = OkHttpDataSource.Factory(Net.client).setUserAgent(Net.USER_AGENT)
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (live) 20_000 else 15_000,
                if (live) 60_000 else 50_000,
                1_500,
                if (live) 4_000 else 5_000,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors).setDataSourceFactory(dataSource))
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredAudioLanguage("pt")
                    .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    .setMaxVideoBitrate(Int.MAX_VALUE)
                    .build()
                val item = MediaItem.Builder().setUri(channel.streamUrl).apply {
                    if (channel.streamUrl.lowercase().contains(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8)
                }.build()
                setMediaItem(item)
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) error = null
            }

            override fun onPlayerError(e: PlaybackException) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exoPlayer.seekToDefaultPosition(); exoPlayer.prepare(); return
                }
                val http = e.cause as? HttpDataSource.InvalidResponseCodeException
                val code = http?.let { "HTTP ${it.responseCode}" } ?: e.errorCodeName.removePrefix("ERROR_CODE_")
                val decoder = e.errorCode in listOf(
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                )
                // Erro de rede/servidor costuma ser passageiro: tenta de novo algumas vezes.
                if (!decoder && retries < 4) {
                    retries++
                    val at = if (live) C.TIME_UNSET else exoPlayer.currentPosition
                    scope.launch {
                        delay(1500L * retries)
                        if (at != C.TIME_UNSET) exoPlayer.seekTo(at)
                        exoPlayer.prepare()
                    }
                    return
                }
                error = if (decoder) {
                    "Este aparelho não conseguiu decodificar o vídeo ($code).\n" +
                        "Comum em filmes 4K com Dolby Vision [DV]: tente a versão sem [DV] ou em FHD, se existir."
                } else {
                    "Não deu pra abrir o vídeo ($code)."
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                PlayerView(it).apply {
                    player = exoPlayer
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            }
        )
        error?.let { msg ->
            Column(
                modifier = Modifier.align(Alignment.Center).background(Color(0xDD0B1220)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(msg, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text("← Voltar", color = BgNavy)
                }
            }
        }
    }
}
