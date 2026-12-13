package com.natanpg.ntzag

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgNavy = Color(0xFF0B1426)
private val Accent = Color(0xFF2FB4FF)
private val CardBg = Color(0xFF15223B)
private val TextSecondary = Color(0xFF9FB3CC)

private const val WHATSAPP_NUMBER = "554298040495" // DDI+DDD+número

/** Tela de pareamento: QR code pra importar pelo celular, com a opção de digitar a lista direto na TV ao lado. */
@Composable
fun PairingScreen(
    ip: String?,
    port: Int,
    error: String?,
    onOpenContact: () -> Unit,
    onManualSubmit: (PlaylistSource) -> Unit,
) {
    val pairingUrl = if (ip != null) "http://$ip:$port" else null
    val qrBitmap = remember(pairingUrl) {
        pairingUrl?.let { runCatching { QrCode.generate(it) }.getOrNull() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgNavy)
            .padding(32.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Lado esquerdo: QR code pra parear pelo celular.
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("NTZag", color = Accent, fontSize = 32.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(24.dp))

                if (error != null) {
                    Text(error, color = Color(0xFFFF6B6B), fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp), textAlign = TextAlign.Center)
                }

                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "QR code de pareamento",
                        modifier = Modifier
                            .size(220.dp)
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(16.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Aponte a câmera do celular pra este QR code\ne mande sua lista M3U ou Xtream",
                        color = TextSecondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(pairingUrl ?: "", color = TextSecondary, fontSize = 12.sp)
                } else {
                    CircularProgressIndicator(color = Accent)
                    Spacer(Modifier.height(12.dp))
                    Text("Procurando endereço de rede…", color = TextSecondary)
                }

                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = onOpenContact) {
                    Text("Precisa de ajuda?")
                }
            }

            // Divisória
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.7f)
                    .background(CardBg)
            )

            // Lado direito: digitar a lista direto na TV, com o controle remoto.
            Column(
                modifier = Modifier.weight(1f),
            ) {
                ManualEntryForm(onSubmit = onManualSubmit)
            }
        }
    }
}

