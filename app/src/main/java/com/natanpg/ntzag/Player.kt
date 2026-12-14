package com.natanpg.ntzag

import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Motor: ExoPlayer (Media3) + extensão FFmpeg — não trocar por libVLC.
 * Configuração copiada do NTPlay-gree, que já roda 4K/H.265 no box do usuário:
 * user-agent de VLC, OkHttp (segue redirecionamento http→https), fallback de decodificador,
 * buffer maior pra filme/série.
 */
@OptIn(UnstableApi::class)
fun buildExoPlayer(context: Context, live: Boolean): ExoPlayer {
    val dataSource = OkHttpDataSource.Factory(Net.client).setUserAgent(Net.USER_AGENT)
    val extractors = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
    val renderers = DefaultRenderersFactory(context)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(if (live) 20_000 else 15_000, if (live) 60_000 else 50_000, 1_500, if (live) 4_000 else 5_000)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()
    return ExoPlayer.Builder(context, renderers)
        .setLoadControl(loadControl)
        .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors).setDataSourceFactory(dataSource))
        .build()
        .apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguage("pt")
                .setPreferredTextLanguage("pt")
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .setMaxVideoBitrate(Int.MAX_VALUE)
                .build()
        }
}

fun mediaItemFor(url: String): MediaItem = MediaItem.Builder().setUri(url).apply {
    if (url.lowercase().contains(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8)
}.build()

/** Vídeo pequeno, sem controles (prévia do canal na tela Ao vivo). */
@OptIn(UnstableApi::class)
@Composable
fun InlineVideo(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(url) {
        buildExoPlayer(context, live = true).apply {
            setMediaItem(mediaItemFor(url))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // canal ao vivo caiu: tenta de novo sozinho
                player.prepare()
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    AndroidView(
        modifier = modifier,
        factory = {
            PlayerView(it).apply {
                useController = false
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            }
        },
        update = { it.player = player },
    )
}

private fun fmt(ms: Long): String {
    if (ms <= 0 || ms == C.TIME_UNSET) return "0:00"
    val s = ms / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private data class TrackOption(val label: String, val group: Tracks.Group?, val index: Int, val selected: Boolean)

private fun langName(l: String?): String = when (l?.lowercase()?.take(2)) {
    null, "", "un", "zx" -> "Faixa"
    "pt" -> "Português"; "en" -> "Inglês"; "es" -> "Espanhol"; "ja" -> "Japonês"; "ko" -> "Coreano"
    "fr" -> "Francês"; "de" -> "Alemão"; "it" -> "Italiano"
    else -> l.uppercase()
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(app: AppState, screen: Screen.Player, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf(screen.channel) }
    val parent = screen.parent
    val playlist = screen.playlist
    val live = item.mediaType == MediaType.LIVE
    val idx = playlist.indexOfFirst { it.id == item.id }
    val next = if (idx >= 0) playlist.getOrNull(idx + 1) else null
    val prev = if (idx > 0) playlist.getOrNull(idx - 1) else null

    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var retries by remember(item.id) { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    var lastAction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember(item.id) { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var quality by remember(item.id) { mutableStateOf("") }
    var nextCountdown by remember(item.id) { mutableStateOf<Int?>(null) }
    var trackDialog by remember { mutableStateOf<Int?>(null) } // C.TRACK_TYPE_AUDIO / TEXT
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    var newSession by remember(item.id) { mutableStateOf(true) }

    val exo = remember(item.id) {
        buildExoPlayer(context, live).apply {
            val start = app.resumePosition(item)
            setMediaItem(mediaItemFor(item.streamUrl), if (start > 0) start else C.TIME_UNSET)
            playWhenReady = true
            prepare()
        }
    }

    fun save() {
        if (live) {
            app.recordProgress(item, parent, 0L, 0L, newSession)
        } else {
            val d = exo.duration
            if (d > 0 && d != C.TIME_UNSET) app.recordProgress(item, parent, exo.currentPosition, d, newSession)
        }
        newSession = false
    }

    fun poke() { lastAction = System.currentTimeMillis(); controls = true }
    fun seekBy(ms: Long) {
        if (live) return
        val d = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + ms).coerceIn(0L, d))
        poke()
    }
    fun goTo(ep: Channel) { save(); item = ep }

    BackHandler { save(); onBack() }
    BackHandler(enabled = controls && error == null && trackDialog == null) { controls = false }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    error = null
                    exo.videoFormat?.let { f ->
                        val h = minOf(f.height, f.width).takeIf { it > 0 } ?: f.height
                        val res = when { h >= 1600 -> "4K"; h >= 1000 -> "Full HD"; h >= 700 -> "HD"; h > 0 -> "SD"; else -> "" }
                        quality = listOf(res, if (f.width > 0) "${f.width}x${f.height}" else "").filter { it.isNotEmpty() }.joinToString(" • ")
                    }
                }
                if (state == Player.STATE_ENDED && !live) {
                    save()
                    if (next != null) nextCountdown = 6 else onBack()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }

            override fun onPlayerError(e: PlaybackException) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exo.seekToDefaultPosition(); exo.prepare(); return
                }
                val http = e.cause as? HttpDataSource.InvalidResponseCodeException
                val code = http?.let { "HTTP ${it.responseCode}" } ?: e.errorCodeName.removePrefix("ERROR_CODE_")
                val decoder = e.errorCode in listOf(
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                )
                if (!decoder && retries < 4) {
                    retries++
                    val at = if (live) C.TIME_UNSET else exo.currentPosition
                    scope.launch {
                        delay(1500L * retries)
                        if (at != C.TIME_UNSET) exo.seekTo(at)
                        exo.prepare()
                    }
                    return
                }
                error = if (decoder) {
                    "Este aparelho não conseguiu decodificar o vídeo ($code).\nComum em filmes 4K com Dolby Vision [DV]: tente a versão sem [DV] ou em FHD, se existir."
                } else "Não deu pra abrir o vídeo ($code)."
            }
        }
        exo.addListener(listener)
        onDispose {
            save()
            exo.removeListener(listener)
            exo.release()
        }
    }

    // relógio do player: posição, salvar progresso, esconder controles
    LaunchedEffect(exo) {
        var tick = 0
        while (true) {
            position = exo.currentPosition
            duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
            if (controls && playing && trackDialog == null && System.currentTimeMillis() - lastAction > 4500) controls = false
            if (++tick % 20 == 0 && playing) save() // a cada ~10 s
            delay(500)
        }
    }

    LaunchedEffect(nextCountdown) {
        val n = nextCountdown ?: return@LaunchedEffect
        if (n <= 0) { next?.let { goTo(it) } } else { delay(1000); nextCountdown = n - 1 }
    }

    LaunchedEffect(controls) {
        runCatching { if (controls) playFocus.requestFocus() else rootFocus.requestFocus() }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = ev.key.nativeKeyCode
                lastAction = System.currentTimeMillis()
                when (code) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (exo.isPlaying) exo.pause() else exo.play(); poke(); true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30_000); true }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-30_000); true }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> { next?.let { goTo(it) }; true }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { prev?.let { goTo(it) }; true }
                    else -> if (!controls && error == null) {
                        when (code) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> seekBy(-10_000)
                            KeyEvent.KEYCODE_DPAD_RIGHT -> seekBy(10_000)
                            else -> poke()
                        }
                        true
                    } else false
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                PlayerView(it).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    playerView = this
                }
            },
            update = { it.player = exo; it.resizeMode = resizeMode },
        )

        if (buffering && error == null) CircularProgressIndicator(color = Accent, modifier = Modifier.align(Alignment.Center).size(56.dp))

        AnimatedVisibility(controls && error == null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                // topo: voltar, título, qualidade, relógio
                Row(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtrlButton(Icons.Filled.ArrowBack, "Voltar", size = 48.dp) { save(); onBack() }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        val title = if (parent != null) "${Tmdb.cleanTitle(parent.name).first} — ${item.name}" else item.name
                        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (quality.isNotBlank()) Text(quality, color = TextDim, fontSize = 14.sp)
                    }
                    Text(SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(System.currentTimeMillis() + 0 * position)), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }

                // base: barra de tempo + botões
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                        .padding(horizontal = 32.dp, vertical = 22.dp)
                ) {
                    if (live) {
                        Box(Modifier.background(Color(0xFFE5534B), RoundedCornerShape(5.dp)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            Text("AO VIVO", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fmt(position), color = Color.White, fontSize = 14.sp)
                            Spacer(Modifier.width(14.dp))
                            SeekBar(
                                fraction = if (duration > 0) position.toFloat() / duration else 0f,
                                onSeek = { seekBy(it) },
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(fmt(duration), color = Color.White, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) {
                            CtrlButton(Icons.Filled.Audiotrack, "Áudio") { trackDialog = C.TRACK_TYPE_AUDIO }
                        }
                        if (!live) CtrlButton(Icons.Filled.Replay10, "Voltar 10s") { seekBy(-10_000) }
                        if (playlist.isNotEmpty()) { Spacer(Modifier.width(14.dp)); CtrlButton(Icons.Filled.SkipPrevious, "Anterior", enabled = prev != null) { prev?.let { goTo(it) } } }
                        Spacer(Modifier.width(14.dp))
                        CtrlButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", size = 66.dp, primary = true, modifier = Modifier.focusRequester(playFocus)) {
                            if (exo.isPlaying) exo.pause() else exo.play(); poke()
                        }
                        if (playlist.isNotEmpty()) { Spacer(Modifier.width(14.dp)); CtrlButton(Icons.Filled.SkipNext, "Próximo", enabled = next != null) { next?.let { goTo(it) } } }
                        if (!live) { Spacer(Modifier.width(14.dp)); CtrlButton(Icons.Filled.Forward10, "Avançar 10s") { seekBy(10_000) } }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                            CtrlButton(Icons.Filled.Subtitles, "Legendas") { trackDialog = C.TRACK_TYPE_TEXT }
                            Spacer(Modifier.width(14.dp))
                            CtrlButton(Icons.Filled.AspectRatio, "Ajustar tela") {
                                resizeMode = when (resizeMode) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                poke()
                            }
                        }
                    }
                }
            }
        }

        nextCountdown?.let { n ->
            if (next != null) {
                Column(
                    Modifier.align(Alignment.BottomEnd).padding(40.dp).background(Surface1, RoundedCornerShape(14.dp)).padding(20.dp)
                ) {
                    Text("Próximo episódio em $n s", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(next.name, color = TextDim, fontSize = 14.sp, maxLines = 1)
                }
            }
        }

        error?.let { msg ->
            Column(
                Modifier.align(Alignment.Center).background(Color(0xEE140D20), RoundedCornerShape(16.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(msg, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                CtrlButton(Icons.Filled.ArrowBack, "Voltar", size = 52.dp, primary = true, modifier = Modifier.focusRequester(playFocus)) { onBack() }
            }
            LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
        }

        trackDialog?.let { type ->
            val options = remember(type, exo.currentTracks) {
                val list = mutableListOf<TrackOption>()
                if (type == C.TRACK_TYPE_TEXT) {
                    val anyOn = exo.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                    list += TrackOption("Desligada", null, -1, !anyOn)
                }
                exo.currentTracks.groups.filter { it.type == type }.forEach { g ->
                    for (i in 0 until g.length) {
                        if (!g.isTrackSupported(i)) continue
                        val f = g.getTrackFormat(i)
                        val label = listOfNotNull(langName(f.language), f.label?.takeIf { it.isNotBlank() },
                            if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 2) "${f.channelCount}ch" else null).joinToString(" · ")
                        list += TrackOption(label, g, i, g.isTrackSelected(i))
                    }
                }
                list.toList()
            }
            BackHandler { trackDialog = null }
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Column(Modifier.width(420.dp).background(Surface1, RoundedCornerShape(16.dp)).padding(20.dp)) {
                    Text(if (type == C.TRACK_TYPE_AUDIO) "Áudio" else "Legendas", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    if (options.isEmpty()) Text("Nenhuma opção neste vídeo.", color = TextDim)
                    val first = remember { FocusRequester() }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(options.size) { i ->
                            val o = options[i]
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                                    .tvClick(RoundedCornerShape(8.dp), scale = 1.02f) {
                                        val b = exo.trackSelectionParameters.buildUpon()
                                        if (o.group == null) {
                                            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                        } else {
                                            b.setTrackTypeDisabled(type, false)
                                            b.setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, o.index))
                                        }
                                        exo.trackSelectionParameters = b.build()
                                        trackDialog = null
                                        poke()
                                    }
                                    .background(if (o.selected) Accent.copy(alpha = 0.35f) else Surface2, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(o.label, color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                if (o.selected) Icon(Icons.Filled.Check, null, tint = AccentLight)
                            }
                        }
                    }
                    LaunchedEffect(options) { delay(50); runCatching { first.requestFocus() } }
                }
            }
        }
    }
}

@Composable
private fun SeekBar(fraction: Float, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.height(28.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key.nativeKeyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { onSeek(-10_000); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { onSeek(10_000); true }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(if (focused) 8.dp else 5.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(Accent))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val x = maxWidth * fraction.coerceIn(0f, 1f)
            Box(
                Modifier.offset(x = x - (if (focused) 10.dp else 7.dp))
                    .size(if (focused) 20.dp else 14.dp)
                    .background(Color.White, CircleShape)
                    .then(if (focused) Modifier.border(3.dp, Accent, CircleShape) else Modifier)
            )
        }
    }
}

@Composable
private fun CtrlButton(
    icon: ImageVector,
    description: String,
    size: Dp = 52.dp,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size)
            .tvClick(CircleShape, scale = 1.12f) { if (enabled) onClick() }
            .background(if (primary) Color.White else Color(0x33FFFFFF), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, description,
            tint = if (primary) BgNavy else if (enabled) Color.White else Color(0x66FFFFFF),
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
