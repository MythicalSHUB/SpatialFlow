@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.explore

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import com.codetrio.spatialflow.ui.theme.stableStatusBars
import com.codetrio.spatialflow.ui.theme.stableStatusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.SearchFilter
import com.codetrio.spatialflow.data.innertube.SearchItem
import com.codetrio.spatialflow.data.innertube.UserProfile
import com.codetrio.spatialflow.data.spotify.SpotifyPrefs
import com.codetrio.spatialflow.ui.components.ExploreGlassState
import com.codetrio.spatialflow.ui.components.LiquidGlassActionButton
import com.codetrio.spatialflow.ui.components.ProgressiveTopBlurSurface
import com.codetrio.spatialflow.ui.theme.LocalAppBackdrop
import com.codetrio.spatialflow.ui.theme.LocalAppHazeState
import com.shashwat.liquidass.Backdrop
import com.shashwat.liquidass.backdrops.LayerBackdrop
import dev.chrisbanes.haze.HazeState

private val SearchFilterChips = listOf(
    null to "All",
    SearchFilter.SONGS to "Songs",
    SearchFilter.VIDEOS to "Videos",
    SearchFilter.ALBUMS to "Albums",
    SearchFilter.ARTISTS to "Artists",
    SearchFilter.PLAYLISTS to "Playlists"
)

private val HomeTopFadeRun = 132.dp
private const val HomeTopFadePeak = 0.80f
private const val HomeTopScrimPeak = 0.45f
private const val HomeTopScrimStops = 16

private val HomeTopFadeMask = Brush.verticalGradient(
    colorStops = Array(16) { i ->
        val t = i / 15f
        val alpha = (1f - EaseOutCubic.transform(t)) * 0.80f
        t to Color.Black.copy(alpha = alpha)
    }
)

/**
 * Downscaled progressive top fade blur and scrim (single-pass AGSL on API 33+, downscaled RenderEffect on API 31-32).
 * Reads [intensityProvider] strictly inside `graphicsLayer` so the sticky header never recomposes during the fade.
 */
