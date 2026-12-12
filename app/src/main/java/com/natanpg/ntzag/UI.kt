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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private val mainTabs = listOf("Ao vivo", "Filmes/Séries", "Favoritos")

private fun currentTimeText(): String = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date())

/**
 * Tela inicial: barra superior com abas/busca/relógio, menu de grupos à esquerda,
 * lista de canais no meio e um painel de prévia (com botão Assistir) à direita.
 */
@Composable
fun HomeScreen(
    channels: List<Channel>,
    favorites: Set<String>,
    onToggleFavorite: (Channel) -> Unit,
    onPlay: (Channel) -> Unit,
    onForgetPlaylist: () -> Unit,
    onOpenContact: () -> Unit,
) {
    var selectedMainTab by remember { mutableStateOf(0) } // 0 Ao vivo, 1 Filmes/Séries, 2 Favoritos
    var showSettings by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<String?>(null) } // null = "Todos"
    var searchQuery by remember { mutableStateOf("") }
    var selectedChannel by remember { mutableStateOf<Channel?>(null) }

    val liveChannels = remember(channels) { channels.filter { it.id.startsWith("live_") || it.id.startsWith("m3u_") } }
    val vodChannels = remember(channels) { channels.filter { it.id.startsWith("vod_") } }

    val baseList = when (selectedMainTab) {
        1 -> vodChannels
        2 -> channels.filter { it.id in favorites }
        else -> liveChannels
    }

    LaunchedEffect(selectedMainTab) {
        selectedGroup = null
        searchQuery = ""
    }

    val groups = remember(baseList) {
        baseList.groupingBy { it.groupTitle }.eachCount().toList().sortedByDescending { it.second }
    }

    val filtered = remember(baseList, selectedGroup, searchQuery) {
        baseList.filter { ch ->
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
            Row(modifier = Modifier.fillMaxSize()) {
                GroupSidebar(
                    groups = groups,
                    totalCount = baseList.size,
                    selectedGroup = selectedGroup,
                    onSelectGroup = { selectedGroup = it },
                )

                Box(
                    modifier = Modifier
                        .width(260.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF0E1726))
                ) {
                    if (filtered.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Nada por aqui ainda.", color = TextSecondary, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn {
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

                PreviewPanel(
                    channel = selectedChannel,
                    isFavorite = selectedChannel?.id in favorites,
                    onPlay = { selectedChannel?.let(onPlay) },
                    onToggleFavorite = { selectedChannel?.let(onToggleFavorite) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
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

@Composable
private fun GroupSidebar(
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
                "CANAIS",
                color = TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
            )
            GroupRow("Todos", totalCount, selectedGroup == null) { onSelectGroup(null) }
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) CardBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            index.toString().padStart(3, '0'),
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
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(20.dp)) {
        if (channel == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Selecione um canal na lista", color = TextSecondary)
            }
            return@Column
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(CardBg, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.logoUrl != null) {
                AsyncImage(model = channel.logoUrl, contentDescription = channel.name, modifier = Modifier.size(90.dp))
            } else {
                Text(channel.name.take(2).uppercase(), color = Accent, fontSize = 40.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(channel.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = "Favoritar",
                tint = if (isFavorite) Accent else TextSecondary,
                modifier = Modifier.size(22.dp).clickable(onClick = onToggleFavorite),
            )
        }
        Text(channel.groupTitle, color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onPlay, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text("Assistir", color = BgNavy, fontWeight = FontWeight.Medium)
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
