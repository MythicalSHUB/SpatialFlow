package com.codetrio.spatialflow.data.innertube

import com.metrolist.innertubex.models.AccountInfo
import com.metrolist.innertubex.models.response.AccountsListResponse
import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.AlbumPage as ItxAlbumPage
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.ArtistPage as ItxArtistPage
import com.metrolist.innertubex.pages.BrowseLink
import com.metrolist.innertubex.pages.BrowsePage as ItxBrowsePage
import com.metrolist.innertubex.pages.EpisodeItem
import com.metrolist.innertubex.pages.PageContinuation
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.PlaylistPage as ItxPlaylistPage
import com.metrolist.innertubex.pages.PodcastItem
import com.metrolist.innertubex.pages.SearchFilter as ItxSearchFilter
import com.metrolist.innertubex.pages.SearchPage as ItxSearchPage
import com.metrolist.innertubex.pages.Section as ItxSection
import com.metrolist.innertubex.pages.SongItem as ItxSongItem
import com.metrolist.innertubex.pages.YTItem
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Maps `com.metrolist.innertubex.pages.*` and `com.metrolist.innertubex.models.*`
 * into SpatialFlow's [InnerTubeModels] domain types, while remembering [PageContinuation]
 * visitor context for token-only continuation calls.
 */
object InnerTubePageMapper {

    private const val MAX_CACHED_CONTINUATIONS = 256
    private val continuationCache = ConcurrentHashMap<String, PageContinuation>()

    fun rememberContinuation(cont: PageContinuation?): String? {
        if (cont == null || cont.token.isBlank()) return null
        if (continuationCache.size >= MAX_CACHED_CONTINUATIONS) {
            continuationCache.keys.firstOrNull()?.let { continuationCache.remove(it) }
        }
        continuationCache[cont.token] = cont
        return cont.token
    }

    fun resolveContinuation(token: String): PageContinuation =
        continuationCache[token] ?: PageContinuation(token = token, visitorData = InnerTubeBase.visitorData)

    fun toItxSearchFilter(filter: SearchFilter?): ItxSearchFilter? = when (filter) {
        SearchFilter.SONGS -> ItxSearchFilter.SONGS
        SearchFilter.VIDEOS -> ItxSearchFilter.VIDEOS
        SearchFilter.ALBUMS -> ItxSearchFilter.ALBUMS
        SearchFilter.ARTISTS -> ItxSearchFilter.ARTISTS
        SearchFilter.PLAYLISTS -> ItxSearchFilter.COMMUNITY_PLAYLISTS
        null -> null
    }

