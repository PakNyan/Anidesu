package id.shisen.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.shisen.app.R
import id.shisen.app.data.model.Anime
import id.shisen.app.ui.theme.AnidesuUiArchetype
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenPerforatedHorizontalTear
import id.shisen.app.ui.theme.ShinkansenPerforatedVerticalTear
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import id.shisen.app.ui.theme.ShinkansenVerticalTrackDivider
import id.shisen.app.ui.theme.verticalSpineText
import java.util.Locale

data class TabNavItem(
    val tab: HomeTab,
    val label: String,
    val kanjiLabel: String,
    val icon: ImageVector,
    val testTag: String
)

fun homeTabItems(): List<TabNavItem> = listOf(
    TabNavItem(HomeTab.BERANDA, "Beranda", "ホーム", Icons.Rounded.Home, "nav_tab_beranda"),
    TabNavItem(HomeTab.TAYANG, "Tayang", "放送", Icons.Rounded.Tv, "nav_tab_tayang"),
    TabNavItem(HomeTab.JADWAL, "Jadwal", "予定", Icons.Rounded.CalendarMonth, "nav_tab_jadwal"),
    TabNavItem(HomeTab.KATALOG, "Katalog", "検索", Icons.Rounded.Explore, "nav_tab_katalog"),
    TabNavItem(HomeTab.GENRE, "Genre", "分類", Icons.Rounded.Category, "nav_tab_genre"),
    TabNavItem(HomeTab.FAVORIT, "Favorit", "保存", Icons.Rounded.Favorite, "nav_tab_favorit")
)

@Composable
fun AnidesuHeaderBar(
    searchQuery: String,
    activeDownloadCount: Int,
    themeId: String,
    ambientColor: Color? = null,
    overlayOnHero: Boolean = false,
    isScrolled: Boolean = false,
    applyLeftPadding: Boolean = true,
    onSearchChanged: (String) -> Unit,
    onToggleAppearance: () -> Unit = {},
    onOpenSurprise: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val ext = LocalAnidesuColors.current
    val corner = ext.cornerRadiusDp.dp
    var showSearchField by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    val searchOpen = showSearchField || searchQuery.isNotEmpty()

    val bgBrush = when {
        overlayOnHero && !isScrolled && !searchOpen -> {
            val tint = ambientColor ?: Color.Black
            Brush.verticalGradient(
                0.0f to tint.copy(alpha = 0.65f),
                0.70f to tint.copy(alpha = 0.22f),
                1.0f to Color.Transparent
            )
        }
        overlayOnHero -> {
            val solid = ambientColor ?: MaterialTheme.colorScheme.background
            Brush.verticalGradient(
                0.0f to solid.copy(alpha = 0.96f),
                0.85f to solid.copy(alpha = 0.90f),
                1.0f to solid.copy(alpha = 0.0f)
            )
        }
        else -> {
            Brush.verticalGradient(
                listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
            )
        }
    }

    val iconTint = if (overlayOnHero && !isScrolled) Color.White.copy(alpha = 0.92f)
        else MaterialTheme.colorScheme.onSurfaceVariant
    val titleTint = if (overlayOnHero && !isScrolled) Color.White
        else MaterialTheme.colorScheme.onBackground
    val subtitleTint = if (overlayOnHero && !isScrolled) Color.White.copy(alpha = 0.78f)
        else MaterialTheme.colorScheme.onSurfaceVariant

    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(
                start = if (isShinkansen) 12.dp else 14.dp,
                end = 6.dp,
                top = 8.dp,
                bottom = if (overlayOnHero && !searchOpen) 10.dp else 8.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground_img),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(if (isShinkansen) 28.dp else 32.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(Color.White)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = if (isShinkansen) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = titleTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isShinkansen) {
                        ShinkansenTicketBadge(
                            text = "新幹線 RAIL",
                            filled = false,
                            borderColor = ext.cardBorder
                        )
                    } else {
                        Text(
                            text = "アニです",
                            style = MaterialTheme.typography.labelSmall,
                            color = subtitleTint,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isShinkansen) {
                    HeaderActionIcon(
                        icon = if (ext.isLight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                        contentDescription = if (ext.isLight) "Mode Gelap" else "Mode Terang",
                        onClick = onToggleAppearance,
                        testTag = "header_theme_toggle",
                        tint = iconTint
                    )
                }
                HeaderActionIcon(
                    icon = if (showSearchField) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.menu_search),
                    onClick = { showSearchField = !showSearchField },
                    testTag = "header_search_button",
                    tint = iconTint
                )

                if (!isShinkansen) {
                    IconButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier
                            .size(48.dp)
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
                                tint = iconTint
                            )
                        }
                    }
                }
                HeaderActionIcon(
                    icon = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.menu_settings),
                    onClick = onOpenSettings,
                    testTag = "header_settings_button",
                    tint = iconTint
                )
            }
        }

        if (!overlayOnHero &&
            (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL ||
                ext.archetype == AnidesuUiArchetype.EDITORIAL_INK ||
                ext.archetype == AnidesuUiArchetype.MATTE_MINIMAL)
        ) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) 1.dp else 0.5.dp, color = ext.cardBorder)
        }

        AnimatedVisibility(visible = searchOpen) {
            Column {
                Spacer(Modifier.height(8.dp))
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
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = ext.cardBorder,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("header_search_input")
                )
            }
        }
    }
}

