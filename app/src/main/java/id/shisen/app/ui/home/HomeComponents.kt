package id.shisen.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import id.shisen.app.R
import id.shisen.app.data.model.Anime
import id.shisen.app.ui.theme.AnidesuUiArchetype
import id.shisen.app.ui.theme.LocalShisenColors
import java.util.Locale

data class TabNavItem(
    val tab: HomeTab,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

fun homeTabItems(): List<TabNavItem> = listOf(
    TabNavItem(HomeTab.BERANDA, "Beranda", Icons.Rounded.Home, "nav_tab_beranda"),
    TabNavItem(HomeTab.TAYANG, "Tayang", Icons.Rounded.Tv, "nav_tab_tayang"),
    TabNavItem(HomeTab.JADWAL, "Jadwal", Icons.Rounded.CalendarMonth, "nav_tab_jadwal"),
    TabNavItem(HomeTab.KATALOG, "Katalog", Icons.Rounded.Explore, "nav_tab_katalog"),
    TabNavItem(HomeTab.GENRE, "Genre", Icons.Rounded.Category, "nav_tab_genre"),
    TabNavItem(HomeTab.FAVORIT, "Favorit", Icons.Rounded.Favorite, "nav_tab_favorit")
)

@Composable
fun ShisenHeaderBar(
    searchQuery: String,
    activeDownloadCount: Int,
    themeId: String,
    onSearchChanged: (String) -> Unit,
    onOpenSurprise: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val ext = LocalShisenColors.current
    val corner = ext.cornerRadiusDp.dp
    var showSearchField by remember { mutableStateOf(searchQuery.isNotEmpty()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground_img),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(corner))
                        .border(ext.borderWidthDp.dp, ext.cardBorder, RoundedCornerShape(corner))
                )
                Column {
                    val heading = when (ext.archetype) {
                        AnidesuUiArchetype.STUDIO_BRUTALISM -> "ANIDESU"
                        AnidesuUiArchetype.EDITORIAL_PAPER -> "Anidesu"
                        AnidesuUiArchetype.CASSETTE_CRT -> "[CH:01] ANIDESU"
                        AnidesuUiArchetype.UKIYOE_NOCTURNE -> "Anidesu"
                    }
                    val sub = when (ext.archetype) {
                        AnidesuUiArchetype.STUDIO_BRUTALISM -> "00 // STUDIO STREAM"
                        AnidesuUiArchetype.EDITORIAL_PAPER -> "Editorial · アニです"
                        AnidesuUiArchetype.CASSETTE_CRT -> "● REC · 24FPS DIRECT"
                        AnidesuUiArchetype.UKIYOE_NOCTURNE -> "アニです · Nocturne"
                    }
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ext.archetype == AnidesuUiArchetype.CASSETTE_CRT) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HeaderActionIcon(
                    icon = if (showSearchField) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.menu_search),
                    onClick = { showSearchField = !showSearchField },
                    testTag = "header_search_button"
                )
                HeaderActionIcon(
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = stringResource(R.string.surprise_card_title),
                    tint = ext.accentGold,
                    onClick = onOpenSurprise,
                    testTag = "header_surprise_button"
                )
                IconButton(
                    onClick = onOpenDownloads,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(corner))
                        .testTag("header_downloads_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (activeDownloadCount > 0) Badge { Text(activeDownloadCount.toString()) }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.downloads_manager_title),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                HeaderActionIcon(
                    icon = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.menu_settings),
                    onClick = onOpenSettings,
                    testTag = "header_settings_button"
                )
            }
        }

        if (ext.archetype == AnidesuUiArchetype.EDITORIAL_PAPER || ext.archetype == AnidesuUiArchetype.STUDIO_BRUTALISM) {
            HorizontalDivider(thickness = 1.dp, color = ext.cardBorder)
        }

        AnimatedVisibility(visible = showSearchField || searchQuery.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChanged,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChanged("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dialog_close))
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(corner),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("header_search_input")
            )
        }
    }
}