    fun formatDuration(seconds: Int?): String? {
        if (seconds == null || seconds <= 0) return null
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    private val YTIMG_LOW_RES_REGEX = Regex("""(https?://[^/]*ytimg\.com/vi(?:_webp)?/[A-Za-z0-9_-]{11}/)(?:default|mqdefault)\.(?:jpg|webp).*""")
    private val YTIMG_VIDEO_ID_REGEX = Regex("""https?://[^/]*ytimg\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/[^/?#]+.*""")

    fun highResThumbnail(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val lowMatch = YTIMG_LOW_RES_REGEX.matchEntire(url)
        if (lowMatch != null) return "${lowMatch.groupValues[1]}hqdefault.jpg"
        return when {
            url.contains("lh3.googleusercontent.com") || url.contains("yt3.ggpht.com") ->
                url.replace(Regex("=w\\d+-h\\d+[^&?]*"), "=w720-h720-l90-rj")
                    .replace(Regex("=s\\d+[^&?]*"), "=s720-c-k-c0x00ffffff-no-rj")
            else -> url
        }
    }

    fun ytimgHq720Candidate(url: String?): String? =
        url?.let { YTIMG_VIDEO_ID_REGEX.matchEntire(it)?.groupValues?.get(1) }
            ?.let { "https://i.ytimg.com/vi/$it/hq720.jpg" }

    fun toOnlineSong(song: ItxSongItem): OnlineSong {
        val durationSec = song.durationSeconds
        val videoType = song.musicVideoType
        val isVideo = videoType == "MUSIC_VIDEO_TYPE_OMV" ||
            videoType == "MUSIC_VIDEO_TYPE_UGC" ||
            videoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
        return OnlineSong(
            videoId = song.id,
            title = song.title,
            artist = song.artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
            albumName = song.album?.name,
            albumId = song.album?.id,
            artistId = song.artists.firstOrNull { !it.id.isNullOrBlank() }?.id,
            duration = formatDuration(durationSec),
            durationMs = (durationSec ?: 0) * 1000L,
            thumbnailUrl = highResThumbnail(song.thumbnail),
            isExplicit = song.explicit,
            isVideo = isVideo,
            musicVideoType = videoType,
        )
    }

    fun toOnlineSong(episode: EpisodeItem): OnlineSong {
        val durationSec = episode.durationSeconds
        return OnlineSong(
            videoId = episode.id,
            title = episode.title,
            artist = episode.author?.name ?: "Podcast",
            artistId = episode.author?.id,
            duration = episode.durationText ?: formatDuration(durationSec),
            durationMs = (durationSec ?: 0) * 1000L,
            thumbnailUrl = highResThumbnail(episode.thumbnail),
            isVideo = false,
            musicVideoType = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE",
        )
    }

    fun toOnlineAlbum(album: AlbumItem): OnlineAlbum = OnlineAlbum(
        browseId = album.id,
        playlistId = album.playlistId,
        title = album.title,
        artists = album.artists.map { OnlineArtistRef(name = it.name, id = it.id) },
        year = album.year,
        thumbnailUrl = highResThumbnail(album.thumbnail),
    )

    fun toOnlineArtist(artist: ArtistItem): OnlineArtist = OnlineArtist(
        browseId = artist.id,
        title = artist.title,
        thumbnailUrl = highResThumbnail(artist.thumbnail),
        subscriberCount = artist.subtitle,
    )

    fun toOnlinePlaylist(playlist: PlaylistItem): OnlinePlaylist = OnlinePlaylist(
        playlistId = playlist.playlistId,
        title = playlist.title,
        author = playlist.author?.let { OnlineArtistRef(name = it.name, id = it.id) },
        songCount = playlist.subtitle,
        thumbnailUrl = highResThumbnail(playlist.thumbnail),
    )

    fun toOnlinePlaylist(podcast: PodcastItem): OnlinePlaylist = OnlinePlaylist(
        playlistId = podcast.id,
        title = podcast.title,
        author = podcast.author?.let { OnlineArtistRef(name = it.name, id = it.id) },
        thumbnailUrl = highResThumbnail(podcast.thumbnail),
    )

    fun toOnlinePlaylist(link: BrowseLink): OnlinePlaylist = OnlinePlaylist(
        playlistId = "GENRE::${link.id}::${link.params.orEmpty()}",
        title = link.title,
        thumbnailUrl = highResThumbnail(link.thumbnail),
        color = link.color,
    )

    fun toSearchItem(item: YTItem): SearchItem = when (item) {
        is ItxSongItem -> SearchItem.Song(song = toOnlineSong(item))
        is EpisodeItem -> SearchItem.Song(song = toOnlineSong(episode = item))
        is AlbumItem -> SearchItem.Album(album = toOnlineAlbum(item))
        is ArtistItem -> SearchItem.Artist(artist = toOnlineArtist(item))
        is PlaylistItem -> SearchItem.Playlist(playlist = toOnlinePlaylist(item))
        is PodcastItem -> SearchItem.Playlist(playlist = toOnlinePlaylist(item))
        is BrowseLink -> SearchItem.Playlist(playlist = toOnlinePlaylist(link = item))
    }

    fun toHomeSection(section: ItxSection): HomeSection = HomeSection(
        title = section.title.orEmpty(),
        items = section.items.map(::toSearchItem),
        browseEndpoint = section.more?.id,
        params = section.more?.params,
    )

    fun toHomePage(page: ItxBrowsePage): HomePage = HomePage(
        sections = page.sections.map(::toHomeSection),
        continuation = rememberContinuation(page.continuation),
        moods = page.chips.map { it.title },
    )

    fun toSearchResult(page: ItxSearchPage): SearchResult {
        val out = mutableListOf<SearchItem>()
        for (section in page.sections) {
            val isTopResultSection = section.title.equals("Top result", ignoreCase = true)
            if (isTopResultSection && section.items.isNotEmpty()) {
                out.add(SearchItem.Header(section.title!!))
                val first = section.items.first()
                toTopResult(first)?.let { out.add(it) }
                section.items.drop(1).forEach { out.add(toSearchItem(it)) }
            } else {
                if (!section.title.isNullOrBlank()) {
                    out.add(SearchItem.Header(section.title!!))
                }
                section.items.forEach { out.add(toSearchItem(it)) }
            }
        }
        return SearchResult(
            items = out,
            continuation = rememberContinuation(page.continuation),
        )
    }

    private fun toTopResult(item: YTItem): SearchItem.TopResult? = when (item) {
        is ItxSongItem -> {
            val song = toOnlineSong(item)
            SearchItem.TopResult(
                title = song.title,
                subtitle = song.artist,
                itemType = if (song.isVideo) "Video" else "Song",
                thumbnailUrl = song.thumbnailUrl,
                song = song,
            )
        }
        is EpisodeItem -> {
            val song = toOnlineSong(item)
            SearchItem.TopResult(
                title = song.title,
                subtitle = song.artist,
                itemType = "Episode",
                thumbnailUrl = song.thumbnailUrl,
                song = song,
            )
        }
        is AlbumItem -> {
            val album = toOnlineAlbum(item)
            SearchItem.TopResult(
                title = album.title,
                subtitle = album.artists.joinToString(", ") { it.name }.ifBlank { "Album" },
                itemType = "Album",
                thumbnailUrl = album.thumbnailUrl,
                album = album,
            )
        }
        is ArtistItem -> {
            val artist = toOnlineArtist(item)
            SearchItem.TopResult(
                title = artist.title,
                subtitle = artist.subscriberCount ?: "Artist",
                itemType = "Artist",
                thumbnailUrl = artist.thumbnailUrl,
                artist = artist,
            )
        }
        is PlaylistItem -> {
            val playlist = toOnlinePlaylist(item)
            SearchItem.TopResult(
                title = playlist.title,
                subtitle = playlist.author?.name ?: playlist.songCount ?: "Playlist",
                itemType = "Playlist",
                thumbnailUrl = playlist.thumbnailUrl,
                playlist = playlist,
            )
        }
        is PodcastItem, is BrowseLink -> null
    }

    fun toAlbumPage(page: ItxAlbumPage): AlbumPage {
        val otherVersions = page.sections
            .flatMap { it.items }
            .filterIsInstance<AlbumItem>()
            .map(::toOnlineAlbum)
        return AlbumPage(
            album = toOnlineAlbum(page.album),
            songs = page.songs.map(::toOnlineSong),
            otherVersions = otherVersions,
        )
    }

    fun toArtistPage(page: ItxArtistPage): ArtistPage = ArtistPage(
        artist = OnlineArtist(
            browseId = page.artist.id,
            title = page.artist.title,
            thumbnailUrl = highResThumbnail(page.artist.thumbnail),
            subscriberCount = page.subscriberCountText ?: page.artist.subtitle,
        ),
        sections = page.sections.map(::toHomeSection),
        description = page.description,
    )

    fun toPlaylistPage(page: ItxPlaylistPage): PlaylistPage = PlaylistPage(
        playlist = toOnlinePlaylist(page.playlist).copy(
            songCount = page.countText ?: page.playlist.subtitle,
        ),
        songs = page.items.items.mapNotNull { item ->
            when (item) {
                is ItxSongItem -> toOnlineSong(item)
                is EpisodeItem -> toOnlineSong(item)
                else -> null
            }
        },
        continuation = rememberContinuation(page.items.continuation),
    )

    fun toUserProfile(info: AccountInfo): UserProfile = UserProfile(
        name = info.name,
        handle = info.channelHandle,
        email = info.email,
        avatarUrl = highResThumbnail(info.thumbnailUrl),
    )

    fun toChannelAccount(account: AccountsListResponse.Account): YouTubeChannelAccount = YouTubeChannelAccount(
        name = account.displayName,
        handle = account.channelHandle,
        email = account.byline,
        avatarUrl = highResThumbnail(account.thumbnailUrl),
        pageId = account.pageId,
        isSelected = account.isSelected,
    )
}