@Composable
private fun HeaderActionIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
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
    modifier: Modifier = Modifier,
    isPersonalized: Boolean = false,
    ambientColor: Color? = null,
    onActiveAnimeChanged: ((Anime) -> Unit)? = null
) {
    if (items.isEmpty()) return
    val pagerItems = items.take(8)
    val pagerState = rememberPagerState(pageCount = { pagerItems.size })

    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage, pagerItems.firstOrNull()?.slug) {
        val cur = pagerItems.getOrNull(pagerState.currentPage)
        if (cur != null) onActiveAnimeChanged?.invoke(cur)
    }

    val isShinkansen = LocalAnidesuColors.current.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_recommendation_carousel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = if (isShinkansen) PaddingValues(horizontal = 16.dp) else PaddingValues(0.dp),
            pageSpacing = if (isShinkansen) 12.dp else 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isShinkansen) 308.dp else 372.dp)
        ) { page ->
            if (isShinkansen) {
                ShinkansenHeroSlide(
                    anime = pagerItems[page],
                    page = page,
                    isPersonalized = isPersonalized,
                    onAnimeClick = onAnimeClick,
                    onWatchNow = onWatchNow
                )
            } else {
                FramelessHeroSlide(
                    anime = pagerItems[page],
                    page = page,
                    isPersonalized = isPersonalized,
                    onAnimeClick = onAnimeClick,
                    onWatchNow = onWatchNow
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pagerItems.size) { index ->
                val selected = pagerState.currentPage == index
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(4.dp)
                        .width(if (selected) 20.dp else 5.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        )
                )
            }
        }
    }
}