@Composable
private fun HeaderActionIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    val ext = LocalShisenColors.current
    val framed = ext.archetype == AnidesuUiArchetype.STUDIO_BRUTALISM || ext.archetype == AnidesuUiArchetype.CASSETTE_CRT
    val shape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .padding(2.dp)
            .clip(shape)
            .then(
                if (framed) Modifier
                    .background(MaterialTheme.colorScheme.surface)
                    .border(ext.borderWidthDp.dp, ext.cardBorder, shape)
                else Modifier
            )
            .testTag(testTag)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint)
    }
}

@Composable
fun HeroSpotlightCarousel(
    items: List<Anime>,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val pagerItems = items.take(6)
    val pagerState = rememberPagerState(pageCount = { pagerItems.size })
    val ext = LocalShisenColors.current

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val anime = pagerItems[page]
            when (ext.archetype) {
                AnidesuUiArchetype.STUDIO_BRUTALISM -> HeroKuroganeCard(anime, page, onAnimeClick, onWatchNow)
                AnidesuUiArchetype.EDITORIAL_PAPER -> HeroWashiCard(anime, page, onAnimeClick, onWatchNow)
                AnidesuUiArchetype.CASSETTE_CRT -> HeroShibuyaCrtCard(anime, page, onAnimeClick, onWatchNow)
                AnidesuUiArchetype.UKIYOE_NOCTURNE -> HeroYozoraCard(anime, page, onAnimeClick, onWatchNow)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pagerItems.size) { index ->
                val selected = pagerState.currentPage == index
                val indicatorShape = RoundedCornerShape(if (ext.archetype == AnidesuUiArchetype.UKIYOE_NOCTURNE) 50 else 0)
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(4.dp)
                        .width(if (selected) 22.dp else 6.dp)
                        .clip(indicatorShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                        )
                )
            }
        }
    }
}

@Composable
private fun HeroKuroganeCard(
    anime: Anime,
    page: Int,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(4.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = anime.poster.ifBlank { anime.bannerImage },
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(142.dp)
                    .fillMaxHeight()
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d // TREND", page + 1),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (anime.score > 0.0) {
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", anime.score)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.accentGold
                            )
                        }
                    }
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            anime.format.takeIf { it.isNotBlank() },
                            anime.epsCounter.takeIf { it.isNotBlank() && it != "-" },
                            anime.genres.firstOrNull()
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onWatchNow(anime) },
                        shape = shape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("hero_play_button_$page")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PUTAR", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onAnimeClick(anime) },
                        shape = shape,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.height(48.dp).testTag("hero_info_button_$page")
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.hero_info_detail), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroWashiCard(
    anime: Anime,
    page: Int,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(8.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(4.dp))
            ) {
                AsyncImage(
                    model = anime.bestCoverOrBanner(),
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                ) {
                    Text(
                        text = "PILIHAN REDAKSI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${anime.genres.take(2).joinToString(" · ")}  ·  ★ ${String.format(Locale.US, "%.1f", anime.score)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                }
                Button(
                    onClick = { onWatchNow(anime) },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(48.dp).testTag("hero_play_button_$page")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tonton")
                }
            }
        }
    }
}

