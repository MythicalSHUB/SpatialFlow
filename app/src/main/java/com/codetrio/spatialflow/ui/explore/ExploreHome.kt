@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.explore

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import com.codetrio.spatialflow.ui.theme.stableStatusBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.data.innertube.HomeSection
import com.codetrio.spatialflow.data.innertube.OnlineAlbum
import com.codetrio.spatialflow.data.innertube.OnlineArtist
import com.codetrio.spatialflow.data.innertube.OnlinePlaylist
import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.SearchItem
import com.codetrio.spatialflow.data.innertube.UserProfile
import com.codetrio.spatialflow.data.spotify.SpotifyHomeSection
import com.codetrio.spatialflow.ui.spotify.SpotifyExploreConnectCard
import com.codetrio.spatialflow.ui.spotify.SpotifyHomeSectionRow
import com.codetrio.spatialflow.viewmodel.AccountViewModel
import com.codetrio.spatialflow.viewmodel.ExploreViewModel
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import com.codetrio.spatialflow.viewmodel.SpotifyAuthState
import com.codetrio.spatialflow.viewmodel.SpotifyViewModel

/**
 * Isolated Home stateful container for Explore.
 * Collects ONLY Home-related state flows locally to prevent invalidation from Search or Detail state.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreHome(
    viewModel: ExploreViewModel,
    accountVM: AccountViewModel,
    spotifyViewModel: SpotifyViewModel?,
    effectiveExplorePriority: String,
    homeListState: LazyListState,
    isLandscape: Boolean,
    onSongTouchDown: (OnlineSong) -> Unit,
    onSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onAlbumClick: (OnlineAlbum) -> Unit,
    onArtistClick: (OnlineArtist) -> Unit,
    onPlaylistClick: (OnlinePlaylist) -> Unit,
    onSongMenuClick: (OnlineSong) -> Unit,
    onSectionClick: (browseId: String, params: String?, title: String) -> Unit,
    onRadioClick: (SearchItem) -> Unit,
    onSaveClick: (SearchItem) -> Unit,
    onMoodClick: (String, String, String?) -> Unit,
    onGenresClick: () -> Unit,
    onNavigateToSpotifySignIn: () -> Unit,
    onNavigateToSpotifyPlaylist: (String) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onVoiceSearchClick: () -> Unit = {},
    searchQuery: String = "",
    homeMoods: List<String> = emptyList(),
    currentMood: String? = null,
    onMoodFilterClick: (String?) -> Unit = {},
    onClearSearch: () -> Unit = {},
    onItemLongClick: ((SearchItem) -> Unit)? = null,
    playerSharedViewModel: PlayerSharedViewModel? = null
) {
    // 1. ISOLATED LOCAL STATEFLOW COLLECTIONS
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val homeSections = homeState.homeSections
    val isLoadingHome = homeState.isLoadingHome
    val isRefreshing = homeState.isRefreshing
    val homeError = homeState.error

    val isLoadingMoreHome by viewModel.isLoadingMoreHome.collectAsStateWithLifecycle()

    // Read only inside leaf indicators via provider so track changes never recompose ExploreHome.
    val currentOnlineSongState = viewModel.currentOnlineSong.collectAsStateWithLifecycle()
    val currentSongIdProvider: () -> String? = remember(currentOnlineSongState) {
        { currentOnlineSongState.value?.videoId }
    }

    val onRefreshHome: () -> Unit = remember(viewModel, spotifyViewModel) {
        {
            viewModel.refreshHomeFeed()
            spotifyViewModel?.reload()
            Unit
        }
    }
    val onLoadMoreHome = remember(viewModel) {
        { viewModel.loadMoreHomeSections() }
    }

    ExploreHomeContent(
        homeSections = homeSections,
        isLoadingHome = isLoadingHome,
        isRefreshing = isRefreshing,
        homeError = homeError,
        accountVM = accountVM,
        spotifyViewModel = spotifyViewModel,
        effectiveExplorePriority = effectiveExplorePriority,
        currentSongId = null,
        currentSongIdProvider = currentSongIdProvider,
        isLoadingMoreHome = isLoadingMoreHome,
        homeListState = homeListState,
        isLandscape = isLandscape,
        onRefreshHomeFeed = onRefreshHome,
        onLoadMoreHomeSections = onLoadMoreHome,
        onSongTouchDown = onSongTouchDown,
        onSongClick = onSongClick,
        onAlbumClick = onAlbumClick,
        onArtistClick = onArtistClick,
        onPlaylistClick = onPlaylistClick,
        onSongMenuClick = onSongMenuClick,
        onSectionClick = onSectionClick,
        onRadioClick = onRadioClick,
        onSaveClick = onSaveClick,
        onMoodClick = onMoodClick,
        onGenresClick = onGenresClick,
        onNavigateToSpotifySignIn = onNavigateToSpotifySignIn,
        onNavigateToSpotifyPlaylist = onNavigateToSpotifyPlaylist,
        onSearchClick = onSearchClick,
        onVoiceSearchClick = onVoiceSearchClick,
        searchQuery = searchQuery,
        homeMoods = homeMoods,
        currentMood = currentMood,
        onMoodFilterClick = onMoodFilterClick,
        onClearSearch = remember(viewModel) { { viewModel.clearSearch() } },
        onItemLongClick = onItemLongClick,
        playerSharedViewModel = playerSharedViewModel
    )
}

/**
 * Pure Stateless UI component for Explore Home.
 * Accepts narrow primitives and models to maximize recomposition skipping.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun ExploreHomeContent(
    homeSections: List<HomeSection>,
    isLoadingHome: Boolean,
    isRefreshing: Boolean,
    homeError: String? = null,
    accountVM: AccountViewModel,
    spotifyViewModel: SpotifyViewModel?,
    effectiveExplorePriority: String,
    currentSongId: String? = null,
    isLoadingMoreHome: Boolean,
    homeListState: LazyListState,
    isLandscape: Boolean,
    onRefreshHomeFeed: () -> Unit,
    onLoadMoreHomeSections: () -> Unit,
    onSongTouchDown: (OnlineSong) -> Unit,
    onSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onAlbumClick: (OnlineAlbum) -> Unit,
    onArtistClick: (OnlineArtist) -> Unit,
    onPlaylistClick: (OnlinePlaylist) -> Unit,
    onSongMenuClick: (OnlineSong) -> Unit,
    onSectionClick: (browseId: String, params: String?, title: String) -> Unit,
    onRadioClick: (SearchItem) -> Unit,
    onSaveClick: (SearchItem) -> Unit,
    onMoodClick: (String, String, String?) -> Unit,
    onGenresClick: () -> Unit,
    onNavigateToSpotifySignIn: () -> Unit,
    onNavigateToSpotifyPlaylist: (String) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onVoiceSearchClick: () -> Unit = {},
    searchQuery: String = "",
    homeMoods: List<String> = emptyList(),
    currentMood: String? = null,
    onMoodFilterClick: (String?) -> Unit = {},
    onClearSearch: () -> Unit = {},
    onItemLongClick: ((SearchItem) -> Unit)? = null,
    currentSongIdProvider: (() -> String?)? = null,
    playerSharedViewModel: PlayerSharedViewModel? = null
) {
    val pullToRefreshState = rememberPullToRefreshState()
    val spotifyAuthState by spotifyViewModel?.authState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val spotifyHomeFeed by spotifyViewModel?.homeFeed?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val statusBarPadding = WindowInsets.stableStatusBars.asPaddingValues()
    val topBarHeight = statusBarPadding.calculateTopPadding() + 56.dp

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshHomeFeed,
        state = pullToRefreshState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullToRefreshState,
                isRefreshing = isRefreshing,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (topBarHeight + 6.dp).roundToPx()) }
            )
        }
    ) {
        when {
            homeSections.isNotEmpty() || spotifyViewModel != null -> {
                val keyedYtSections = remember(homeSections) { buildKeyedYtSections(homeSections) }
                val rowStates = remember { mutableMapOf<String, LazyListState>() }
                val currentOnLoadMore by rememberUpdatedState(onLoadMoreHomeSections)
                LazyColumn(
                    state = homeListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent),
                    contentPadding = PaddingValues(top = topBarHeight, bottom = 120.dp)
                ) {
                    item(key = "home-search-bar", contentType = "search_bar") {
                        ExploreSearchBarRow(
                            searchQuery = searchQuery,
                            onSearchClick = onSearchClick,
                            onVoiceSearchClick = onVoiceSearchClick,
                            isRefreshing = isRefreshing,
                            homeMoods = homeMoods,
                            currentMood = currentMood,
                            onMoodClick = onMoodFilterClick,
                            onClearSearch = onClearSearch
                        )
                    }

                    // Hardcoded temporary 2026 Recap slot directly below search bar (flag in RecapExploreBanner2026.kt)
                    if (ENABLE_RECAP_2026_BANNER) {
                        item(key = "recap-2026-banner", contentType = "recap_banner") {
                            RecapExploreBanner2026Slot(playerSharedViewModel = playerSharedViewModel)
                        }
                    }

                    item(key = "greeting-banner", contentType = "greeting") {
                        AccountGreetingHost(accountVM = accountVM)
                    }

                    if (effectiveExplorePriority == "spotify") {
                        renderSpotifySectionsHost(
                            spotifyAuthState = spotifyAuthState,
                            spotifySections = spotifyHomeFeed?.sections.orEmpty(),
                            rowStates = rowStates,
                            onNavigateToSpotifySignIn = onNavigateToSpotifySignIn,
                            onNavigateToSpotifyPlaylist = onNavigateToSpotifyPlaylist
                        )
                        renderYtSections(
                            keyedSections = keyedYtSections,
                            rowStates = rowStates,
                            currentSongId = currentSongId,
                            currentSongIdProvider = currentSongIdProvider,
                            onSongTouchDown = onSongTouchDown,
                            onSongClick = onSongClick,
                            onAlbumClick = onAlbumClick,
                            onArtistClick = onArtistClick,
                            onPlaylistClick = onPlaylistClick,
                            onSongMenuClick = onSongMenuClick,
                            onSectionClick = onSectionClick,
                            onRadioClick = onRadioClick,
                            onSaveClick = onSaveClick,
                            onItemLongClick = onItemLongClick
                        )
                    } else {
                        val headYt = keyedYtSections.take(2)
                        val tailYt = keyedYtSections.drop(2)
                        renderYtSections(
                            keyedSections = headYt,
                            rowStates = rowStates,
                            currentSongId = currentSongId,
                            currentSongIdProvider = currentSongIdProvider,
                            onSongTouchDown = onSongTouchDown,
                            onSongClick = onSongClick,
                            onAlbumClick = onAlbumClick,
                            onArtistClick = onArtistClick,
                            onPlaylistClick = onPlaylistClick,
                            onSongMenuClick = onSongMenuClick,
                            onSectionClick = onSectionClick,
                            onRadioClick = onRadioClick,
                            onSaveClick = onSaveClick,
                            onItemLongClick = onItemLongClick
                        )
                        renderSpotifySectionsHost(
                            spotifyAuthState = spotifyAuthState,
                            spotifySections = spotifyHomeFeed?.sections.orEmpty(),
                            rowStates = rowStates,
                            onNavigateToSpotifySignIn = onNavigateToSpotifySignIn,
                            onNavigateToSpotifyPlaylist = onNavigateToSpotifyPlaylist
                        )
                        renderYtSections(
                            keyedSections = tailYt,
                            rowStates = rowStates,
                            currentSongId = currentSongId,
                            currentSongIdProvider = currentSongIdProvider,
                            onSongTouchDown = onSongTouchDown,
                            onSongClick = onSongClick,
                            onAlbumClick = onAlbumClick,
                            onArtistClick = onArtistClick,
                            onPlaylistClick = onPlaylistClick,
                            onSongMenuClick = onSongMenuClick,
                            onSectionClick = onSectionClick,
                            onRadioClick = onRadioClick,
                            onSaveClick = onSaveClick,
                            onItemLongClick = onItemLongClick
                        )
                    }

                    item(key = "home-yt-fallback", contentType = "yt_fallback") {
                        if (keyedYtSections.isEmpty()) {
                            if (isLoadingHome) {
                                HomeFeedInlineSkeleton()
                            } else {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = homeError ?: "YouTube Music feed unavailable",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                                        )
                                        Button(
                                            onClick = onRefreshHomeFeed,
                                            shapes = ExpressiveButtonTokens.shapes()
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "home-load-more", contentType = "load_more") {
                        if (isLoadingMoreHome) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LoadingIndicator(
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(1.dp))
                        }
                    }
                }

                LaunchedEffect(homeListState) {
                    snapshotFlow {
                        val layoutInfo = homeListState.layoutInfo
                        val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val total = layoutInfo.totalItemsCount
                        total > 0 && lastVisible >= total - 4
                    }
                    .distinctUntilChanged()
                    .collect { shouldLoadMore ->
                        if (shouldLoadMore) {
                            currentOnLoadMore()
                        }
                    }
                }
            }

            isLoadingHome -> {
                HomeFeedSkeleton()
            }

            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = homeError ?: "No content available",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRefreshHomeFeed,
                            shapes = ExpressiveButtonTokens.shapes()) {
                            Text("Load Home Feed")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountGreetingHost(
    accountVM: AccountViewModel
) {
    val userProfile by accountVM.userProfile.collectAsStateWithLifecycle()
    WelcomeGreetingBanner(userName = userProfile?.name)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
private fun LazyListScope.renderSpotifySectionsHost(
    spotifyAuthState: SpotifyAuthState?,
    spotifySections: List<SpotifyHomeSection>,
    rowStates: MutableMap<String, LazyListState>,
    onNavigateToSpotifySignIn: () -> Unit,
    onNavigateToSpotifyPlaylist: (String) -> Unit
) {
    if (spotifyAuthState == SpotifyAuthState.NOT_CONNECTED) {
        item(key = "spotify-connect-card", contentType = "spotify_connect") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                SpotifyExploreConnectCard(
                    onConnect = onNavigateToSpotifySignIn,
                    modifier = Modifier.widthIn(max = 840.dp)
                )
            }
        }
    } else if (spotifySections.isNotEmpty()) {
        itemsIndexed(
            items = spotifySections,
            key = { index, section -> "sp_sec_${index}_${section.uri.ifEmpty { section.title?.hashCode()?.toString() ?: "sec" }}" },
            contentType = { _, _ -> "spotify_section" }
        ) { index, spotifySection ->
            val spKey = "sp_sec_${index}_${spotifySection.uri.ifEmpty { spotifySection.title?.hashCode()?.toString() ?: "sec" }}"
            val rowState = rowStates.getOrPut(spKey) {
                LazyListState(prefetchStrategy = LazyListPrefetchStrategy(nestedPrefetchItemCount = 4))
            }
            SpotifyHomeSectionRow(
                section = spotifySection,
                onPlaylistClick = onNavigateToSpotifyPlaylist,
                rowState = rowState
            )
        }
    }
}

private fun buildKeyedYtSections(homeSections: List<HomeSection>): List<Pair<String, HomeSection>> {
    val seenCounts = HashMap<String, Int>(homeSections.size)
    return homeSections.map { section ->
        val base = "yt_sec_${section.browseEndpoint.orEmpty()}_${section.params.orEmpty()}_${section.title.hashCode()}"
        val count = seenCounts.getOrDefault(base, 0)
        seenCounts[base] = count + 1
        val uniqueKey = if (count == 0) base else "${base}_$count"
        uniqueKey to section
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
private fun LazyListScope.renderYtSections(
    keyedSections: List<Pair<String, HomeSection>>,
    rowStates: MutableMap<String, LazyListState>,
    currentSongId: String?,
    currentSongIdProvider: (() -> String?)? = null,
    onSongTouchDown: (OnlineSong) -> Unit,
    onSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit,
    onAlbumClick: (OnlineAlbum) -> Unit,
    onArtistClick: (OnlineArtist) -> Unit,
    onPlaylistClick: (OnlinePlaylist) -> Unit,
    onSongMenuClick: (OnlineSong) -> Unit,
    onSectionClick: (browseId: String, params: String?, title: String) -> Unit,
    onRadioClick: (SearchItem) -> Unit,
    onSaveClick: (SearchItem) -> Unit,
    onItemLongClick: ((SearchItem) -> Unit)? = null
) {
    itemsIndexed(
        items = keyedSections,
        key = { _, (uniqueKey, _) -> uniqueKey },
        contentType = { _, (_, section) ->
            when {
                section.title.contains("personalized mix", ignoreCase = true) -> "bento_section"
                section.title.contains("speed dial", ignoreCase = true) -> "speed_dial_section"
                section.title.contains("daily discover", ignoreCase = true) -> "discover_section"
                section.title.contains("community", ignoreCase = true) -> "community_section"
                section.title.contains("video", ignoreCase = true) -> "video_carousel_section"
                section.items.isNotEmpty() && section.items.all { it is SearchItem.Song } -> "song_column_section"
                else -> "carousel_section"
            }
        }
    ) { _, (uniqueKey, section) ->
        val rowState = rowStates.getOrPut(uniqueKey) {
            LazyListState(prefetchStrategy = LazyListPrefetchStrategy(nestedPrefetchItemCount = 4))
        }
        HomeSectionRow(
            section = section,
            currentSongId = currentSongId,
            currentSongIdProvider = currentSongIdProvider,
            rowState = rowState,
            onSongTouchDown = onSongTouchDown,
            onSongClick = onSongClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onPlaylistClick = onPlaylistClick,
            onSongMenuClick = onSongMenuClick,
            onSectionClick = onSectionClick,
            onRadioClick = onRadioClick,
            onSaveClick = onSaveClick,
            onItemLongClick = onItemLongClick
        )
    }
}