@Composable
private fun ShinkansenHeroSlide(
    anime: Anime,
    page: Int,
    isPersonalized: Boolean,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(8.dp)
    val yearPart = if (anime.seasonYear > 0) "${anime.seasonYear}年" else null
    val epPart = when {
        anime.format.equals("MOVIE", true) -> "1 EP"
        anime.totalEpisodes > 0 -> "${anime.totalEpisodes} EP"
        anime.epsCounter.isNotBlank() && anime.epsCounter != "-" -> anime.epsCounter.uppercase(Locale.US)
        else -> null
    }
    val metaLine = listOfNotNull(
        yearPart,
        epPart,
        anime.studio.takeIf { it.isNotBlank() }?.uppercase(Locale.US),
        anime.score.takeIf { it > 0.0 }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" }
    ).joinToString(" • ")

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(308.dp)
            .clip(shape)
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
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
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isPersonalized) R.string.hero_recommended_for_you else R.string.hero_trending_today
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("hero_recommendation_label")
                    )
                }
                ShinkansenTicketBadge(
                    text = "SUB ID",
                    filled = false,
                    borderColor = ext.cardBorder,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                )
            }

            ShinkansenDashedHorizontalLine(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onWatchNow(anime) },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("hero_play_button_$page")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.hero_play_now), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onAnimeClick(anime) },
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.height(48.dp).testTag("hero_info_button_$page")
                    ) {
                        Text(stringResource(R.string.hero_info_detail), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun FramelessHeroSlide(
    anime: Anime,
    page: Int,
    isPersonalized: Boolean,
    onAnimeClick: (Anime) -> Unit,
    onWatchNow: (Anime) -> Unit
) {
    val ext = LocalAnidesuColors.current
    val pillShape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    val metaLine = buildList {
        if (anime.score > 0.0) add("★ ${String.format(Locale.US, "%.1f", anime.score)}")
        if (anime.studio.isNotBlank()) add(anime.studio)
        if (anime.seasonYear > 0) add(anime.seasonYear.toString())
        anime.genres.take(2).forEach { add(it) }
    }.joinToString(" · ")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(372.dp)
            .clickable { onAnimeClick(anime) }
            .testTag("hero_card_$page")
    ) {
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
                        0.0f to Color.Black.copy(alpha = 0.35f),
                        0.32f to Color.Transparent,
                        0.66f to MaterialTheme.colorScheme.background.copy(alpha = 0.68f),
                        1.0f to MaterialTheme.colorScheme.background
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(
                    if (isPersonalized) R.string.hero_recommended_for_you else R.string.hero_trending_today
                ),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("hero_recommendation_label")
            )
            Text(
                text = anime.displayTitle(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Button(
                    onClick = { onWatchNow(anime) },
                    shape = pillShape,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.height(48.dp).testTag("hero_play_button_$page")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.hero_play_now))
                }
                FilledTonalButton(
                    onClick = { onAnimeClick(anime) },
                    shape = pillShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.height(48.dp).testTag("hero_info_button_$page")
                ) {
                    Text(stringResource(R.string.hero_info_detail))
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
    showLastPlayedBadge: Boolean = false,
    showReleaseYear: Boolean = false
) {
    val ext = LocalAnidesuColors.current
    val corner = ext.cornerRadiusDp.dp
    val shape = RoundedCornerShape(corner)
    val epOrFormat = when {
        anime.format.equals("MOVIE", ignoreCase = true) -> "1 Ep"
        showLastPlayedBadge && anime.lastPlayedEp > 0 -> "Ep ${anime.lastPlayedEp}"
        anime.epsCounter.isNotBlank() && anime.epsCounter != "-" -> anime.epsCounter
        anime.totalEpisodes > 0 -> "${anime.totalEpisodes} Ep"
        else -> anime.format
    }
    val metaText = buildList {
        if (anime.score > 0.0) add("★ ${String.format(Locale.US, "%.1f", anime.score)}")
        if (epOrFormat.isNotBlank()) add(epOrFormat)
    }.joinToString(" · ")

    val isFramedSurface = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL ||
        ext.archetype == AnidesuUiArchetype.MIDNIGHT_VELVET ||
        ext.archetype == AnidesuUiArchetype.EDITORIAL_INK

    Surface(
        shape = shape,
        color = if (isFramedSurface) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL || ext.isLight) BorderStroke(1.dp, ext.cardBorder) else null,
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("anime_card_${anime.slug}")
    ) {
        Column(
            modifier = if (isFramedSurface) Modifier.padding(bottom = 8.dp) else Modifier,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.70f)
                    .clip(if (isFramedSurface) RoundedCornerShape(topStart = corner, topEnd = corner) else shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = anime.poster.ifBlank { anime.bannerImage },
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if ((ext.archetype == AnidesuUiArchetype.SAGE_CALM || ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) && epOrFormat.isNotBlank()) {
                    Surface(
                        color = if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) Alignment.TopEnd else Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = epOrFormat,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

        Column(
            modifier = Modifier.padding(horizontal = if (isFramedSurface) 8.dp else 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = anime.displayTitle(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showReleaseYear && anime.seasonYear > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = anime.seasonYear.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.testTag("anime_year_${anime.slug}")
                    )
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ext.archetype == AnidesuUiArchetype.MIDNIGHT_VELVET) ext.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            } else if (metaText.isNotBlank()) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ext.archetype == AnidesuUiArchetype.MIDNIGHT_VELVET) ext.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (anime.studio.isNotBlank()) {
                Text(
                    text = anime.studio,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("anime_studio_${anime.slug}")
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
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (ext.isLight) BorderStroke(0.5.dp, ext.cardBorder) else null,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("editorial_card_${anime.slug}")
    ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(
                model = anime.poster.ifBlank { anime.bannerImage },
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(88.dp)
                    .height(126.dp)
                    .clip(RoundedCornerShape((ext.cornerRadiusDp - 2).coerceAtLeast(4).dp))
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.accentGold, modifier = Modifier.size(14.dp))
                            Text(String.format(Locale.US, "%.1f", anime.score), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        text = listOfNotNull(
                            anime.format.takeIf { it.isNotBlank() },
                            anime.epsCounter.takeIf { it.isNotBlank() && it != "-" }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (anime.studio.isNotBlank()) {
                    Text(
                        text = anime.studio,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("editorial_studio_${anime.slug}")
                    )
                }
                if (anime.genres.isNotEmpty()) {
                    Text(
                        text = anime.genres.take(3).joinToString(" · "),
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
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ShinkansenRouteChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
        ),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(12.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.primary
                    )
            )
            Text(
                text = label.uppercase(Locale.US),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Kartu Katalog Editorial Shinkansen: kartu horizontal lebar dengan sobekan perforasi, badge episode, status SUB ID/DUB ID, tahun & studio.
 */
@Composable
fun ShinkansenEditorialCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showReleaseYear: Boolean = true
) {
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(8.dp)
    val epBadge = when {
        anime.format.equals("MOVIE", true) -> "MOVIE"
        anime.epsCounter.isNotBlank() && anime.epsCounter != "-" -> anime.epsCounter.uppercase(Locale.US)
        anime.totalEpisodes > 0 -> "${anime.totalEpisodes} EP"
        else -> anime.format.ifBlank { "TV" }
    }
    val subStatus = if (anime.title.contains("dub", ignoreCase = true)) "DUB ID" else "SUB ID"

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("anime_card_${anime.slug}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = anime.poster.ifBlank { anime.bannerImage },
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
                        .width(74.dp)
                        .height(106.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                ShinkansenPerforatedVerticalTear(
                    lineColor = ext.cardBorder,
                    cutoutBackground = MaterialTheme.colorScheme.background,
                    notchRadius = 4.dp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp, bottom = 10.dp, end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShinkansenTicketBadge(text = epBadge, filled = true)
                        ShinkansenTicketBadge(text = subStatus, filled = false)
                        if (anime.score > 0.0) {
                            Spacer(Modifier.weight(1f))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = ext.accentGold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", anime.score),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showReleaseYear && anime.seasonYear > 0) {
                            Text(
                                text = "${anime.seasonYear}年",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("anime_year_${anime.slug}")
                            )
                        }
                        if (anime.studio.isNotBlank()) {
                            Text(
                                text = anime.studio.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).testTag("anime_studio_${anime.slug}")
                            )
                        }
                    }
                    if (anime.synopsis.isNotBlank()) {
                        Text(
                            text = anime.synopsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (anime.genres.isNotEmpty()) {
                        Text(
                            text = anime.genres.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Kartu Katalog Grid bergaya karcis Shinkansen: strip livery atas, stempel nomor urut & episode,
 * perforasi horizontal bertakik, serta stub metadata monospace (judul, tahun, format, studio).
 */
@Composable
fun ShinkansenCatalogPosterCard(
    anime: Anime,
    slotNumber: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showReleaseYear: Boolean = true,
    showLastPlayedBadge: Boolean = false,
    onRemoveClick: (() -> Unit)? = null,
    removeTestTag: String? = null,
    removeContentDescription: String = "Hapus riwayat"
) {
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(6.dp)
    val epBadge = when {
        showLastPlayedBadge && anime.lastPlayedEp > 0 -> "EP ${anime.lastPlayedEp}"
        anime.format.equals("MOVIE", ignoreCase = true) -> "MOVIE"
        anime.epsCounter.isNotBlank() && anime.epsCounter != "-" -> anime.epsCounter.uppercase(Locale.US)
        anime.totalEpisodes > 0 -> "${anime.totalEpisodes} EP"
        else -> anime.format.ifBlank { "TV" }.uppercase(Locale.US)
    }
    val formatTag = anime.format.ifBlank { "TV" }.uppercase(Locale.US)
    val slotText = String.format(Locale.US, "NO.%02d", slotNumber)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("anime_card_${anime.slug}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Strip livery atas khas Shinkansen
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            // Poster anime dengan stempel karcis & rating
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = anime.poster.ifBlank { anime.bannerImage },
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Gradasi lembut di tepi atas & bawah agar stempel karcis selalu kontras
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        border = BorderStroke(0.75.dp, ext.cardBorder)
                    ) {
                        Text(
                            text = slotText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            letterSpacing = 0.4.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = epBadge,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            letterSpacing = 0.3.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                if (anime.score > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                        border = BorderStroke(0.75.dp, ext.cardBorder),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = ext.accentGold,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", anime.score),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (onRemoveClick != null) {
                    IconButton(
                        onClick = onRemoveClick,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(48.dp)
                            .then(if (removeTestTag != null) Modifier.testTag(removeTestTag) else Modifier)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.72f))
                        ) {
                            Box(
                                modifier = Modifier.size(26.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = removeContentDescription,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
            // Garis sobekan perforasi horizontal antara poster dan stub metadata
            ShinkansenPerforatedHorizontalTear(
                lineColor = ext.cardBorder,
                cutoutBackground = MaterialTheme.colorScheme.background,
                notchRadius = 4.dp
            )
            // Stub metadata tiket bawah
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showReleaseYear && anime.seasonYear > 0) {
                        Text(
                            text = anime.seasonYear.toString(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.testTag("anime_year_${anime.slug}")
                        )
                        Text(
                            text = "·",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = formatTag,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 0.4.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(10.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (anime.studio.isNotBlank()) 0.85f else 0.35f))
                    )
                    Text(
                        text = if (anime.studio.isNotBlank()) anime.studio.uppercase(Locale.US) else "ARSIP STASIUN",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.3.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (anime.studio.isNotBlank()) Modifier.testTag("anime_studio_${anime.slug}") else Modifier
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
    val ext = LocalAnidesuColors.current
    val shape = RoundedCornerShape(ext.cornerRadiusDp.dp)
    if (ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL) {
        val rawTime = anime.airingScheduleTime.ifBlank { "00:00 WIB" }
        val timeMain = rawTime.substringBefore(" ").trim().ifBlank { "00:00" }
        Card(
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, ext.cardBorder),
            modifier = modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .testTag("schedule_card_${anime.slug}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(94.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.width(54.dp)
                ) {
                    Text(
                        text = timeMain,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Text(
                        text = "WIB",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ShinkansenPerforatedVerticalTear(
                    lineColor = ext.cardBorder,
                    cutoutBackground = MaterialTheme.colorScheme.background,
                    notchRadius = 5.dp,
                    modifier = Modifier.height(94.dp)
                )
                AsyncImage(
                    model = anime.poster,
                    contentDescription = anime.displayTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(52.dp)
                        .height(74.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = anime.displayTitle(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subLine = listOfNotNull(
                        anime.studio.takeIf { it.isNotBlank() },
                        anime.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
                    ).joinToString(" · ").ifBlank { anime.format }
                    Text(
                        text = subLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("schedule_studio_${anime.slug}")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShinkansenTicketBadge(text = "SUB ID", filled = true)
                        if (anime.nextAiringEpisode > 0) {
                            ShinkansenTicketBadge(
                                text = "EP ${anime.nextAiringEpisode}",
                                filled = false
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
        return
    }

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (ext.isLight) BorderStroke(0.5.dp, ext.cardBorder) else null,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("schedule_card_${anime.slug}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = anime.poster,
                contentDescription = anime.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(60.dp)
                    .height(84.dp)
                    .clip(RoundedCornerShape((ext.cornerRadiusDp - 2).coerceAtLeast(4).dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = anime.displayTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subLine = listOfNotNull(
                    anime.studio.takeIf { it.isNotBlank() },
                    anime.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { anime.format }
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("schedule_studio_${anime.slug}")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = anime.airingScheduleTime.ifBlank { "WIB" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (anime.nextAiringEpisode > 0) {
                        Text(
                            text = "· Ep ${anime.nextAiringEpisode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
fun AnidesuSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isShinkansen = ext.archetype == AnidesuUiArchetype.SHINKANSEN_RAIL

    if (isShinkansen) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = title.uppercase(Locale.US),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (actionLabel != null && onActionClick != null) {
                    TextButton(onClick = onActionClick, modifier = Modifier.height(48.dp)) {
                        Text(
                            text = actionLabel.uppercase(Locale.US),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ext.cardBorder.copy(alpha = 0.65f))
        }
    } else {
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
}

@Composable
fun AnidesuFloatingDock(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val items = remember { homeTabItems() }

    when (ext.archetype) {
        AnidesuUiArchetype.SHINKANSEN_RAIL -> Unit

        // Kurogane: Flush matte obsidian bar with sharp 2dp top indicator accent
        AnidesuUiArchetype.MATTE_MINIMAL -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        items.forEach { item ->
                            val active = item.tab == selectedTab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSelectTab(item.tab) }
                                    .testTag(item.testTag)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                                )
                                Spacer(Modifier.height(4.dp))
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sumi: Editorial ink dock with subtle bottom dot indicator
        AnidesuUiArchetype.EDITORIAL_INK -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 0.5.dp, color = ext.cardBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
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
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(3.5.dp)
                                        .clip(CircleShape)
                                        .background(if (active) MaterialTheme.colorScheme.secondary else Color.Transparent)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Matcha: Floating calm celadon dock with soft translucent active pill
        AnidesuUiArchetype.SAGE_CALM -> {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ext.dockSurface,
                border = BorderStroke(0.5.dp, ext.cardBorder),
                shadowElevation = 4.dp,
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
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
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

        // Yozora: Sleek full-capsule midnight dock with champagne gold accent
        AnidesuUiArchetype.MIDNIGHT_VELVET -> {
            Surface(
                shape = CircleShape,
                color = ext.dockSurface,
                border = BorderStroke(0.75.dp, ext.cardBorder),
                shadowElevation = 6.dp,
                modifier = modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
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
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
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
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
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
fun ShinkansenInlineSearchBar(
    visible: Boolean,
    searchQuery: String,
    onSearchChanged: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val ext = LocalAnidesuColors.current
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChanged,
                placeholder = {
                    Text(
                        text = "Cari judul anime...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    ShinkansenTicketBadge(
                        text = "検索",
                        filled = true,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                },
                trailingIcon = {
                    IconButton(onClick = {
                        if (searchQuery.isNotEmpty()) onSearchChanged("") else onCloseSearch()
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dialog_close))
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(6.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedBorderColor = ext.cardBorder,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("header_search_input")
            )
            HorizontalDivider(thickness = 1.dp, color = ext.cardBorder)
        }
    }
}

@Composable
fun ShinkansenRightSpineRail(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    searchOpen: Boolean = false,
    onToggleSearch: () -> Unit = {},
    activeDownloadCount: Int = 0,
    onToggleAppearance: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenAmvStudio: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val items = remember { homeTabItems() }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("shinkansen_right_spine_rail")
    ) {
        ShinkansenVerticalTrackDivider(
            railColor = MaterialTheme.colorScheme.primary,
            trackColor = ext.cardBorder
        )
        Column(
            modifier = Modifier
                .width(52.dp)
                .fillMaxHeight()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "新幹線",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEach { item ->
                    val active = item.tab == selectedTab
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else Color.Transparent
                            )
                            .clickable { onSelectTab(item.tab) }
                            .testTag(item.testTag),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.verticalSpineText()
                            ) {
                                Text(
                                    text = item.label.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 8.5.sp,
                                    letterSpacing = 0.6.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = item.kanjiLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 7.5.sp,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(if (active) 34.dp else 0.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp))
                                .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = ext.cardBorder,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
            HeaderActionIcon(
                icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                contentDescription = stringResource(R.string.menu_search),
                onClick = onToggleSearch,
                testTag = "header_search_button",
                tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = onToggleAppearance,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("header_theme_toggle")
            ) {
                Icon(
                    imageVector = if (ext.isLight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    contentDescription = if (ext.isLight) "Mode Gelap" else "Mode Terang",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onOpenDownloads,
                modifier = Modifier
                    .size(48.dp)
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HeaderActionIcon(
                icon = Icons.Rounded.MovieCreation,
                contentDescription = "AMV Studio",
                onClick = onOpenAmvStudio,
                testTag = "header_amv_studio_button",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HeaderActionIcon(
                icon = Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.menu_settings),
                onClick = onOpenSettings,
                testTag = "header_settings_button",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AnidesuNavigationRail(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = remember { homeTabItems() }
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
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
