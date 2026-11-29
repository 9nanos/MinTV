package tv.own.owntv.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.sports.SportsScreen
import tv.own.owntv.ui.theme.mpx

/**
 * Min TV 0.24: one Sport. The Sport tab is OwnTV's Sports section (scores, calendar, leagues, match and
 * team pages, sport on your channels now) with Min TV's two local rows on top of its first page:
 * the profile's sports channels now, and the followed teams' games in the stored TV guide.
 */
@Composable
internal fun NativeSportScreen(liveVm: LiveViewModel, homeVm: HomeViewModel, profileId: Long?, active: Boolean,
    onPlay: (ChannelEntity, List<ChannelEntity>) -> Unit,
    onSources: () -> Unit, onSettings: (MinTvSettingsDestination) -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit, onHeader: () -> Unit = {}, onChildFocused: () -> Unit, modifier: Modifier = Modifier,
    restoreAfterPlayback: Boolean = false, onPlaybackReturnFinished: () -> Unit = {}) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val usable = active && lifecycle == Lifecycle.State.RESUMED
    val home by liveVm.nativeHomeFavorites.collectAsStateWithLifecycle()
    val library by liveVm.homeLibraryState.collectAsStateWithLifecycle()
    val favorites = home.channels.takeIf { home.profileId == profileId && library.profileId == profileId }.orEmpty()
        .filter { it.sourceId in library.sourceIds && library.visibleFavoriteIds?.contains(it.id) != false }
    val rows = rememberMinTvSportRows(liveVm, profileId, favorites, usable, onPlay)
    var entry by remember(profileId) { mutableStateOf<(() -> Boolean)?>(null) }
    DisposableEffect(profileId, entry) {
        onEntryHook(entry)
        onDispose { onEntryHook(null) }
    }
    // Back from the player: the page's own entry (its first card, or the match page that played).
    tv.own.owntv.features.shell.NativePlaybackContentEntry(restoreAfterPlayback, profileId.toString(), entry, onHeader, onPlaybackReturnFinished)
    SportsScreen(onPlayChannel = onPlay, onAddPlaylist = onSources, onChildFocused = onChildFocused,
        onEntryHook = { entry = it }, contentStart = 64.mpx, active = usable,
        modifier = modifier.fillMaxSize().background(DesignLabBackground).testTag("sport-scores"), liveVm = liveVm, top = rows)
}