/** Formulário pra digitar M3U ou Xtream direto na TV, sem precisar do celular. */
@Composable
private fun ManualEntryForm(onSubmit: (PlaylistSource) -> Unit) {
    var selectedTab by remember { mutableStateOf(0) } // 0 = M3U, 1 = Xtream
    var m3uUrl by remember { mutableStateOf("") }
    var xtreamHost by remember { mutableStateOf("") }
    var xtreamUser by remember { mutableStateOf("") }
    var xtreamPass by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = CardBg,
        unfocusedContainerColor = CardBg,
        focusedBorderColor = Accent,
        unfocusedBorderColor = TextSecondary,
        focusedLabelColor = Accent,
        unfocusedLabelColor = TextSecondary,
        cursorColor = Accent,
    )

    Text("Digitar a lista na TV", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(16.dp))

    Row {
        listOf("Lista M3U", "Xtream Codes").forEachIndexed { index, title ->
            val selected = index == selectedTab
            Text(
                text = title,
                color = if (selected) Accent else TextSecondary,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                fontSize = 15.sp,
                modifier = Modifier
                    .padding(end = 24.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { selectedTab = index; formError = null }
                    .padding(6.dp)
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    if (selectedTab == 0) {
        OutlinedTextField(
            value = m3uUrl,
            onValueChange = { m3uUrl = it; formError = null },
            label = { Text("URL da lista M3U") },
            placeholder = { Text("http://seuservidor.com/lista.m3u") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        OutlinedTextField(
            value = xtreamHost,
            onValueChange = { xtreamHost = it; formError = null },
            label = { Text("Endereço do servidor") },
            placeholder = { Text("http://seuservidor.com:8080") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = xtreamUser,
            onValueChange = { xtreamUser = it; formError = null },
            label = { Text("Usuário") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = xtreamPass,
            onValueChange = { xtreamPass = it; formError = null },
            label = { Text("Senha") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (formError != null) {
        Spacer(Modifier.height(10.dp))
        Text(formError!!, color = Color(0xFFFF6B6B), fontSize = 13.sp)
    }

    Spacer(Modifier.height(20.dp))
    Button(
        onClick = {
            if (selectedTab == 0) {
                val url = m3uUrl.trim()
                val hostPart = url.removePrefix("http://").removePrefix("https://").trim()
                if (url.isBlank() || hostPart.length < 4 || !hostPart.contains(".")) {
                    formError = "Digite o endereço completo da lista (ex: http://seuservidor.com/lista.m3u)."
                } else {
                    onSubmit(PlaylistSource(type = SourceType.M3U, m3uUrl = url))
                }
            } else {
                val host = xtreamHost.trim()
                val hostPart = host.removePrefix("http://").removePrefix("https://").trim()
                if (host.isBlank() || hostPart.length < 4 || !hostPart.contains(".")) {
                    formError = "Digite o endereço completo do servidor (ex: http://seuservidor.com:8080)."
                } else if (xtreamUser.isBlank() || xtreamPass.isBlank()) {
                    formError = "Preencha usuário e senha."
                } else {
                    onSubmit(
                        PlaylistSource(
                            type = SourceType.XTREAM,
                            xtreamHost = host,
                            xtreamUser = xtreamUser.trim(),
                            xtreamPass = xtreamPass.trim(),
                        )
                    )
                }
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = Accent),
    ) {
        Text("Conectar", color = BgNavy)
    }
}

private val mainTabs = listOf("Início", "Ao vivo", "Filmes", "Séries", "Favoritos")

private fun currentTimeText(): String = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date())

private fun seasonSortKey(groupTitle: String): Int =
    Regex("\\d+").find(groupTitle)?.value?.toIntOrNull() ?: Int.MAX_VALUE

/**
 * Tela inicial: barra superior com abas/busca/relógio, menu de grupos à esquerda,
 * lista de canais no meio e um painel de prévia (com botão Assistir) à direita.
 * Em "Séries", abrir uma série troca a lista pelos episódios dela, agrupados por temporada.
 */
@Composable
fun HomeScreen(
    channels: List<Channel>,
    favorites: Set<String>,
    onToggleFavorite: (Channel) -> Unit,
    profiles: List<String>,
    activeProfile: String,
    onSwitchProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    accountValidity: String?,
    onPlay: (Channel) -> Unit,
    onLoadSeriesEpisodes: (Channel, (List<Channel>) -> Unit) -> Unit,
    onForgetPlaylist: () -> Unit,
    onOpenContact: () -> Unit,
) {
    var selectedMainTab by remember { mutableStateOf(0) } // 0 Início, 1 Ao vivo, 2 Filmes, 3 Séries, 4 Favoritos
    var showSettings by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<String?>(null) } // null = "Todos"
    var searchQuery by remember { mutableStateOf("") }
    var selectedChannel by remember { mutableStateOf<Channel?>(null) }
    var openSeries by remember { mutableStateOf<Channel?>(null) }
    var seriesEpisodes by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var loadingEpisodes by remember { mutableStateOf(false) }

    val liveChannels = remember(channels) { channels.filter { it.mediaType == MediaType.LIVE } }
    val movieChannels = remember(channels) { channels.filter { it.mediaType == MediaType.MOVIE } }
    val seriesChannels = remember(channels) { channels.filter { it.mediaType == MediaType.SERIES } }

    val destaques = remember(liveChannels, movieChannels, seriesChannels) {
        liveChannels.take(12).map { it.copy(groupTitle = "Em destaque: Ao vivo") } +
            movieChannels.take(12).map { it.copy(groupTitle = "Em destaque: Filmes") } +
            seriesChannels.take(12).map { it.copy(groupTitle = "Em destaque: Séries") }
    }

    val baseList = when (selectedMainTab) {
        1 -> liveChannels
        2 -> movieChannels
        3 -> seriesChannels
        4 -> channels.filter { it.id in favorites }
        else -> destaques
    }

    LaunchedEffect(selectedMainTab) {
        selectedGroup = null
        searchQuery = ""
        openSeries = null
    }

    LaunchedEffect(openSeries) {
        val series = openSeries
        when {
            series == null -> seriesEpisodes = emptyList()
            series.embeddedEpisodes != null -> {
                seriesEpisodes = series.embeddedEpisodes
                loadingEpisodes = false
            }
            series.seriesId != null -> {
                loadingEpisodes = true
                seriesEpisodes = emptyList()
                onLoadSeriesEpisodes(series) { episodes ->
                    seriesEpisodes = episodes
                    loadingEpisodes = false
                }
            }
            else -> seriesEpisodes = emptyList()
        }
    }

    val effectiveList = if (openSeries != null) seriesEpisodes else baseList

    val groups = remember(effectiveList, openSeries) {
        val counts = effectiveList.groupingBy { it.groupTitle }.eachCount().toList()
        if (openSeries != null) counts.sortedBy { seasonSortKey(it.first) } else counts.sortedByDescending { it.second }
    }

    val filtered = remember(effectiveList, selectedGroup, searchQuery) {
        effectiveList.filter { ch ->
            (selectedGroup == null || ch.groupTitle == selectedGroup) &&
                (searchQuery.isBlank() || ch.name.contains(searchQuery, ignoreCase = true))
        }
    }

    LaunchedEffect(filtered) {
        if (selectedChannel == null || filtered.none { it.id == selectedChannel?.id }) {
            selectedChannel = filtered.firstOrNull()
        }
    }

    var now by remember { mutableStateOf(currentTimeText()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = currentTimeText()
            delay(30_000)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BgNavy)) {
        TopBar(
            selectedMainTab = selectedMainTab,
            onSelectTab = { selectedMainTab = it; showSettings = false },
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it },
            now = now,
            profiles = profiles,
            activeProfile = activeProfile,
            onSwitchProfile = onSwitchProfile,
            onAddProfile = onAddProfile,
            accountValidity = accountValidity,
            onOpenSettings = { showSettings = true },
        )

        if (showSettings) {
            Column(modifier = Modifier.fillMaxSize().padding(28.dp)) {
                OutlinedButton(onClick = { showSettings = false }) {
                    Text("← Voltar")
                }
                Spacer(Modifier.height(20.dp))
                SettingsPanel(onForgetPlaylist = onForgetPlaylist, onOpenContact = onOpenContact)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                if (openSeries != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0E1726))
                            .clickable { openSeries = null }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("← Séries", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(10.dp))
                        Text(openSeries?.name ?: "", color = Color.White, fontSize = 13.sp, maxLines = 1)
                    }
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    GroupSidebar(
                        headerLabel = if (openSeries != null) "TEMPORADAS" else "GRUPOS",
                        allLabel = if (openSeries != null) "Todas" else "Todos",
                        groups = groups,
                        totalCount = effectiveList.size,
                        selectedGroup = selectedGroup,
                        onSelectGroup = { selectedGroup = it },
                    )

                    Box(
                        modifier = Modifier
                            .width(260.dp)
                            .fillMaxHeight()
                            .background(Color(0xFF0E1726))
                    ) {
                        when {
                            loadingEpisodes -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Accent)
                            }
                            filtered.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Nada por aqui ainda.", color = TextSecondary, fontSize = 13.sp)
                            }
                            else -> LazyColumn {
                                itemsIndexed(filtered, key = { _, ch -> ch.id }) { index, channel ->
                                    ChannelRow(
                                        index = index + 1,
                                        channel = channel,
                                        selected = channel.id == selectedChannel?.id,
                                        isFavorite = channel.id in favorites,
                                        onClick = { selectedChannel = channel },
                                        onToggleFavorite = { onToggleFavorite(channel) },
                                    )
                                }
                            }
                        }
                    }

                    val previewChannel = selectedChannel
                    val isSeriesContainer = previewChannel != null &&
                        previewChannel.mediaType == MediaType.SERIES &&
                        previewChannel.streamUrl.isBlank()

                    PreviewPanel(
                        channel = previewChannel,
                        isFavorite = previewChannel?.id in favorites,
                        actionLabel = if (isSeriesContainer) "Ver episódios" else "Assistir",
                        onAction = {
                            val ch = previewChannel ?: return@PreviewPanel
                            if (isSeriesContainer) openSeries = ch else onPlay(ch)
                        },
                        onToggleFavorite = { previewChannel?.let(onToggleFavorite) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    selectedMainTab: Int,
    onSelectTab: (Int) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    now: String,
    profiles: List<String>,
    activeProfile: String,
    onSwitchProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    accountValidity: String?,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0E1930))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = "NTZag",
            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(14.dp))

        mainTabs.forEachIndexed { index, title ->
            val selected = index == selectedMainTab
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) Accent else Color.Transparent)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(title, color = if (selected) BgNavy else TextSecondary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            }
        }

        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Buscar conteúdo", color = TextSecondary, fontSize = 13.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CardBg,
                unfocusedContainerColor = CardBg,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Accent,
                unfocusedBorderColor = Color.Transparent,
                cursorColor = Accent,
            ),
            modifier = Modifier.weight(1f).height(48.dp),
        )

        Spacer(Modifier.width(10.dp))
        ProfileMenu(profiles = profiles, activeProfile = activeProfile, onSwitchProfile = onSwitchProfile, onAddProfile = onAddProfile)

        if (accountValidity != null) {
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Schedule, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Validade: $accountValidity", color = TextSecondary, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.width(12.dp))
        Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = "Configurações",
            tint = TextSecondary,
            modifier = Modifier.size(22.dp).clickable(onClick = onOpenSettings),
        )
        Spacer(Modifier.width(14.dp))
        Text(now, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Ícone de conta: mostra o perfil ativo e deixa trocar ou criar um novo. */
@Composable
private fun ProfileMenu(
    profiles: List<String>,
    activeProfile: String,
    onSwitchProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(CardBg)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Person, contentDescription = "Perfil", tint = Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(activeProfile, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            profiles.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name, fontWeight = if (name == activeProfile) FontWeight.Medium else FontWeight.Normal) },
                    onClick = { onSwitchProfile(name); expanded = false },
                )
            }
            DropdownMenuItem(
                text = { Text("+ Novo perfil", color = Accent) },
                onClick = { expanded = false; showAddDialog = true },
            )
        }
    }

    if (showAddDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) onAddProfile(newName)
                    showAddDialog = false
                }) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancelar") }
            },
            title = { Text("Novo perfil") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Nome do perfil") },
                    singleLine = true,
                )
            },
        )
    }
}

