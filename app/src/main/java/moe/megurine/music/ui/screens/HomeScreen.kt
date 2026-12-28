package moe.megurine.music.ui.screens
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.megurine.music.music.store.CoverLoader
import moe.megurine.music.music.store.CoverSize
import moe.megurine.music.music.store.HomeRecommendStore
import moe.megurine.music.music.Song
import moe.megurine.music.music.api.SongRecommender
import moe.megurine.music.ui.components.CardInfoAction
import moe.megurine.music.ui.components.CardInfoSection
import moe.megurine.music.ui.components.SafeAreaPullToRefresh
import moe.megurine.music.ui.components.SectionHeading
import moe.megurine.music.ui.components.SectionSpacing
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import moe.megurine.music.ui.utils.PlayBarTopReserve
import moe.megurine.music.ui.utils.responsiveColumnCount
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Album1
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import moe.megurine.music.music.api.StreamApi.RankingItem


@Composable
fun HomeScreen(
    onPlaySongs: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenLocalLibrary: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    active: Boolean = true,
    scrollBehavior: ScrollBehavior? = null,

    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
) {
    val appActions = LocalAppActions.current
    val history by appActions.library.history.collectAsStateWithLifecycle()
    val playlists by appActions.library.playlists.collectAsStateWithLifecycle()
    val favorites by appActions.library.favorites.collectAsStateWithLifecycle()
    val followedArtists by appActions.library.followedArtists.collectAsStateWithLifecycle()
    val settings by appActions.library.settings.collectAsStateWithLifecycle()

    val localPool = remember(history, playlists, favorites) {
        (history + favorites + playlists.flatMap { it.songs })
            .distinctBy { it.id }

            .filterNot { it.isRadio }
    }
    val preferenceEnabled = settings.playlistPreferenceEnabled
    val preferences = settings.playlistPreferences
    val recommendSongs by HomeRecommendStore.songs.collectAsStateWithLifecycle()

    val refreshScope = rememberCoroutineScope()
    val pullState = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }

    val recommendRowState = rememberLazyListState()

    fun refreshRecommend() {
        if (refreshing) return
        val seeds = localPool
        val followed = followedArtists
        val preferenceOn = preferenceEnabled
        val prefs = preferences
        refreshing = true
        refreshScope.launch {
            val expanded = runCatching {
                SongRecommender.recommend(
                    seeds = seeds,
                    followed = followed,
                    preferences = prefs,
                    preferenceEnabled = preferenceOn,
                )
            }.getOrDefault(emptyList())
            delay(420)
            val pool = (seeds + expanded).distinctBy { it.id }
            if (pool.isNotEmpty()) {
                HomeRecommendStore.update(pool.shuffled().take(10))
            }
            refreshing = false
        }
    }

    LaunchedEffect(recommendSongs, active) {
        if (!active) return@LaunchedEffect
        recommendSongs.forEach { s ->

            val c = appActions.stream.coverUrl(s, CoverSize.MEDIUM.request)
            if (c.isNotBlank()) CoverLoader.pin(c, CoverSize.MEDIUM.decode)
        }
    }

    val titlePad = 26.dp
    val cardPad = 16.dp
    val cardShape = rememberSquircleShape(20.dp)
    val cardColors = cardGlassColors()
    val emptyRecommendCard: @Composable () -> Unit = {
        Card(
            cornerRadius = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = cardPad, end = cardPad)
                .cardGlass(cardShape),

            insideMargin = PaddingValues(0.dp),
            colors = cardColors,
        ) {
            CardInfoSection(
                icon = MiuixIcons.Symbol.Album1.toImageVector(),
                title = "Ancora nessun brano consigliato",
                subtitle = "Ascolta qualche brano e avrai consigli su misura",

                actions = listOf(
                    CardInfoAction("Cerca brani", onClick = onOpenSearch),
                    CardInfoAction("Scansiona brani locali", onClick = onOpenLocalLibrary),
                    CardInfoAction("Personalizza l'app", onClick = onOpenSettings),
                ),
            )
        }
    }
    val recommendRow: @Composable () -> Unit = {
        LazyRow(
            state = recommendRowState,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val start = contentStartInset.roundToPx()
                    val end = contentEndInset.roundToPx()
                    val slot = constraints.maxWidth
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = slot + start + end,
                            maxWidth = slot + start + end,
                            minHeight = constraints.minHeight,
                            maxHeight = constraints.maxHeight,
                        ),
                    )
                    layout(slot, placeable.height) {
                        placeable.placeRelative(-start, 0)
                    }
                }
                .overScrollHorizontal(),
            contentPadding = PaddingValues(
                start = cardPad + contentStartInset,
                end = cardPad + contentEndInset,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(recommendSongs, key = { _, s -> s.id }) { index, song ->
                RecommendCard(
                    song = song,
                    active = active,
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(320, easing = FastOutSlowInEasing),
                        fadeOutSpec = tween(200, easing = FastOutSlowInEasing),
                        placementSpec = null,
                    ),
                ) { onPlaySongs(recommendSongs, index) }
            }
        }
    }

    val localSongs by appActions.local.songs.collectAsStateWithLifecycle()
    val hiddenSongIds by moe.megurine.music.music.store.HiddenLibrary.songIds.collectAsStateWithLifecycle()
    val recentlyPlayed = remember(history, hiddenSongIds) {
        history.asReversed().filterNot { it.isRadio || it.id in hiddenSongIds }.take(3)
    }
    val recentlyAdded = remember(localSongs, hiddenSongIds) {
        localSongs.filterNot { it.id in hiddenSongIds }.sortedByDescending { it.addedAtMs }.take(3)
    }

    val songListCard: @Composable (List<Song>, String) -> Unit = { songs, emptyText ->
        Card(
            cornerRadius = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = cardPad, end = cardPad)
                .cardGlass(cardShape),
            insideMargin = PaddingValues(vertical = 4.dp),
            colors = cardColors,
        ) {
            if (songs.isEmpty()) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = emptyText,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                songs.forEachIndexed { index, song ->
                    moe.megurine.music.ui.components.TrackRow(
                        song = song,
                        onClick = { onPlaySongs(songs, index) },
                        onMore = { onMore(song) },
                    )
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        SafeAreaPullToRefresh(
            isRefreshing = refreshing,
            onRefresh = { refreshRecommend() },
            contentStartInset = contentStartInset,
            contentEndInset = contentEndInset,
            pullToRefreshState = pullState,
            topAppBarScrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(top = topInset),
            refreshTexts = listOf("Trascina per nuovi consigli", "Rilascia per nuovi consigli", "Sto preparando nuovi consigli", "Consigli aggiornati"),
            refreshTextStyle = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
        ) {
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(onOffsetChanged = { offset -> scrollBehavior?.state?.overscrollOffset = offset })
                    .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                contentPadding = PaddingValues(
                    start = contentStartInset,
                    end = contentEndInset,
                    top = topInset + 4.dp,
                    bottom = PlayBarTopReserve + 24.dp,
                ),
            ) {
                item(key = "played") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHeading(text = "Brani ascoltati di recente", startPadding = titlePad, endPadding = titlePad)
                        songListCard(recentlyPlayed, "Non hai ancora ascoltato nessun brano")
                    }
                }
                item(key = "added") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(SectionSpacing))
                        SectionHeading(text = "Ultimi brani scaricati", startPadding = titlePad, endPadding = titlePad)
                        songListCard(recentlyAdded, "Nessun brano sul dispositivo: scansiona la libreria")
                    }
                }
                item(key = "recommend") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(SectionSpacing))
                        SectionHeading(text = "Potrebbe piacerti", startPadding = titlePad, endPadding = titlePad)
                        if (recommendSongs.isEmpty()) emptyRecommendCard() else recommendRow()
                    }
                }
            }
        }
    }
}