@Composable
fun HomeTopFadeBlur(
    glassState: ExploreGlassState? = null,
    pageColor: Color,
    barHeight: Dp,
    intensityProvider: () -> Float,
    modifier: Modifier = Modifier,
    layerBackdrop: LayerBackdrop? = null,
    isBlurActive: Boolean = true,
    scrollInvalidator: () -> Int = { 0 },
) {
    val height = barHeight + HomeTopFadeRun
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxBlurPx = remember(density) { with(density) { 24.dp.toPx() } }
    val scrim = remember(pageColor) {
        Brush.verticalGradient(
            colorStops = Array(HomeTopScrimStops) { i ->
                val t = i / (HomeTopScrimStops - 1f)
                t to pageColor.copy(alpha = HomeTopScrimPeak * (1f - EaseOutCubic.transform(t)))
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                alpha = intensityProvider().coerceIn(0f, 1f)
            }
    ) {
        if (glassState != null || layerBackdrop != null) {
            ProgressiveTopBlurSurface(
                glassState = glassState,
                maxBlurRadiusPx = maxBlurPx,
                pageColor = pageColor,
                mask = HomeTopFadeMask,
                layerBackdrop = layerBackdrop,
                isActive = isBlurActive,
                scrollInvalidator = scrollInvalidator,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrim)
        )
    }
}

/**
 * Sticky Top Header for Explore page:
 * - Top Left: App Logo + App Title ("SpatialFlow")
 * - Top Right: Account Profile Button with Liquid Glass optics
 * Stays pinned at the top with statusBarsPadding() while content scrolls underneath.
 */
@Composable
fun ExploreStickyHeader(
    userProfile: UserProfile?,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    hazeState: HazeState? = null,
    backdrop: Backdrop? = null,
    glassState: ExploreGlassState? = null,
    scrollInvalidator: () -> Int = { 0 }
) {
    val statusBarPadding = WindowInsets.stableStatusBars.asPaddingValues()
    val effectiveHazeState = hazeState ?: LocalAppHazeState.current
    val effectiveBackdrop = backdrop ?: LocalAppBackdrop.current
    val backgroundColor = MaterialTheme.colorScheme.background

    val topFadeIntensityState = animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "topFadeIntensity"
    )

    val barHeight = statusBarPadding.calculateTopPadding() + 56.dp

    Box(
        modifier = modifier.fillMaxWidth()
    ) {
        // 1. Downscaled Progressive Top Fade Blur & Scrim (alpha read in graphicsLayer)
        HomeTopFadeBlur(
            glassState = glassState,
            pageColor = backgroundColor,
            barHeight = barHeight,
            intensityProvider = { topFadeIntensityState.value },
            layerBackdrop = effectiveBackdrop as? LayerBackdrop,
            isBlurActive = isScrolled,
            scrollInvalidator = scrollInvalidator
        )

        // 2. Content Row: App Logo + Title on left, Account Button on right (NO background on logo/title row)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .stableStatusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: App Logo + App Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_applogo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "SpatialFlow",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Right: Account Button with Liquid Glass optics
            val context = LocalContext.current
            val activeAvatarUrl = if (!userProfile?.avatarUrl.isNullOrEmpty()) {
                userProfile.avatarUrl
            } else {
                SpotifyPrefs.getAccountAvatarUrl(context)
            }

            if (!activeAvatarUrl.isNullOrEmpty()) {
                SpatialImage(
                    model = activeAvatarUrl,
                    contentDescription = "Account",
                    size = ImageSemanticSize.AvatarSmall,
                    shape = CircleShape,
                    innerBorder = null,
                    showShimmer = false,
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClick = onAccountClick),
                    contentScale = ContentScale.Crop
                )
            } else {
                LiquidGlassActionButton(
                    onClick = onAccountClick,
                    contentDescription = "Account",
                    size = 42.dp,
                    hazeState = effectiveHazeState,
                    backdrop = effectiveBackdrop
                ) { _ ->
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Account",
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/**
 * Scrollable search bar row placed inside the Explore feed (below the sticky header).
 * Scrolls with the page content. Tapping triggers active search mode.
 */
@Composable
fun ExploreSearchBarRow(
    searchQuery: String,
    onSearchClick: () -> Unit,
    onVoiceSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    homeMoods: List<String> = emptyList(),
    currentMood: String? = null,
    onMoodClick: (String?) -> Unit = {},
    onClearSearch: () -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        // Search Bar Trigger Pill
        Surface(
            onClick = onSearchClick,
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isRefreshing) {
                        LoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (isRefreshing && searchQuery.isBlank()) "Refreshing..." else if (searchQuery.isNotBlank()) searchQuery else "Search songs, albums, artists...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (searchQuery.isNotBlank() || isRefreshing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchQuery.isNotBlank()) {
                        IconButton(
                            onClick = onClearSearch,
                            modifier = Modifier.size(48.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onVoiceSearchClick,
                        modifier = Modifier.size(48.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Optional Mood Filter Chips
        if (homeMoods.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = homeMoods,
                    key = { idx, label -> "mood_${idx}_$label" },
                    contentType = { _, _ -> "mood_chip" }
                ) { _, label ->
                    val selected = currentMood == label
                    FilterChip(
                        selected = selected,
                        onClick = { onMoodClick(if (selected) null else label) },
                        label = { Text(label, fontWeight = FontWeight.SemiBold) },
                        shape = RoundedCornerShape(8.dp),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }
    }
}

/**
 * Filter header for Search Results mode:
 * Displays the current search query with Back arrow + Clear button, and category filter chips.
 */
@Composable
fun SearchResultsFilterHeader(
    searchQuery: String,
    onClearSearch: () -> Unit,
    onSearchClick: () -> Unit,
    currentFilter: SearchFilter?,
    onFilterClick: (SearchFilter?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Surface(
            onClick = onSearchClick,
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onClearSearch, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = searchQuery,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onClearSearch, shapes = ExpressiveButtonTokens.iconShapes()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchFilterChips.forEach { (filter, label) ->
                val selected = currentFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterClick(filter) },
                    label = { Text(label, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(8.dp),
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchHeader(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    isSearchActive: Boolean,
    searchListState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    accountHistory: List<OnlineSong>,
    onAccountHistorySongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    searchResults: List<SearchItem>,
    searchHistory: List<String>,
    onClearSearchHistory: () -> Unit,
    onRemoveFromSearchHistory: (String) -> Unit,
    onHistoryItemClick: (String) -> Unit,
    suggestions: List<String>,
    isLoadingSuggestions: Boolean,
    onSuggestionClick: (String) -> Unit,
    onAccountVisibleChange: (Boolean) -> Unit,
    userProfile: UserProfile?,
    homeMoods: List<String>,
    currentMood: String?,
    onMoodClick: (String?) -> Unit,
    currentFilter: SearchFilter?,
    onFilterClick: (SearchFilter?) -> Unit,
    isLandscape: Boolean,
    onClearSearch: () -> Unit,
    onCategoryClick: (String, String, String?) -> Unit = { _, _, _ -> },
    onGenresClick: () -> Unit = {}
) {
    val textFieldState = rememberTextFieldState(initialText = searchQuery)
    val latestSearchQuery by rememberUpdatedState(searchQuery)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)

    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val data = result.data
            val results = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
            val spokenText = results?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                textFieldState.setTextAndPlaceCursorAtEnd(spokenText)
                onQueryChange(spokenText)
                onSearch(spokenText)
            }
        }
    }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Sync user edits outward without letting late ViewModel emissions overwrite newer typing
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collect { typed ->
                if (typed != latestSearchQuery) {
                    latestOnQueryChange(typed)
                }
            }
    }

    // Apply external query only on explicit open or when inactive so cursor sits at end and never jumps
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            textFieldState.setTextAndPlaceCursorAtEnd(latestSearchQuery)
            delay(100L)
            focusRequester.requestFocus()
            keyboardController?.show()
        } else if (textFieldState.text.toString() != latestSearchQuery) {
            textFieldState.setTextAndPlaceCursorAtEnd(latestSearchQuery)
        }
    }

    LaunchedEffect(searchQuery, isSearchActive) {
        if (!isSearchActive && textFieldState.text.toString() != searchQuery) {
            textFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
        }
    }

    BackHandler(enabled = isSearchActive) {
        onSearchActiveChange(false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .stableStatusBarsPadding()
            .imePadding()
    ) {
        // Search bar pill at the top
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onSearchActiveChange(false) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                BasicTextField(
                    state = textFieldState,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = KeyboardActionHandler {
                        val currentText = textFieldState.text.toString()
                        if (currentText.isNotBlank()) onSearch(currentText)
                    },
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorator = TextFieldDecorator { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (textFieldState.text.isEmpty()) {
                                Text(
                                    text = "Search songs, albums, artists...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                if (textFieldState.text.isNotBlank()) {
                    IconButton(onClick = {
                        textFieldState.setTextAndPlaceCursorAtEnd("")
                        onQueryChange("")
                    },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak to search...")
                            }
                            try {
                                voiceLauncher.launch(intent)
                            } catch (e: Exception) {
                                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Voice search is not supported on this device")
                            }
                        },
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = searchListState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
                    if (searchQuery.isBlank()) {
                        item(key = "search_categories_grid", contentType = "categories_grid") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Categories",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryCard(
                                        title = "New Releases",
                                        icon = Icons.Default.MusicNote,
                                        onClick = { onCategoryClick("New Releases", "FEmusic_new_releases_albums", null) },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CategoryCard(
                                        title = "Charts",
                                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                                        onClick = { onCategoryClick("Charts", "FEmusic_charts", "ggMGCgQIgAQ%3D") },
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryCard(
                                        title = "Moods & Genres",
                                        icon = Icons.Default.Favorite,
                                        onClick = onGenresClick,
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CategoryCard(
                                        title = "Podcasts",
                                        icon = Icons.Default.Mic,
                                        onClick = { onCategoryClick("Podcasts", "FEmusic_podcasts", null) },
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        iconContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }

                        if (searchHistory.isNotEmpty()) {
                            item(key = "recent_header", contentType = "section_header") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Recent Searches",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = onClearSearchHistory, shapes = ExpressiveButtonTokens.shapes()) { Text("Clear all") }
                                }
                            }
                            itemsIndexed(
                                items = searchHistory,
                                key = { idx, historyItem -> "hist_${idx}_${historyItem}" },
                                contentType = { _, _ -> "search_history_item" }
                            ) { _, historyItem ->
                                ListItem(
                                    headlineContent = { Text(historyItem) },
                                    leadingContent = { Icon(Icons.Default.History, null) },
                                    trailingContent = {
                                        IconButton(onClick = { onRemoveFromSearchHistory(historyItem) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                            Icon(Icons.Default.Close, "Remove", modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.clickable { onHistoryItemClick(historyItem) }
                                )
                            }
                        }

                        if (userProfile != null && accountHistory.isNotEmpty()) {
                            item(key = "yt_history_header", contentType = "section_header") {
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Recently Played (YouTube Music)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            itemsIndexed(
                                items = accountHistory,
                                key = { idx, song -> "yt_${idx}_${song.videoId}" },
                                contentType = { _, _ -> "yt_history_item" }
                            ) { idx, song ->
                                ListItem(
                                    headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingContent = {
                                        SpatialImage(
                                            model = song.thumbnailUrl,
                                            contentDescription = null,
                                            size = ImageSemanticSize.ThumbnailSmall,
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.size(40.dp),
                                            contentScale = ContentScale.Crop
                                        )
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.clickable {
                                        onSearchActiveChange(false)
                                        onAccountHistorySongClick(song, accountHistory, idx)
                                    }
                                )
                            }
                        }
                    } else {
                        item(key = "suggestions_animated_content", contentType = "suggestions") {
                            val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                            AnimatedContent(
                                targetState = Pair(isLoadingSuggestions, suggestions),
                                transitionSpec = {
                                    fadeIn(animationSpec = effectsSpec) togetherWith fadeOut(animationSpec = effectsSpec)
                                },
                                label = "suggestions_animation",
                                modifier = Modifier.fillMaxWidth()
                            ) { (loading, sugs) ->
                                Column {
                                    if (loading && sugs.isEmpty()) {
                                        UnifiedShimmerProvider {
                                            Column {
                                                repeat(5) {
                                                    SuggestionSkeletonLoader()
                                                }
                                            }
                                        }
                                    } else {
                                        sugs.forEach { suggestion ->
                                            ListItem(
                                                headlineContent = { Text(suggestion) },
                                                leadingContent = { Icon(Icons.Default.Search, null) },
                                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                                modifier = Modifier.clickable { onSuggestionClick(suggestion) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

@Composable
fun SuggestionSkeletonLoader(modifier: Modifier = Modifier) {
    ListItem(
        headlineContent = {
            ShimmerModifier(width = 240.dp, height = 20.dp, shape = RoundedCornerShape(4.dp))
        },
        leadingContent = {
            ShimmerModifier(width = 28.dp, height = 28.dp, shape = CircleShape)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier
    )
}