@Composable
private fun GroupSidebar(
    headerLabel: String,
    allLabel: String,
    groups: List<Pair<String, Int>>,
    totalCount: Int,
    selectedGroup: String?,
    onSelectGroup: (String?) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .width(170.dp)
            .fillMaxHeight()
            .background(Color(0xFF0E1930))
            .padding(vertical = 14.dp, horizontal = 10.dp),
    ) {
        item {
            Text(
                headerLabel,
                color = TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
            )
            GroupRow(allLabel, totalCount, selectedGroup == null) { onSelectGroup(null) }
        }
        items(groups, key = { it.first }) { (name, count) ->
            GroupRow(name, count, selectedGroup == name) { onSelectGroup(name) }
        }
    }
}

@Composable
private fun GroupRow(name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(if (selected) CardBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(name, color = if (selected) Accent else Color.White, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(count.toString(), color = TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun ChannelRow(
    index: Int,
    channel: Channel,
    selected: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val isSeriesContainer = channel.mediaType == MediaType.SERIES && channel.streamUrl.isBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) CardBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (isSeriesContainer) "▸" else index.toString().padStart(3, '0'),
            color = if (selected) Accent else TextSecondary,
            fontSize = 10.sp,
            modifier = Modifier.width(26.dp),
        )
        Box(
            modifier = Modifier
                .size(width = 30.dp, height = 20.dp)
                .background(Color.White, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.logoUrl != null) {
                AsyncImage(model = channel.logoUrl, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Text(channel.name.take(2).uppercase(), color = BgNavy, fontSize = 9.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(channel.name, color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = "Favoritar",
            tint = if (isFavorite) Accent else TextSecondary,
            modifier = Modifier.size(16.dp).clickable(onClick = onToggleFavorite),
        )
    }
}

@Composable
private fun PreviewPanel(
    channel: Channel?,
    isFavorite: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (channel == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Selecione um item na lista", color = TextSecondary)
        }
        return
    }

    val isVod = channel.mediaType != MediaType.LIVE
    val typeLabel = when (channel.mediaType) {
        MediaType.MOVIE -> "FILME"
        MediaType.SERIES -> "SÉRIE"
        MediaType.LIVE -> "AO VIVO"
    }

    Box(modifier = modifier.fillMaxSize().padding(20.dp).clip(RoundedCornerShape(14.dp)).background(CardBg)) {
        // Fundo: a própria capa, bem apagada, pra dar clima de "página do filme".
        if (channel.logoUrl != null && isVod) {
            AsyncImage(
                model = channel.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.18f),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(listOf(CardBg.copy(alpha = 0.6f), CardBg))
                )
            )
        }

        if (isVod) {
            // Filme / série: capa grande em pé (2:3) à esquerda, informações à direita.
            Row(Modifier.fillMaxSize().padding(24.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgNavy),
                    contentAlignment = Alignment.Center,
                ) {
                    if (channel.logoUrl != null) {
                        AsyncImage(
                            model = channel.logoUrl,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(channel.name.take(2).uppercase(), color = Accent, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(28.dp))
                PreviewInfo(channel, typeLabel, isFavorite, actionLabel, onAction, onToggleFavorite, Modifier.weight(1f))
            }
        } else {
            // Canal ao vivo: logo grande numa faixa 16:9 em cima, informações embaixo.
            Column(Modifier.fillMaxSize().padding(24.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgNavy),
                    contentAlignment = Alignment.Center,
                ) {
                    if (channel.logoUrl != null) {
                        AsyncImage(
                            model = channel.logoUrl,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(0.6f),
                        )
                    } else {
                        Text(channel.name.take(2).uppercase(), color = Accent, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(20.dp))
                PreviewInfo(channel, typeLabel, isFavorite, actionLabel, onAction, onToggleFavorite, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PreviewInfo(
    channel: Channel,
    typeLabel: String,
    isFavorite: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Box(
            Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Accent.copy(alpha = 0.18f))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(typeLabel, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Text(channel.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp, maxLines = 3)
        Spacer(Modifier.height(6.dp))
        Text(channel.groupTitle, color = TextSecondary, fontSize = 14.sp, maxLines = 1)
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Accent),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text(actionLabel, color = BgNavy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.width(14.dp))
            OutlinedButton(onClick = onToggleFavorite, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) Accent else Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isFavorite) "Favorito" else "Favoritar", color = Color.White)
            }
        }
    }
}

@Composable
private fun SettingsPanel(onForgetPlaylist: () -> Unit, onOpenContact: () -> Unit) {
    Column {
        Text("Configurações", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onForgetPlaylist, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text("Trocar de lista (parear de novo)", color = BgNavy)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenContact) {
            Text("Precisa de ajuda?")
        }
        Spacer(Modifier.height(20.dp))
        Text("Versão ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = TextSecondary, fontSize = 12.sp)
    }
}

/** Tela de contato: QR do WhatsApp + telefone, pra suporte. Manter sempre. */
@Composable
fun ContatoTeste(onBack: () -> Unit) {
    val link = "https://wa.me/$WHATSAPP_NUMBER"
    val qrBitmap = remember { runCatching { QrCode.generate(link) }.getOrNull() }

    Box(
        modifier = Modifier.fillMaxSize().background(BgNavy),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Fala com a gente", color = Accent, fontSize = 24.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(20.dp))
            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "QR do WhatsApp",
                    modifier = Modifier
                        .size(220.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(16.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("WhatsApp: +$WHATSAPP_NUMBER", color = TextSecondary, fontSize = 16.sp)
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = onBack) {
                Text("Voltar")
            }
        }
    }
}
