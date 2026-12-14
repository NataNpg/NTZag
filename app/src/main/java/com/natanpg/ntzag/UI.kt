package com.natanpg.ntzag

import androidx.compose.foundation.Image
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import java.text.Collator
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

internal val BgNavy = Color(0xFF0E0818)
internal val Accent = Color(0xFF9B4DFF)
internal val CardBg = Color(0xFF1A1129)
internal val TextSecondary = Color(0xFFA99BC4)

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
internal fun ProfileMenu(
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
