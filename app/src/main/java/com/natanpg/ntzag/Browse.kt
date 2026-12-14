package com.natanpg.ntzag

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// Estrutura geral: barra de cima (Início · Ao vivo · Filmes · Séries) + página.
// ============================================================================

private enum class SortMode(val label: String) { SERVER("Ordem do servidor"), RECENT("Adicionados recentemente"), AZ("Nome (A–Z)") }

private val ptCollator: Collator = Collator.getInstance(Locale("pt", "BR")).apply { strength = Collator.PRIMARY }

private fun sortItems(list: List<Channel>, mode: SortMode): List<Channel> = when (mode) {
    SortMode.SERVER -> list
    SortMode.AZ -> list.sortedWith { a, b -> ptCollator.compare(Tmdb.cleanTitle(a.name).first, Tmdb.cleanTitle(b.name).first) }
    SortMode.RECENT ->
        if (list.any { it.addedAt != null }) {
            list.sortedByDescending { it.addedAt ?: 0L }
        } else {
            // Sem data do painel (comum em M3U): ano no nome, depois o que veio por último na lista.
            list.withIndex()
                .sortedWith(compareByDescending<IndexedValue<Channel>> { yearInName(it.value.name) ?: Tmdb.cleanTitle(it.value.name).second ?: 0 }.thenByDescending { it.index })
                .map { it.value }
        }
}

private fun nowText(): String = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date())

private const val SEL_ALL = "\u0000all"
private const val SEL_FAV = "\u0000fav"
private const val SEL_RECENT = "\u0000recent"

@Composable
fun HomeScreen(app: AppState, initialTab: Int = 0, initialPage: String? = null, onOpenContact: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(initialTab) } // 0 Início · 1 Ao vivo · 2 Filmes · 3 Séries
    var showSettings by rememberSaveable { mutableStateOf(initialPage == "settings") }
    var movieId by rememberSaveable { mutableStateOf(initialPage?.takeIf { it.startsWith("m") }) }
    var seriesId by rememberSaveable { mutableStateOf(initialPage?.takeIf { it.startsWith("s") && it != "settings" }) }

    val channels = app.channels
    val byId = remember(channels) { channels.associateBy { it.id } }
    val movie = movieId?.let { byId[it] }
    val series = seriesId?.let { byId[it] }

    fun open(item: Channel) {
        when {
            item.mediaType == MediaType.SERIES && item.streamUrl.isBlank() -> seriesId = item.id
            item.mediaType == MediaType.MOVIE -> movieId = item.id
            else -> app.play(item)
        }
    }

    BackHandler(enabled = showSettings || movieId != null || seriesId != null || tab != 0) {
        when {
            showSettings -> showSettings = false
            movieId != null -> movieId = null
            seriesId != null -> seriesId = null
            else -> tab = 0
        }
    }

    CompositionLocalProvider(LocalTmdbKey provides app.tmdbKey) {
        Column(Modifier.fillMaxSize().background(BgNavy)) {
            val pageOpen = showSettings || movie != null || series != null
            if (!pageOpen) {
                TopNav(
                    tab = tab,
                    onTab = { tab = it },
                    app = app,
                    onSettings = { showSettings = true },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showSettings -> SettingsPage(app, onBack = { showSettings = false }, onOpenContact = onOpenContact)
                    movie != null -> MovieDetailPage(app, movie, onBack = { movieId = null })
                    series != null -> SeriesPage(app, series, onBack = { seriesId = null })
                    tab == 0 -> HomePage(app, byId, onOpen = ::open, onSeeAll = { tab = it })
                    tab == 1 -> LiveBrowser(app)
                    tab == 2 -> VodBrowser(app, MediaType.MOVIE, onOpen = ::open, onBack = { tab = 0 })
                    else -> VodBrowser(app, MediaType.SERIES, onOpen = ::open, onBack = { tab = 0 })
                }
            }
        }
    }
}

