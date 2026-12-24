package com.codetrio.spatialflow.ui.explore

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import com.codetrio.spatialflow.ui.animation.AppMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.codetrio.spatialflow.ui.theme.stableStatusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.ui.components.rememberThrottledBackdrop
import com.codetrio.spatialflow.ui.components.throttledLayerBackdrop
import com.codetrio.spatialflow.data.innertube.OnlineAlbum
import com.codetrio.spatialflow.data.innertube.OnlineArtist
import com.codetrio.spatialflow.data.innertube.OnlinePlaylist
import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.SearchFilter
import com.codetrio.spatialflow.data.innertube.SearchItem
import com.codetrio.spatialflow.viewmodel.AccountViewModel
import com.codetrio.spatialflow.viewmodel.ExploreViewModel
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import com.codetrio.spatialflow.viewmodel.SpotifyViewModel

private val DetailScreens = setOf("album", "artist", "playlist", "section", "genres", "mood")

/**
 * Isolated Navigation Host component for Explore.
 * Encapsulates SharedTransitionLayout and AnimatedContent for screen switching.
 * SearchHeader observes search state locally to prevent invalidating Home.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreNavigationHost(
    currentScreen: String,
    screenPriority: Map<String, Int>,
    exploreViewModel: ExploreViewModel,
    accountVM: AccountViewModel,
    spotifyViewModel: SpotifyViewModel?,
    onCloseAccount: () -> Unit,
    onNavigateToGoogleSignIn: () -> Unit,
    onNavigateToSpotifySignIn: () -> Unit,
    onNavigateToSpotifyPlaylist: (String) -> Unit = {},
    onDetailBack: () -> Unit,
    onDetailSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onSongMenuClick: (OnlineSong) -> Unit,
    onStartRadioClick: (String) -> Unit,
    onAlbumClick: (OnlineAlbum) -> Unit,
    onArtistClick: (OnlineArtist) -> Unit,
    onPlaylistClick: (OnlinePlaylist) -> Unit,
    onSubscribeClick: (String) -> Unit,
    onSectionClick: (String, String?, String) -> Unit,
    onGenreClick: (String, String, String?) -> Unit,
    isSearchActive: Boolean,
    effectiveExplorePriority: String,
    homeListState: LazyListState,
    searchListState: LazyListState,
    isLandscape: Boolean,
    onSongTouchDown: (OnlineSong) -> Unit,
    onRadioClick: (SearchItem) -> Unit,
    onSaveClick: (SearchItem) -> Unit,
    onMoodClick: (String?) -> Unit,
    onGenresClick: () -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onHistoryItemClick: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onAccountVisibleChange: (Boolean) -> Unit,
    onAccountHistorySongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onClearSearch: () -> Unit,
    onTopResultPlayClick: (SearchItem.TopResult) -> Unit,
    onTopResultClick: (SearchItem.TopResult) -> Unit,
    onSearchItemClick: (SearchItem) -> Unit,
    onSearchItemTouchDown: (SearchItem) -> Unit,
    onItemLongClick: ((SearchItem) -> Unit)? = null,
    playerSharedViewModel: PlayerSharedViewModel? = null
) {
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    // Avoid wrapping ExploreHome in SharedTransitionLayout (LookaheadScope), which forces two-pass layout during scroll.
    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
            if (!AppMotion.enabled) {
                return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
            }
            val isDetailTransition = initialState in DetailScreens || targetState in DetailScreens

            if (isDetailTransition) {
                (fadeIn(animationSpec = tween(220, easing = AppMotion.ContainerCloseEasing)) +
                    scaleIn(initialScale = 0.94f, animationSpec = AppMotion.openSpring()))
                    .togetherWith(
                        fadeOut(animationSpec = tween(220, easing = AppMotion.ContainerCloseEasing)) +
                            scaleOut(targetScale = 0.96f, animationSpec = AppMotion.closeTween())
                    )
            } else {
                val initialWeight = screenPriority[initialState] ?: 0
                val targetWeight = screenPriority[targetState] ?: 0

                if (targetWeight > initialWeight) {
                    (slideInHorizontally(animationSpec = AppMotion.openSpring()) { it / 8 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(animationSpec = AppMotion.closeTween()) { -it / 8 } + fadeOut(tween(200)))
                } else {
                    (slideInHorizontally(animationSpec = AppMotion.openSpring()) { -it / 8 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(animationSpec = AppMotion.closeTween()) { it / 8 } + fadeOut(tween(200)))
                }
            }
        },
        label = "Explore Expressive Transitions"
    ) { screen ->
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            when (screen) {
                "account" -> {
                    AccountScreen(
                        viewModel = accountVM,
                        spotifyViewModel = spotifyViewModel,
                        onBack = onCloseAccount,
                        onSongClick = { song, queue, index -> onDetailSongClick(song, queue, index) },
                        onNavigateToSignIn = onNavigateToGoogleSignIn,
                        onNavigateToSpotifySignIn = onNavigateToSpotifySignIn
                    )
                }

                "home" -> {
                    // Isolated Search State Collections for Header
                    val searchState by exploreViewModel.searchState.collectAsStateWithLifecycle()
                    val searchQuery = searchState.searchQuery
                    val searchResults = searchState.searchResults
                    val suggestions = searchState.suggestions
                    val searchHistory = searchState.searchHistory
                    val isLoadingSuggestions = searchState.isLoadingSuggestions
                    val currentFilter by exploreViewModel.searchFilter.collectAsStateWithLifecycle()

                    val userProfile by accountVM.userProfile.collectAsStateWithLifecycle()
                    val accountHistory by accountVM.history.collectAsStateWithLifecycle()

                    val exploreBackdrop = rememberThrottledBackdrop(MaterialTheme.colorScheme.background)

                    val isScrolled by remember(homeListState, searchListState, searchQuery, searchResults) {
                        derivedStateOf {
                            if (searchQuery.isNotBlank() || searchResults.isNotEmpty()) {
                                searchListState.firstVisibleItemIndex > 0 || searchListState.firstVisibleItemScrollOffset > 20
                            } else {
                                homeListState.firstVisibleItemIndex > 0 || homeListState.firstVisibleItemScrollOffset > 20
                            }
                        }
                    }

                    val isSearching = isSearchActive || searchQuery.isNotBlank() || searchResults.isNotEmpty()

                    Box(modifier = Modifier.fillMaxSize()) {
                        // 1. Main Content Area (single throttled LayerBackdrop feeds both top LiquidGlass & downscaled top fade)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .throttledLayerBackdrop(
                                    backdrop = exploreBackdrop,
                                    frozen = { isSearchActive }
                                )
                        ) {
                                    if (searchQuery.isNotBlank() || searchResults.isNotEmpty()) {
                                        // Search Results Mode: query bar + filter chips + search results list
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .stableStatusBarsPadding()
                                        ) {
                                            SearchResultsFilterHeader(
                                                searchQuery = searchQuery,
                                                onClearSearch = onClearSearch,
                                                onSearchClick = { onSearchActiveChange(true) },
                                                currentFilter = currentFilter,
                                                onFilterClick = { filter: SearchFilter? -> exploreViewModel.setSearchFilter(filter) }
                                            )
                                            Box(modifier = Modifier.weight(1f)) {
                                                ExploreSearch(
                                                    viewModel = exploreViewModel,
                                                    searchListState = searchListState,
                                                    onTopResultPlayClick = onTopResultPlayClick,
                                                    onTopResultClick = onTopResultClick,
                                                    onSaveClick = onSaveClick,
                                                    onSongMenuClick = onSongMenuClick,
                                                    onSearchItemClick = onSearchItemClick,
                                                    onSearchItemTouchDown = onSearchItemTouchDown,
                                                    onLoadMoreResults = { exploreViewModel.loadMoreResults() },
                                                    onItemLongClick = onItemLongClick
                                                )
                                            }
                                        }
                                    } else {
                                        // Explore Home Feed (LazyColumn has contentPadding.top so Search bar row starts below header and scrolls under)
                                        ExploreHome(
                                            viewModel = exploreViewModel,
                                            accountVM = accountVM,
                                            spotifyViewModel = spotifyViewModel,
                                            effectiveExplorePriority = effectiveExplorePriority,
                                            homeListState = homeListState,
                                            isLandscape = isLandscape,
                                            onSongTouchDown = onSongTouchDown,
                                            onSongClick = onDetailSongClick,
                                            onAlbumClick = onAlbumClick,
                                            onArtistClick = onArtistClick,
                                            onPlaylistClick = onPlaylistClick,
                                            onSongMenuClick = onSongMenuClick,
                                            onSectionClick = onSectionClick,
                                            onRadioClick = onRadioClick,
                                            onSaveClick = onSaveClick,
                                            onMoodClick = { title, browseId, params -> onGenreClick(title, browseId, params) },
                                            onGenresClick = onGenresClick,
                                            onNavigateToSpotifySignIn = onNavigateToSpotifySignIn,
                                            onNavigateToSpotifyPlaylist = onNavigateToSpotifyPlaylist,
                                            onSearchClick = { onSearchActiveChange(true) },
                                            onVoiceSearchClick = { onSearchActiveChange(true) },
                                            searchQuery = searchQuery,
                                            homeMoods = emptyList(),
                                            currentMood = null,
                                            onMoodFilterClick = onMoodClick,
                                            onItemLongClick = onItemLongClick,
                                            playerSharedViewModel = playerSharedViewModel
                                        )
                                    }
                                }

                                // 2. Pinned Top Sticky Header (App Logo + "SpatialFlow" title on left, Liquid Glass Account button on right)
                                // Animated out when in search results or active search mode
                                AnimatedVisibility(
                                    visible = !isSearching,
                                    enter = fadeIn(animationSpec = effectsSpec) + slideInVertically(
                                        initialOffsetY = { -it },
                                        animationSpec = spatialSpec
                                    ),
                                    exit = fadeOut(animationSpec = effectsSpec) + slideOutVertically(
                                        targetOffsetY = { -it },
                                        animationSpec = spatialSpec
                                    ),
                                    modifier = Modifier.align(Alignment.TopCenter)
                                ) {
                                    ExploreStickyHeader(
                                        userProfile = userProfile,
                                        onAccountClick = { onAccountVisibleChange(true) },
                                        isScrolled = isScrolled,
                                        backdrop = exploreBackdrop,
                                        scrollInvalidator = {
                                            if (searchQuery.isNotBlank() || searchResults.isNotEmpty()) {
                                                searchListState.firstVisibleItemIndex * 100_000 + searchListState.firstVisibleItemScrollOffset
                                            } else {
                                                homeListState.firstVisibleItemIndex * 100_000 + homeListState.firstVisibleItemScrollOffset
                                            }
                                        }
                                    )
                                }

                                // 3. Active Search Overlay with native Material 3 Expressive motion
                                AnimatedVisibility(
                                    visible = isSearchActive,
                                    enter = fadeIn(animationSpec = effectsSpec) + slideInVertically(
                                        initialOffsetY = { -it / 6 },
                                        animationSpec = spatialSpec
                                    ),
                                    exit = fadeOut(animationSpec = effectsSpec) + slideOutVertically(
                                        targetOffsetY = { -it / 6 },
                                        animationSpec = spatialSpec
                                    ),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    SearchHeader(
                                        searchQuery = searchQuery,
                                        onQueryChange = { query: String -> exploreViewModel.setSearchQuery(query) },
                                        onSearch = { query: String -> exploreViewModel.search(query); onSearchActiveChange(false) },
                                        isSearchActive = isSearchActive,
                                        searchListState = searchListState,
                                        accountHistory = accountHistory,
                                        onAccountHistorySongClick = onAccountHistorySongClick,
                                        onSearchActiveChange = onSearchActiveChange,
                                        searchResults = searchResults,
                                        searchHistory = searchHistory,
                                        onClearSearchHistory = { exploreViewModel.clearSearchHistory() },
                                        onRemoveFromSearchHistory = { item: String -> exploreViewModel.removeFromSearchHistory(item) },
                                        onHistoryItemClick = onHistoryItemClick,
                                        suggestions = suggestions,
                                        isLoadingSuggestions = isLoadingSuggestions,
                                        onSuggestionClick = onSuggestionClick,
                                        onAccountVisibleChange = onAccountVisibleChange,
                                        userProfile = userProfile,
                                        homeMoods = emptyList<String>(),
                                        currentMood = null,
                                        onMoodClick = onMoodClick,
                                        currentFilter = currentFilter,
                                        onFilterClick = { filter: SearchFilter? -> exploreViewModel.setSearchFilter(filter) },
                                        isLandscape = isLandscape,
                                        onClearSearch = onClearSearch,
                                        onCategoryClick = { title: String, browseId: String, params: String? ->
                                            onSearchActiveChange(false)
                                            onGenreClick(title, browseId, params)
                                        },
                                        onGenresClick = {
                                            onSearchActiveChange(false)
                                            onGenresClick()
                                        }
                                    )
                                }
                            }
                        }

                        else -> {
                            ExploreDetailHost(
                                screen = screen,
                                viewModel = exploreViewModel,
                                onBack = onDetailBack,
                                onSongClick = onDetailSongClick,
                                onSongMenuClick = onSongMenuClick,
                                onStartRadioClick = onStartRadioClick,
                                onAlbumClick = onAlbumClick,
                                onArtistClick = onArtistClick,
                                onPlaylistClick = onPlaylistClick,
                                onSubscribeClick = onSubscribeClick,
                                onSectionClick = onSectionClick,
                                onGenreClick = onGenreClick
                            )
                        }
                    }
                }
            }
        }
