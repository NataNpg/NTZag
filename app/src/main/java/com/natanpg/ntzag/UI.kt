package com.natanpg.ntzag

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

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

private val tabs = listOf("Início", "Canais", "Filmes/Séries", "Config")

/** Tela inicial: abas e grade de canais/filmes carregados da lista. */
@Composable
fun HomeScreen(
    channels: List<Channel>,
    onPlay: (Channel) -> Unit,
    onForgetPlaylist: () -> Unit,
    onOpenContact: () -> Unit,
) {
    var selectedTab by remember { mutableStateOf(0) }

    val liveChannels = remember(channels) { channels.filter { it.id.startsWith("live_") || it.id.startsWith("m3u_") } }
    val vodChannels = remember(channels) { channels.filter { it.id.startsWith("vod_") } }

    val visible = when (selectedTab) {
        1 -> liveChannels
        2 -> vodChannels
        else -> channels
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgNavy)
            .padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { index, title ->
                val selected = index == selectedTab
                Text(
                    text = title,
                    color = if (selected) Accent else TextSecondary,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .padding(end = 28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { selectedTab = index }
                        .padding(4.dp)
                )
            }
        }
        Spacer(Modifier.height(20.dp))

        when {
            selectedTab == 3 -> SettingsPanel(onForgetPlaylist = onForgetPlaylist, onOpenContact = onOpenContact)
            visible.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nada por aqui ainda.", color = TextSecondary)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(visible, key = { it.id }) { channel ->
                    ChannelCard(channel, onClick = { onPlay(channel) })
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(channel: Channel, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .height(150.dp)
            .background(CardBg, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logoUrl != null) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(channel.name.take(2).uppercase(), color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            channel.name,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
        )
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