@Composable
private fun TopNav(tab: Int, onTab: (Int) -> Unit, app: AppState, onSettings: () -> Unit) {
    var now by remember { mutableStateOf(nowText()) }
    LaunchedEffect(Unit) { while (true) { now = nowText(); delay(20_000) } }

    Row(
        Modifier.fillMaxWidth().background(Surface1).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = null,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text("NTZag", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)

        Spacer(Modifier.weight(1f))
        listOf(
            Triple("Início", Icons.Filled.Home, 0),
            Triple("Ao vivo", Icons.Filled.LiveTv, 1),
            Triple("Filmes", Icons.Filled.Movie, 2),
            Triple("Séries", Icons.Filled.VideoLibrary, 3),
        ).forEach { (label, icon, i) ->
            val selected = tab == i
            Row(
                Modifier
                    .padding(horizontal = 4.dp)
                    .tvClick(RoundedCornerShape(20.dp), scale = 1.04f) { onTab(i) }
                    .background(if (selected) Accent else Color.Transparent, RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (selected) Color.White else TextDim, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(label, color = if (selected) Color.White else TextDim, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.weight(1f))

        app.accountValidity?.let {
            Text("Validade: $it", color = TextDim, fontSize = 12.sp)
            Spacer(Modifier.width(14.dp))
        }
        Box(
            Modifier.size(38.dp).tvClick(CircleShape, scale = 1.1f, onClick = onSettings).background(Surface2, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Settings, "Configurações", tint = TextMain, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(10.dp))
        ProfileMenu(app.profiles, app.activeProfile, app::switchProfile, app::addProfile)
        Spacer(Modifier.width(14.dp))
        Box(Modifier.background(Surface2, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(now, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================================
// Início: banner grande + fileiras (Continuar assistindo, Recentes, Séries, Favoritos)
// ============================================================================

@Composable
private fun HomePage(app: AppState, byId: Map<String, Channel>, onOpen: (Channel) -> Unit, onSeeAll: (Int) -> Unit) {
    val channels = app.channels
    val movies = remember(channels) { channels.filter { it.mediaType == MediaType.MOVIE } }
    val seriesList = remember(channels) { channels.filter { it.mediaType == MediaType.SERIES } }
    val live = remember(channels) { channels.filter { it.mediaType == MediaType.LIVE } }
    val recentMovies = remember(movies) { sortItems(movies, SortMode.RECENT).take(30) }
    val recentSeries = remember(seriesList) { sortItems(seriesList, SortMode.RECENT).take(30) }

    val continueItems = remember(app.watch, byId) {
        app.watch.values
            .filter { it.parentId == null && it.type != MediaType.LIVE && !it.finished && it.positionMs > 0 }
            .sortedByDescending { it.lastWatched }
            .take(20)
            .map { e -> (byId[e.id] ?: e.toChannel()) to e.fraction }
    }
    val favItems = remember(app.favorites, byId) { app.favorites.mapNotNull { byId[it] }.take(30) }
    val heroItems = remember(recentMovies, recentSeries) {
        (recentMovies.take(6) + recentSeries.take(3)).take(8)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        if (heroItems.isNotEmpty()) item { Hero(app, heroItems, onOpen) }
        if (continueItems.isNotEmpty()) item {
            PosterRow("Continuar assistindo", Icons.Filled.History, continueItems.map { it.first }, app, onOpen,
                progress = continueItems.associate { it.first.id to it.second })
        }
        if (recentMovies.isNotEmpty()) item {
            PosterRow("Filmes adicionados recentemente", Icons.Filled.TrendingUp, recentMovies, app, onOpen, onSeeAll = { onSeeAll(2) })
        }
        if (recentSeries.isNotEmpty()) item {
            PosterRow("Séries recentes", Icons.Filled.VideoLibrary, recentSeries, app, onOpen, onSeeAll = { onSeeAll(3) })
        }
        if (favItems.isNotEmpty()) item {
            PosterRow("Meus favoritos", Icons.Filled.Favorite, favItems, app, onOpen)
        }
        if (live.isNotEmpty()) item {
            SectionHeader("Canais ao vivo", Icons.Filled.LiveTv, onSeeAll = { onSeeAll(1) })
            LazyRow(contentPadding = PaddingValues(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(live.take(30), key = { it.id }) { ch ->
                    Column(Modifier.width(170.dp)) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                .tvClick { app.play(ch) }
                                .background(Surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (ch.logoUrl != null) AsyncImage(ch.logoUrl, ch.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(0.7f))
                            else Text(ch.name.take(3).uppercase(), color = AccentLight, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(ch.name, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(app: AppState, items: List<Channel>, onOpen: (Channel) -> Unit) {
    var index by rememberSaveable { mutableStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val item = items[index.coerceIn(0, items.lastIndex)]
    LaunchedEffect(index, paused) {
        if (!paused) { delay(9_000); index = (index + 1) % items.size }
    }
    val art = rememberArt(item)
    var details by remember(item.id) { mutableStateOf<TmdbDetails?>(null) }
    LaunchedEffect(art) { details = art?.let { Tmdb.details(it) } }
    val isSeries = item.mediaType == MediaType.SERIES
    val (title, year) = remember(item.name) { Tmdb.cleanTitle(item.name) }

    Box(
        Modifier.fillMaxWidth().height(310.dp).padding(start = 32.dp, end = 32.dp, top = 16.dp)
            .clip(RoundedCornerShape(18.dp)).background(Surface1)
    ) {
        AsyncImage(
            model = Tmdb.backdropUrl(art?.backdrop) ?: Tmdb.posterUrl(art?.poster, "w780") ?: item.logoUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(BgNavy.copy(alpha = 0.95f), BgNavy.copy(alpha = 0.55f), Color.Transparent))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, BgNavy.copy(alpha = 0.6f)))))

        Column(Modifier.align(Alignment.CenterStart).padding(start = 48.dp, end = 48.dp).fillMaxWidth(0.62f)) {
            Chip("EM ALTA #${index + 1}", strong = true)
            Spacer(Modifier.height(12.dp))
            Text(title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 38.sp, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val meta = listOfNotNull(
                    details?.genres?.take(2)?.joinToString(", ")?.ifBlank { null },
                    if (isSeries) "Série" else "Filme",
                    (details?.releaseDate?.take(4) ?: year?.toString()),
                ).joinToString("  •  ")
                Text(meta, color = TextMain, fontSize = 15.sp)
                (details?.vote ?: art?.vote)?.let { Spacer(Modifier.width(12.dp)); RatingBadge(it) }
            }
            details?.cast?.takeIf { it.isNotEmpty() }?.let {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.People, null, tint = TextDim, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(it.take(5).joinToString(", "), color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(if (isSeries) "Ver episódios" else "Assistir", Icons.Filled.PlayArrow, onFocus = { paused = it }) {
                    if (isSeries) onOpen(item) else app.play(item)
                }
                Spacer(Modifier.width(12.dp))
                val fav = item.id in app.favorites
                RoundIconButton(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, onFocus = { paused = it }) { app.toggleFavorite(item.id) }
                Spacer(Modifier.width(12.dp))
                RoundIconButton(Icons.Filled.Info, onFocus = { paused = it }) { onOpen(item) }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 20.dp)) {
            RoundIconButton(Icons.Filled.ChevronLeft, onFocus = { paused = it }) { index = (index - 1 + items.size) % items.size }
            Spacer(Modifier.width(10.dp))
            RoundIconButton(Icons.Filled.ChevronRight, onFocus = { paused = it }) { index = (index + 1) % items.size }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items.indices.forEach { i ->
                Box(Modifier.size(width = if (i == index) 22.dp else 8.dp, height = 6.dp).clip(CircleShape).background(if (i == index) Accent else Color(0x66FFFFFF)))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, icon: ImageVector, onSeeAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(Surface2, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = AccentLight, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (onSeeAll != null) {
            Text(
                "Ver tudo",
                color = AccentLight,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tvClick(RoundedCornerShape(6.dp), onClick = onSeeAll).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PosterRow(
    title: String,
    icon: ImageVector,
    items: List<Channel>,
    app: AppState,
    onOpen: (Channel) -> Unit,
    progress: Map<String, Float> = emptyMap(),
    onSeeAll: (() -> Unit)? = null,
) {
    SectionHeader(title, icon, onSeeAll)
    LazyRow(contentPadding = PaddingValues(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(items, key = { it.id }) { item ->
            PosterCard(item, width = 130.dp, isFavorite = item.id in app.favorites, progress = progress[item.id]) { onOpen(item) }
        }
    }
}

@Composable
private fun PosterCard(item: Channel, width: Dp?, isFavorite: Boolean, progress: Float? = null, onClick: () -> Unit) {
    val art = rememberArt(item)
    val (title, year) = remember(item.name) { Tmdb.cleanTitle(item.name) }
    var focused by remember { mutableStateOf(false) }
    Column(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .tvClick(RoundedCornerShape(10.dp), onFocus = { focused = it }, onClick = onClick)
                .background(Surface2),
            contentAlignment = Alignment.Center,
        ) {
            val img = Tmdb.posterUrl(art?.poster) ?: item.logoUrl
            if (img != null) {
                AsyncImage(img, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(title, color = TextDim, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(10.dp))
            }
            art?.vote?.let { RatingBadge(it, Modifier.align(Alignment.TopStart).padding(7.dp)) }
            if (isFavorite) {
                Icon(Icons.Filled.Favorite, null, tint = Color(0xFFFF5C93), modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(18.dp))
            }
            if (focused) {
                Box(Modifier.size(46.dp).background(Color(0xAA000000), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
            if (progress != null && progress > 0f) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0x66000000))) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            title + (year?.let { " - $it" } ?: ""),
            color = if (focused) AccentLight else TextMain,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            lineHeight = 16.sp,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PrimaryButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, onFocus: ((Boolean) -> Unit)? = null, onClick: () -> Unit) {
    Row(
        modifier
            .tvClick(RoundedCornerShape(12.dp), scale = 1.06f, onFocus = onFocus, onClick = onClick)
            .background(Accent, RoundedCornerShape(12.dp))
            .padding(horizontal = 26.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SecondaryButton(text: String, icon: ImageVector?, onFocus: ((Boolean) -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .tvClick(RoundedCornerShape(12.dp), scale = 1.06f, onFocus = onFocus, onClick = onClick)
            .background(Surface3, RoundedCornerShape(12.dp))
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RoundIconButton(icon: ImageVector, size: Dp = 48.dp, onFocus: ((Boolean) -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(size)
            .tvClick(RoundedCornerShape(12.dp), scale = 1.1f, onFocus = onFocus, onClick = onClick)
            .background(Color(0x55FFFFFF).copy(alpha = 0.18f), RoundedCornerShape(12.dp))
            .border(1.dp, Hairline, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}

@Composable
private fun BackChip(onBack: () -> Unit) {
    RoundIconButton(Icons.Filled.ArrowBack, size = 44.dp, onClick = onBack)
}

// ============================================================================
// Painel de categorias (esquerda): busca, Recentes, Favoritos, Todos e grupos
// ============================================================================

@Composable
private fun CategoryPanel(
    title: String,
    icon: ImageVector,
    query: String,
    onQuery: (String) -> Unit,
    recentCount: Int,
    favCount: Int,
    totalCount: Int,
    groups: List<Pair<String, Int>>,
    selected: String,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    width: Dp = 260.dp,
) {
    var searching by remember { mutableStateOf(false) }
    Column(Modifier.width(width).fillMaxHeight().background(Surface1)) {
        Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChip(onBack)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(34.dp).background(Accent, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(title, color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                .tvClick(RoundedCornerShape(10.dp), scale = 1.02f) { searching = true }
                .background(Surface2, RoundedCornerShape(10.dp))
                .border(1.dp, if (query.isNotBlank()) Accent else Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, tint = TextDim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(query.ifBlank { "Buscar" }, color = if (query.isBlank()) TextDim else TextMain, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
            if (query.isNotBlank()) Icon(Icons.Filled.Close, "Limpar", tint = TextDim, modifier = Modifier.size(18.dp).tvClick(CircleShape) { onQuery("") })
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            item { CategoryRow("Assistidos recentemente", recentCount, selected == SEL_RECENT, Icons.Filled.History) { onSelect(SEL_RECENT) } }
            item { CategoryRow("Meus favoritos", favCount, selected == SEL_FAV, Icons.Filled.Favorite) { onSelect(SEL_FAV) } }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 8.dp), color = Hairline) }
            item { CategoryRow("Todos", totalCount, selected == SEL_ALL, null) { onSelect(SEL_ALL) } }
            items(groups, key = { it.first }) { (name, count) ->
                CategoryRow(name, count, selected == name, null) { onSelect(name) }
            }
        }
    }
    if (searching) SearchDialog(query, onDismiss = { searching = false }, onSearch = { onQuery(it); searching = false })
}

@Composable
private fun CategoryRow(name: String, count: Int, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .tvClick(RoundedCornerShape(8.dp), scale = 1.02f, onClick = onClick)
            .background(if (selected) Accent.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) AccentLight else TextDim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(name, color = if (selected) Color.White else TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(count.toString(), color = if (selected) AccentLight else TextDim, fontSize = 13.sp)
    }
}

@Composable
private fun SearchDialog(initial: String, onDismiss: () -> Unit, onSearch: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        title = { Text("Buscar", color = TextMain) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Nome do filme, série ou canal") },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = Accent, cursorColor = Accent),
                modifier = Modifier.focusRequester(fr),
            )
        },
        confirmButton = { TextButton(onClick = { onSearch(text.trim()) }) { Text("Buscar", color = AccentLight) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextDim) } },
    )
}

/** Grupos na ORDEM DO SERVIDOR (ordem em que aparecem na lista). */
private fun groupsOf(list: List<Channel>): List<Pair<String, Int>> {
    val counts = LinkedHashMap<String, Int>()
    for (ch in list) counts[ch.groupTitle] = (counts[ch.groupTitle] ?: 0) + 1
    return counts.toList()
}

// ============================================================================
// Filmes / Séries: painel de categorias + grade de capas + ordenação
// ============================================================================

@Composable
private fun VodBrowser(app: AppState, kind: MediaType, onOpen: (Channel) -> Unit, onBack: () -> Unit) {
    val key = kind.name
    var selected by rememberSaveable(key) { mutableStateOf(SEL_ALL) }
    var query by rememberSaveable(key) { mutableStateOf("") }
    var sortName by rememberSaveable(key) { mutableStateOf(SortMode.SERVER.name) }
    val sort = SortMode.valueOf(sortName)

    val all = remember(app.channels, kind) { app.channels.filter { it.mediaType == kind } }
    val groups = remember(all) { groupsOf(all) }
    val favs = remember(all, app.favorites) { all.filter { it.id in app.favorites } }
    val recent = remember(all, app.watch) {
        val ids = app.watch.values.sortedByDescending { it.lastWatched }.map { it.id }
        val pos = ids.withIndex().associate { it.value to it.index }
        all.filter { it.id in pos }.sortedBy { pos[it.id] }
    }

    val shown = remember(all, selected, query, sort, favs, recent) {
        val base = when (selected) {
            SEL_ALL -> all
            SEL_FAV -> favs
            SEL_RECENT -> recent
            else -> all.filter { it.groupTitle == selected }
        }
        val filtered = if (query.isBlank()) base else base.filter { it.name.contains(query, ignoreCase = true) }
        if (selected == SEL_RECENT) filtered else sortItems(filtered, sort)
    }

    Row(Modifier.fillMaxSize()) {
        CategoryPanel(
            title = if (kind == MediaType.MOVIE) "Filmes" else "Séries",
            icon = if (kind == MediaType.MOVIE) Icons.Filled.Movie else Icons.Filled.VideoLibrary,
            query = query,
            onQuery = { query = it },
            recentCount = recent.size,
            favCount = favs.size,
            totalCount = all.size,
            groups = groups,
            selected = selected,
            onSelect = { selected = it },
            onBack = onBack,
        )
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val label = when (selected) {
                    SEL_ALL -> "Todos"; SEL_FAV -> "Meus favoritos"; SEL_RECENT -> "Assistidos recentemente"; else -> selected
                }
                Text(label, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(10.dp))
                Text("${shown.size} títulos", color = TextDim, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                SortDropdown(sort) { sortName = it.name }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (selected == SEL_FAV) "Nenhum favorito ainda." else "Nada por aqui.", color = TextDim, fontSize = 15.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(118.dp),
                    contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 32.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    gridItems(shown, key = { it.id }) { item ->
                        val w = app.watch[item.id]
                        PosterCard(item, width = null, isFavorite = item.id in app.favorites, progress = w?.takeIf { !it.finished }?.fraction) { onOpen(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SortDropdown(current: SortMode, onChange: (SortMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.tvClick(RoundedCornerShape(10.dp), scale = 1.04f) { open = true }
                .background(Surface2, RoundedCornerShape(10.dp))
                .border(1.dp, Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Sort, null, tint = AccentLight, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(current.label, color = TextMain, fontSize = 14.sp)
            Icon(Icons.Filled.ArrowDropDown, null, tint = TextDim)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Surface2)) {
            SortMode.values().forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.label, color = if (m == current) AccentLight else TextMain) },
                    onClick = { onChange(m); open = false },
                )
            }
        }
    }
}

// ============================================================================
// Ao vivo: categorias | lista de canais | prévia tocando ao lado
// ============================================================================

@Composable
private fun LiveBrowser(app: AppState) {
    var selected by rememberSaveable { mutableStateOf(SEL_ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }

    val all = remember(app.channels) { app.channels.filter { it.mediaType == MediaType.LIVE } }
    val groups = remember(all) { groupsOf(all) }
    val favs = remember(all, app.favorites) { all.filter { it.id in app.favorites } }
    val recent = remember(all, app.watch) {
        val pos = app.watch.values.sortedByDescending { it.lastWatched }.map { it.id }.withIndex().associate { it.value to it.index }
        all.filter { it.id in pos }.sortedBy { pos[it.id] }
    }
    val shown = remember(all, selected, query, favs, recent) {
        val base = when (selected) {
            SEL_ALL -> all; SEL_FAV -> favs; SEL_RECENT -> recent
            else -> all.filter { it.groupTitle == selected }
        }
        if (query.isBlank()) base else base.filter { it.name.contains(query, ignoreCase = true) }
    }
    val preview = previewId?.let { id -> all.firstOrNull { it.id == id } }
    var now by remember { mutableStateOf(nowText()) }
    LaunchedEffect(Unit) { while (true) { now = nowText(); delay(20_000) } }

    Row(Modifier.fillMaxSize()) {
        CategoryPanel(
            title = "Ao vivo",
            icon = Icons.Filled.LiveTv,
            query = query,
            onQuery = { query = it },
            recentCount = recent.size,
            favCount = favs.size,
            totalCount = all.size,
            groups = groups,
            selected = selected,
            onSelect = { selected = it },
            onBack = {},
            width = 230.dp,
        )
        Box(Modifier.width(290.dp).fillMaxHeight().background(Color(0xFF140D20))) {
            if (shown.isEmpty()) {
                Text("Nada por aqui.", color = TextDim, modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(contentPadding = PaddingValues(8.dp)) {
                    itemsIndexed(shown, key = { _, c -> c.id }) { i, ch ->
                        LiveRow(i + 1, ch, playing = ch.id == previewId, isFav = ch.id in app.favorites) {
                            if (previewId == ch.id) app.play(ch) else previewId = ch.id
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(22.dp)) {
            if (preview == null) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Surface1), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.LiveTv, null, tint = Accent, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Escolha um canal na lista", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("OK uma vez: assiste aqui · OK de novo: tela cheia", color = TextDim, fontSize = 14.sp)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 64.dp, height = 44.dp).background(Surface2, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        if (preview.logoUrl != null) AsyncImage(preview.logoUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(0.8f))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(preview.name, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(preview.groupTitle, color = TextDim, fontSize = 13.sp, maxLines = 1)
                    }
                    Box(Modifier.background(Surface2, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(now, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    val fav = preview.id in app.favorites
                    RoundIconButton(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, size = 42.dp) { app.toggleFavorite(preview.id) }
                    Spacer(Modifier.width(10.dp))
                    RoundIconButton(Icons.Filled.Fullscreen, size = 42.dp) { app.play(preview) }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                    InlineVideo(preview.streamUrl, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).background(Color(0xFFE5534B), RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("AO VIVO", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Aperte OK de novo no canal (ou no botão de tela cheia) pra assistir em tela cheia.", color = TextDim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LiveRow(number: Int, ch: Channel, playing: Boolean, isFav: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .tvClick(RoundedCornerShape(10.dp), scale = 1.02f, onFocus = { focused = it }, onClick = onClick)
            .background(if (playing) Accent.copy(alpha = 0.35f) else if (focused) Surface2 else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(34.dp).background(if (playing) Accent else Color.Transparent, RoundedCornerShape(5.dp)).padding(vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) { Text(number.toString(), color = if (playing) Color.White else TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(width = 48.dp, height = 34.dp).background(Surface3, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            if (ch.logoUrl != null) AsyncImage(ch.logoUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(0.85f))
            else Text(ch.name.take(2).uppercase(), color = AccentLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ch.groupTitle, color = TextDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isFav) Icon(Icons.Filled.Favorite, null, tint = Color(0xFFFF5C93), modifier = Modifier.size(14.dp))
    }
}

// ============================================================================
// Página do filme
// ============================================================================

@Composable
private fun MovieDetailPage(app: AppState, item: Channel, onBack: () -> Unit) {
    val art = rememberArt(item)
    var tmdb by remember(item.id) { mutableStateOf<TmdbDetails?>(null) }
    var panel by remember(item.id) { mutableStateOf<MediaDetails?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    LaunchedEffect(art) { if (art != null) tmdb = Tmdb.details(art) }
    LaunchedEffect(item.id) { app.loadDetails(item) { panel = it; loading = false } }

    val (title, year) = remember(item.name) { Tmdb.cleanTitle(item.name) }
    val watch = app.watch[item.id]
    val resume = app.resumePosition(item)
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(item.id) { delay(150); runCatching { playFocus.requestFocus() } }

    val poster = Tmdb.posterUrl(art?.poster, "w500") ?: panel?.cover ?: item.logoUrl
    val backdrop = Tmdb.backdropUrl(art?.backdrop) ?: panel?.backdrop ?: poster
    val overview = tmdb?.overview ?: panel?.plot
    val genres = tmdb?.genres?.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: panel?.genre
    val vote = tmdb?.vote ?: art?.vote ?: panel?.rating?.replace(',', '.')?.toDoubleOrNull()
    val runtime = tmdb?.runtimeMin?.let { "${it / 60}h ${it % 60}min" } ?: panel?.duration
    val release = tmdb?.releaseDate ?: panel?.releaseDate ?: year?.toString()
    val cast = tmdb?.cast?.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: panel?.cast
    val director = tmdb?.director ?: panel?.director
    val is4k = Regex("(?i)\\b(4k|uhd|2160p)\\b").containsMatchIn(item.name + " " + item.groupTitle)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(470.dp)) {
            AsyncImage(backdrop, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(BgNavy, BgNavy.copy(alpha = 0.85f), BgNavy.copy(alpha = 0.35f)))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, BgNavy))))
            Box(Modifier.padding(24.dp)) { BackChip(onBack) }
            Row(Modifier.padding(start = 48.dp, top = 86.dp, end = 48.dp)) {
                Box(Modifier.width(230.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Surface2)) {
                    if (poster != null) AsyncImage(poster, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(34.dp))
                Column(Modifier.weight(1f)) {
                    Text(title + (year?.let { " - $it" } ?: ""), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 40.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        vote?.let { RatingBadge(it, big = true) }
                        Chip(item.groupTitle)
                        genres?.let { Chip(it) }
                        if (is4k) Chip("4K", strong = true)
                        runtime?.let { Chip(it) }
                    }
                    cast?.let {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.background(Color(0x33000000), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.People, null, tint = TextDim, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(it, color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(if (resume > 0) "Continuar assistindo" else "Assistir", Icons.Filled.PlayArrow, Modifier.focusRequester(playFocus)) {
                            app.play(item)
                        }
                        if (resume > 0) {
                            Spacer(Modifier.width(12.dp))
                            SecondaryButton("Do início", Icons.Filled.Replay) {
                                app.recordProgress(item, null, 0L, watch?.durationMs ?: 0L, newSession = false)
                                app.play(item)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        val fav = item.id in app.favorites
                        RoundIconButton(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) { app.toggleFavorite(item.id) }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("Sinopse", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.85f).background(Color(0x33000000), RoundedCornerShape(10.dp)).padding(14.dp)) {
                        Text(
                            when {
                                overview != null -> overview
                                loading -> "Carregando…"
                                else -> "Sinopse não disponível." + if (!Tmdb.enabled) " Coloque a chave do TMDB em Configurações pra ver sinopses e capas originais." else ""
                            },
                            color = TextMain, fontSize = 15.sp, lineHeight = 22.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Column(Modifier.padding(horizontal = 48.dp, vertical = 8.dp)) {
            if (watch != null && watch.durationMs > 0) {
                Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(12.dp)).padding(16.dp)) {
                    Row {
                        Text("Continuar assistindo", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("${(watch.fraction * 100).toInt()}% assistido", color = TextDim, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Surface3)) {
                        Box(Modifier.fillMaxWidth(watch.fraction).fillMaxHeight().background(Accent))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard(Icons.Filled.PlayCircle, "Assistido", "${watch.count} ${if (watch.count == 1) "vez" else "vezes"}")
                    StatCard(Icons.Filled.Schedule, "Última vez", relativeDay(watch.lastWatched))
                }
                Spacer(Modifier.height(18.dp))
            }
            Text("Detalhes", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface1)) {
                DetailRow("Título", item.name)
                DetailRow("Categoria", item.groupTitle)
                genres?.let { DetailRow("Gênero", it) }
                runtime?.let { DetailRow("Duração", it) }
                release?.let { DetailRow("Lançamento", it) }
                director?.let { DetailRow("Direção", it) }
                tmdb?.imdbId?.let { DetailRow("IMDb", it) }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

private fun relativeDay(ts: Long): String {
    val days = ((System.currentTimeMillis() - ts) / 86_400_000L).toInt()
    return when (days) {
        0 -> "Hoje"
        1 -> "Ontem"
        in 2..6 -> "Há $days dias"
        else -> SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(ts))
    }
}

@Composable
private fun StatCard(icon: ImageVector, label: String, value: String) {
    Row(Modifier.width(230.dp).background(Surface1, RoundedCornerShape(12.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = AccentLight, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, color = TextDim, fontSize = 12.sp)
            Text(value, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
        Text(label, color = TextDim, fontSize = 14.sp, modifier = Modifier.width(140.dp))
        Text(value, color = TextMain, fontSize = 14.sp)
    }
    HorizontalDivider(color = Hairline)
}

// ============================================================================
// Página da série: banner + temporadas + cartões de episódio
// ============================================================================

private val epPrefixRegex = Regex("(?i)^(E\\d{1,3}\\s*-\\s*)")
private val seRegex = Regex("(?i)\\bS(\\d{1,2})\\s*[\\. ]?E(\\d{1,3})\\b")

@Composable
private fun SeriesPage(app: AppState, series: Channel, onBack: () -> Unit) {
    val art = rememberArt(series)
    var tmdb by remember(series.id) { mutableStateOf<TmdbDetails?>(null) }
    var panel by remember(series.id) { mutableStateOf<MediaDetails?>(null) }
    var episodes by remember(series.id) { mutableStateOf(series.embeddedEpisodes) }
    LaunchedEffect(art) { if (art != null) tmdb = Tmdb.details(art) }
    LaunchedEffect(series.id) {
        app.loadSeriesEpisodes(series) { episodes = it }
        app.loadDetails(series) { panel = it }
    }

    val eps = episodes.orEmpty()
    fun seasonOf(ep: Channel): Int = ep.season ?: seRegex.find(ep.name)?.groupValues?.get(1)?.toIntOrNull() ?: 1
    fun episodeOf(ep: Channel, fallback: Int): Int = ep.episode ?: seRegex.find(ep.name)?.groupValues?.get(2)?.toIntOrNull() ?: fallback
    val bySeason = remember(eps) { eps.groupBy { seasonOf(it) }.toSortedMap() }
    val seasons = bySeason.keys.toList()

    // Retomar: último episódio visto que não terminou; senão o seguinte ao último terminado; senão o primeiro.
    val resumeEp = remember(eps, app.watch) {
        val watched = eps.mapNotNull { e -> app.watch[e.id]?.let { e to it } }.sortedByDescending { it.second.lastWatched }
        val last = watched.firstOrNull()
        when {
            last == null -> null
            !last.second.finished -> last.first
            else -> eps.getOrNull(eps.indexOf(last.first) + 1) ?: last.first
        }
    }
    var season by rememberSaveable(series.id) { mutableStateOf<Int?>(null) }
    val currentSeason = season ?: resumeEp?.let { seasonOf(it) } ?: seasons.firstOrNull() ?: 1
    val seasonEps = bySeason[currentSeason].orEmpty()
    var tmdbEps by remember(series.id, currentSeason) { mutableStateOf<Map<Int, TmdbEpisode>>(emptyMap()) }
    LaunchedEffect(art, currentSeason) {
        if (art != null && art.isTv) tmdbEps = Tmdb.season(art.tmdbId, currentSeason).associateBy { it.episode }
    }

    val (title, year) = remember(series.name) { Tmdb.cleanTitle(series.name) }
    val backdrop = Tmdb.backdropUrl(art?.backdrop) ?: panel?.backdrop ?: Tmdb.posterUrl(art?.poster, "w780") ?: series.logoUrl
    val overview = tmdb?.overview ?: panel?.plot
    val vote = tmdb?.vote ?: art?.vote
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(series.id, episodes != null) { delay(150); runCatching { playFocus.requestFocus() } }

    fun label(ep: Channel, idx: Int): String {
        val s = seasonOf(ep); val e = episodeOf(ep, idx + 1)
        return "S%02dE%02d".format(s, e)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.bleed(48.dp).height(390.dp)) {
                AsyncImage(backdrop, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(BgNavy, BgNavy.copy(alpha = 0.7f), Color.Transparent))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, BgNavy))))
                Box(Modifier.padding(24.dp)) { BackChip(onBack) }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 24.dp).fillMaxWidth(0.62f)) {
                    Text(title, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 42.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        vote?.let { RatingBadge(it); Spacer(Modifier.width(10.dp)) }
                        val meta = listOfNotNull(
                            (tmdb?.seasons ?: seasons.size.takeIf { it > 0 })?.let { "$it ${if (it == 1) "Temporada" else "Temporadas"}" },
                            series.groupTitle,
                            tmdb?.genres?.take(2)?.joinToString(", ")?.ifBlank { null },
                            tmdb?.releaseDate ?: year?.toString(),
                        ).joinToString("  •  ")
                        Text(meta, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    tmdb?.cast?.takeIf { it.isNotEmpty() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.People, null, tint = TextDim, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(it.take(5).joinToString(", "), color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val target = resumeEp ?: eps.firstOrNull()
                        val targetLabel = target?.let { label(it, eps.indexOf(it)) }
                        PrimaryButton(
                            when {
                                episodes == null -> "Carregando…"
                                target == null -> "Sem episódios"
                                resumeEp != null -> "Continuar $targetLabel"
                                else -> "Assistir $targetLabel"
                            },
                            Icons.Filled.PlayArrow,
                            Modifier.focusRequester(playFocus),
                        ) {
                            if (target != null) app.play(target, series, bySeason[seasonOf(target)].orEmpty())
                        }
                        Spacer(Modifier.width(12.dp))
                        val fav = series.id in app.favorites
                        RoundIconButton(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) { app.toggleFavorite(series.id) }
                    }
                    overview?.let {
                        Spacer(Modifier.height(14.dp))
                        Text(it, color = TextMain, fontSize = 15.sp, lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Episódios", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("${seasonEps.size} episódios nesta temporada", color = TextDim, fontSize = 13.sp)
                }
                if (seasons.size > 1) {
                    Text("Temporada:", color = TextDim, fontSize = 14.sp)
                    Spacer(Modifier.width(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 640.dp)) {
                        items(seasons) { s ->
                            val sel = s == currentSeason
                            Box(
                                Modifier.tvClick(RoundedCornerShape(8.dp)) { season = s }
                                    .background(if (sel) Accent else Surface2, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) { Text("Temporada $s", color = Color.White, fontSize = 14.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal) }
                        }
                    }
                }
            }
        }
        if (episodes == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            }
        } else if (eps.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Nenhum episódio encontrado.", color = TextDim, modifier = Modifier.padding(vertical = 40.dp))
            }
        }
        itemsIndexedGrid(seasonEps) { idx, ep ->
            val num = episodeOf(ep, idx + 1)
            val te = tmdbEps[num]
            val w = app.watch[ep.id]
            val epTitle = te?.name ?: ep.name
                .replace(seRegex, "").replace(epPrefixRegex, "")
                .replace(series.name, "", ignoreCase = true)
                .trim(' ', '-', '–', ':').ifBlank { "Episódio $num" }
            Box {
                EpisodeCard(
                    number = num,
                    title = "${label(ep, idx)} - $epTitle",
                    overview = te?.overview ?: ep.plot,
                    image = Tmdb.backdropUrl(te?.still, "w500") ?: ep.logoUrl ?: backdrop,
                    progress = w?.fraction,
                    finished = w?.finished == true,
                ) { app.play(ep, series, seasonEps) }
            }
        }
    }
}

/** Faz o item ocupar também a margem lateral da grade (banner de ponta a ponta). */
private fun Modifier.bleed(margin: Dp): Modifier = this.layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val w = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** itemsIndexed pra grade (o da lista não serve aqui). */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.itemsIndexedGrid(
    list: List<Channel>,
    content: @Composable (Int, Channel) -> Unit,
) {
    items(list.size, key = { list[it].id }) { i -> content(i, list[i]) }
}

@Composable
private fun EpisodeCard(number: Int, title: String, overview: String?, image: String?, progress: Float?, finished: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .tvClick(RoundedCornerShape(12.dp), scale = 1.04f, onFocus = { focused = it }, onClick = onClick)
            .background(if (focused) Surface3 else Surface1, RoundedCornerShape(12.dp))
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Surface2), contentAlignment = Alignment.Center) {
            if (image != null) AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).background(Accent, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text("Ep $number", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (finished) {
                Icon(Icons.Filled.CheckCircle, "Assistido", tint = Color(0xFF3FB950), modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
            }
            if (focused) {
                Box(Modifier.size(50.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
            if (progress != null && progress > 0f && !finished) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0x66000000))) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
                }
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(overview ?: " ", color = TextDim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ============================================================================
// Configurações: lista, chave do TMDB, ajuda, versão
// ============================================================================

@Composable
private fun SettingsPage(app: AppState, onBack: () -> Unit, onOpenContact: () -> Unit) {
    var typing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var ip by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(app.keyServer) {
        if (app.keyServer != null) ip = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Net.localIpAddress() }
    }
    DisposableEffect(Unit) { onDispose { app.stopKeyServer() } }
    var runTest by remember { mutableStateOf(0) }
    LaunchedEffect(runTest) {
        if (runTest > 0) {
            testing = true
            testResult = if (Tmdb.testKey(app.tmdbKey)) "✅ Chave funcionando" else "❌ A chave não funcionou — confira se copiou inteira"
            testing = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 48.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackChip(onBack)
            Spacer(Modifier.width(16.dp))
            Text("Configurações", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(26.dp))

        SettingsCard("Capas, sinopses e notas (TMDB)", Icons.Filled.Image) {
            Text(
                if (app.tmdbKey.isNotBlank()) "Chave configurada ✔ — capas originais ativadas." else
                    "Sem chave: o app usa as capas do seu painel. Pra capas originais do TMDB, crie uma conta grátis em themoviedb.org → Configurações → API e copie a \"Chave da API\".",
                color = TextMain, fontSize = 15.sp, lineHeight = 22.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Enviar chave pelo celular", Icons.Filled.QrCode) { app.startKeyServer() }
                SecondaryButton("Digitar aqui", Icons.Filled.Keyboard) { typing = true }
                if (app.tmdbKey.isNotBlank()) {
                    SecondaryButton(if (testing) "Testando…" else "Testar chave", Icons.Filled.CheckCircle) { runTest++ }
                    SecondaryButton("Recarregar capas", Icons.Filled.Refresh) { Tmdb.clearCache(); app.updateTmdbKey(app.tmdbKey) }
                }
            }
            testResult?.let { Spacer(Modifier.height(10.dp)); Text(it, color = TextMain, fontSize = 14.sp) }
            if (app.keyServer != null) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val url = ip?.let { "http://$it:8081" }
                    if (url != null) {
                        val bmp = remember(url) { QrCode.generate(url, 360).asImageBitmap() }
                        Image(bmp, "QR", modifier = Modifier.size(170.dp).clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(18.dp))
                    }
                    Column {
                        Text("Aponte a câmera do celular pro QR code", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(url ?: "Descobrindo o endereço da TV…", color = AccentLight, fontSize = 15.sp)
                        Text("(celular e TV precisam estar no mesmo Wi-Fi)", color = TextDim, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard("Lista", Icons.Filled.PlaylistPlay) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("Trocar de lista (parear de novo)", Icons.Filled.SwapHoriz) { app.forgetPlaylist() }
                SecondaryButton("Precisa de ajuda?", Icons.Filled.Help, onClick = onOpenContact)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Versão ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = TextDim, fontSize = 13.sp)
    }

    if (typing) {
        var text by remember { mutableStateOf(app.tmdbKey) }
        AlertDialog(
            onDismissRequest = { typing = false },
            containerColor = Surface1,
            title = { Text("Chave da API do TMDB", color = TextMain) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = Accent),
                )
            },
            confirmButton = { TextButton(onClick = { app.updateTmdbKey(text); typing = false; runTest++ }) { Text("Salvar", color = AccentLight) } },
            dismissButton = { TextButton(onClick = { typing = false }) { Text("Cancelar", color = TextDim) } },
        )
    }
}

@Composable
private fun SettingsCard(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(16.dp)).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = AccentLight, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

// Pontos de entrada usados só pra gerar imagens das telas (testes).
@Composable internal fun PreviewTab(app: AppState, tab: Int) = HomeScreen(app, initialTab = tab) {}
@Composable internal fun PreviewPage(app: AppState, page: String) = HomeScreen(app, initialPage = page) {}