@Composable
private fun HeroShibuyaCrtCard(
    anime: Anime,
    page: Int,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(2.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp)
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = anime.bestCoverOrBanner(),
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // CRT monitor scanlines overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                var y = 0f
                while (y < size.height) {
                    drawLine(Color.Black.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
                    y += 4.dp.toPx()
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.90f))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(color = MaterialTheme.colorScheme.primary, shape = shape) {
                        Text(
                            text = "[ON AIR · CH.${page + 1}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (anime.score > 0.0) {
                        Surface(color = Color.Black.copy(alpha = 0.75f), border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary), shape = shape) {
                            Text(
                                text = "[★${String.format(Locale.US, "%.1f", anime.score)}]",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = anime.displayTitle().uppercase(Locale.US),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onWatchNow(anime) },
                        shape = shape,
                        modifier = Modifier.height(48.dp).testTag("hero_play_button_$page")
                    ) {
                        Text("▶ PLAY TAPE")
                    }
                    OutlinedButton(
                        onClick = { onAnimeClick(anime) },
                        shape = shape,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.height(48.dp).testTag("hero_info_button_$page")
                    ) {
                        Text("[INFO]", color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroYozoraCard(
    anime: Anime,
    page: Int,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(22.dp)
    Card(
        shape = shape,
        border = BorderStroke(0.75.dp, ext.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(236.dp)
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = anime.bestCoverOrBanner(),
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0A0F1A).copy(alpha = 0.14f),
                                Color(0xFF0A0F1A).copy(alpha = 0.62f),
                                Color(0xFF0A0F1A).copy(alpha = 0.94f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape) {
                        Text(
                            text = "☾ Sorotan Malam",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (anime.score > 0.0) {
                        Text(
                            text = "★ ${String.format(Locale.US, "%.1f", anime.score)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.accentGold
                        )
                    }
                }
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Button(
                        onClick = { onWatchNow(anime) },
                        shape = CircleShape,
                        modifier = Modifier.height(48.dp).testTag("hero_play_button_$page")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.hero_play_now))
                    }
                    OutlinedButton(
                        onClick = { onAnimeClick(anime) },
                        shape = CircleShape,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                        modifier = Modifier.height(48.dp).testTag("hero_info_button_$page")
                    ) {
                        Text(stringResource(R.string.hero_info_detail))
                    }
                }
            }
        }
    }
}

