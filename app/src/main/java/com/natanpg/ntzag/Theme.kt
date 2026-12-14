package com.natanpg.ntzag

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Paleta roxa escura (inspirada no visual de referência).
internal val Surface1 = Color(0xFF1A1129)
internal val Surface2 = Color(0xFF241A38)
internal val Surface3 = Color(0xFF2F2348)
internal val AccentLight = Color(0xFFC9A2FF)
internal val TextMain = Color(0xFFF4EFFF)
internal val TextDim = Color(0xFFA99BC4)
internal val Hairline = Color(0x22FFFFFF)

fun ratingColor(v: Double): Color = when {
    v >= 7.0 -> Color(0xFF3FB950)
    v >= 5.5 -> Color(0xFFE3B341)
    else -> Color(0xFFE5534B)
}

/** Chave TMDB atual — quando muda, as capas são buscadas de novo. */
val LocalTmdbKey = compositionLocalOf { "" }

/**
 * Item clicável pensado pro controle remoto: mostra borda roxa e cresce um pouco
 * quando está em foco (senão não dá pra saber onde o cursor está na TV).
 */
@Composable
fun Modifier.tvClick(
    shape: Shape = RoundedCornerShape(10.dp),
    scale: Float = 1.05f,
    border: Boolean = true,
    onFocus: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) scale else 1f, label = "tvScale")
    return this
        .onFocusChanged {
            if (focused != it.isFocused) {
                focused = it.isFocused
                onFocus?.invoke(it.isFocused)
            }
        }
        .graphicsLayer { scaleX = s; scaleY = s }
        .then(if (focused && border) Modifier.border(3.dp, AccentLight, shape) else Modifier)
        .clip(shape)
        .clickable(onClick = onClick)
}

/** Capa/fundo/nota do TMDB pra um item (null enquanto carrega ou sem chave). */
@Composable
fun rememberArt(item: Channel?): TmdbArt? {
    val key = LocalTmdbKey.current
    var art by remember(item?.id, key) { mutableStateOf<TmdbArt?>(null) }
    LaunchedEffect(item?.id, key) {
        if (item != null && key.isNotBlank() && item.mediaType != MediaType.LIVE) {
            art = Tmdb.art(item)
        }
    }
    return art
}

@Composable
fun RatingBadge(vote: Double, modifier: Modifier = Modifier, big: Boolean = false) {
    Box(
        modifier
            .clip(RoundedCornerShape(5.dp))
            .background(ratingColor(vote))
            .padding(horizontal = if (big) 10.dp else 6.dp, vertical = if (big) 4.dp else 2.dp)
    ) {
        Text(
            "★ " + String.format(java.util.Locale.US, "%.1f", vote) + if (big) "/10" else "",
            color = Color.White,
            fontSize = if (big) 14.sp else 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun Chip(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (strong) Accent else Surface3)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium)
    }
}