@Composable
fun AnimePosterCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLastPlayedBadge: Boolean = false
) {
    val ext = LocalShisenColors.current
    val corner = ext.cornerRadiusDp.dp
    val shape = RoundedCornerShape(corner)
    val bottomBadge = when {
        showLastPlayedBadge && anime.lastPlayedEp > 0 -> "Ep ${anime.lastPlayedEp}"
        anime.epsCounter.isNotBlank() && anime.epsCounter != "-" -> anime.epsCounter
        anime.totalEpisodes > 0 -> "${anime.totalEpisodes} Ep"
        else -> anime.format
    }

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (ext.archetype == AnidesuUiArchetype.UKIYOE_NOCTURNE) Color.Transparent
            else MaterialTheme.colorScheme.surface
        ),
        border = if (ext.archetype != AnidesuUiArchetype.UKIYOE_NOCTURNE) {
            BorderStroke(ext.borderWidthDp.dp, ext.cardBorder)
        } else null,
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("anime_card_${anime.slug}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (ext.archetype == AnidesuUiArchetype.EDITORIAL_PAPER) Modifier.padding(6.dp) else Modifier)
                    .aspectRatio(0.70f)
                    .clip(RoundedCornerShape(if (ext.archetype == AnidesuUiArchetype.EDITORIAL_PAPER) 4.dp else corner))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = anime.poster.ifBlank { anime.bannerImage },
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                if (ext.archetype == AnidesuUiArchetype.UKIYOE_NOCTURNE) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(0.75.dp, ext.cardBorder, RoundedCornerShape(corner))
                    )
                }

                if (anime.score > 0.0 && ext.archetype != AnidesuUiArchetype.STUDIO_BRUTALISM) {
                    Surface(
                        color = if (ext.archetype == AnidesuUiArchetype.EDITORIAL_PAPER) MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                        else Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(if (ext.archetype == AnidesuUiArchetype.CASSETTE_CRT) 2.dp else 8.dp),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.accentGold, modifier = Modifier.size(11.dp))
                            Text(
                                text = String.format(Locale.US, "%.1f", anime.score),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ext.archetype == AnidesuUiArchetype.EDITORIAL_PAPER) MaterialTheme.colorScheme.onSurface else Color.White
                            )
                        }
                    }
                }

                if (anime.status.equals("RELEASING", true)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(if (ext.archetype == AnidesuUiArchetype.CASSETTE_CRT) 2.dp else 6.dp),
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    ) {
                        Text(
                            text = if (ext.archetype == AnidesuUiArchetype.CASSETTE_CRT) "ON AIR" else "LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(
                    horizontal = if (ext.archetype == AnidesuUiArchetype.UKIYOE_NOCTURNE) 4.dp else 8.dp,
                    vertical = 7.dp
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val metaText = buildList {
                    if (ext.archetype == AnidesuUiArchetype.STUDIO_BRUTALISM && anime.score > 0.0) {
                        add("★${String.format(Locale.US, "%.1f", anime.score)}")
                    }
                    if (bottomBadge.isNotBlank()) add(bottomBadge)
                }.joinToString(" · ")
                if (metaText.isNotBlank()) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun AnimeEditorialWideCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(ext.borderWidthDp.dp, ext.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("editorial_card_${anime.slug}")
    ) {
        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(
                model = anime.poster.ifBlank { anime.bannerImage },
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(92.dp)
                    .height(132.dp)
                    .clip(shape)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (anime.score > 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.accentGold, modifier = Modifier.size(14.dp))
                            Text(String.format(Locale.US, "%.1f", anime.score), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        text = listOfNotNull(anime.format.takeIf { it.isNotBlank() }, anime.epsCounter.takeIf { it.isNotBlank() && it != "-" }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (anime.genres.isNotEmpty()) {
                    Text(
                        text = anime.genres.take(3).joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (anime.synopsis.isNotBlank()) {
                    Text(
                        text = anime.synopsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ScheduleRowCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalShisenColors.current
    val shape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(ext.borderWidthDp.dp, ext.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("schedule_card_${anime.slug}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = anime.poster,
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(64.dp)
                    .height(90.dp)
                    .clip(shape)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = anime.genres.take(3).joinToString(" · ").ifBlank { anime.format },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(if (ext.archetype == AnidesuUiArchetype.UKIYOE_NOCTURNE) 12.dp else 4.dp)
                    ) {
                        Text(
                            text = anime.airingScheduleTime.ifBlank { "WIB" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (anime.nextAiringEpisode > 0) {
                        Text(
                            text = "Ep ${anime.nextAiringEpisode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ShisenSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick, modifier = Modifier.height(48.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ShisenFloatingDock(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalShisenColors.current
    val items = remember { homeTabItems() }

    when (ext.archetype) {
        // Kurogane: Flush bottom architectural bar with top hairline & active top vermilion bar
        AnidesuUiArchetype.STUDIO_BRUTALISM -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 1.dp, color = ext.cardBorder)
                    Row(modifier = Modifier.fillMaxWidth().height(60.dp)) {
                        items.forEach { item ->
                            val active = item.tab == selectedTab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { onSelectTab(item.tab) }
                                    .testTag(item.testTag)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                                )
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = item.label.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Washi: Minimalist warm editorial paper bottom bar with crisp ink underline
        AnidesuUiArchetype.EDITORIAL_PAPER -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 1.dp, color = ext.cardBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        items.forEach { item ->
                            val active = item.tab == selectedTab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSelectTab(item.tab) }
                                    .testTag(item.testTag)
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(width = if (active) 16.dp else 0.dp, height = 2.dp)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Shibuya '99: Tactile CRT hardware deck keys with active amber phosphor block
        AnidesuUiArchetype.CASSETTE_CRT -> {
            Surface(
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.5.dp, ext.cardBorder),
                shape = RoundedCornerShape(2.dp),
                modifier = modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items.forEach { item ->
                        val active = item.tab == selectedTab
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                                .border(1.dp, if (active) MaterialTheme.colorScheme.primary else ext.cardBorder, RoundedCornerShape(2.dp))
                                .clickable { onSelectTab(item.tab) }
                                .testTag(item.testTag)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = item.label.take(6).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Yozora: Serene floating midnight-silk capsule with gold-leaf border
        AnidesuUiArchetype.UKIYOE_NOCTURNE -> {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = ext.dockSurface,
                border = BorderStroke(0.75.dp, ext.cardBorder),
                shadowElevation = 10.dp,
                modifier = modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEach { item ->
                        val active = item.tab == selectedTab
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                                    else Color.Transparent
                                )
                                .clickable { onSelectTab(item.tab) }
                                .testTag(item.testTag)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShisenNavigationRail(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = remember { homeTabItems() }
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        modifier = modifier
    ) {
        Spacer(Modifier.height(12.dp))
        items.forEach { item ->
            NavigationRailItem(
                selected = item.tab == selectedTab,
                onClick = { onSelectTab(item.tab) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1) },
                modifier = Modifier.testTag(item.testTag)
            )
        }
    }
}
