package tv.own.owntv.features.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.*
import tv.own.owntv.R
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.source.sourcePickerOpeningGuard
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.theme.mpx

/** What Hold OK on a channel offers, in the order the menu lists it. */
internal enum class QuickAction(val tag: String) {
    PLAY("quick-play"), SOURCES("quick-sources"), FAVORITE("quick-favorite"), REMIND("quick-remind"),
    RECORD("quick-record"), HIDE("quick-hide"),
}

/**
 * The rows for one channel. Favourite and Record need the channel row itself, so they wait for it;
 * Remind needs a programme that has not started yet. Everything else is always there.
 */
internal fun quickActions(channelKnown: Boolean, nextProgramme: SwedishProgramme?, now: Long): List<QuickAction> = buildList {
    add(QuickAction.PLAY); add(QuickAction.SOURCES)
    if (channelKnown) add(QuickAction.FAVORITE)
    if (channelKnown && nextProgramme != null && nextProgramme.startMs > now && nextProgramme.title.isNotBlank()) add(QuickAction.REMIND)
    if (channelKnown) add(QuickAction.RECORD)
    add(QuickAction.HIDE)
}

/** State of the channel the menu is about, as far as the rows need to show it. */
internal data class QuickMenuState(
    val label: String,
    val now: SwedishProgramme?,
    val next: SwedishProgramme?,
    val channelKnown: Boolean,
    val favorite: Boolean,
    val reminded: Boolean,
    val recording: Boolean,
)

/**
 * Hold OK on a channel: watch, pick another source, favourite, remind, record or hide, in one place.
 * Plain buttons in a dialog, no animation or blur, so it opens at once on a Chromecast.
 * [openingDownTime] is the held press: its own release must not press the first row.
 */
@Composable
internal fun ChannelQuickMenu(state: QuickMenuState, at: Long, openingDownTime: Long?,
    onAction: (QuickAction) -> Unit, onDismiss: () -> Unit) {
    val actions = quickActions(state.channelKnown, state.next, at)
    val first = remember { FocusRequester() }
    val time = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(windowFocused) { if (windowFocused) repeat(3) { if (first.requestSafely()) return@LaunchedEffect; withFrameNanos { } } }
        Box(Modifier.fillMaxSize().padding(24.mpx), contentAlignment = Alignment.Center) {
            Column(Modifier.width(720.mpx).sourcePickerOpeningGuard(openingDownTime)
                .background(Color(0xFF192E38), RoundedCornerShape(26.mpx)).padding(34.mpx)
                .testTag("channel-quick-menu"), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                TvText(state.label, size = 36, bold = true, lines = 1)
                state.now?.let { TvText(stringResource(R.string.mintv_quick_now, it.title), size = 20, color = MinTvMuted, lines = 1) }
                Spacer(Modifier.height(4.mpx))
                actions.forEachIndexed { index, action ->
                    val label = when (action) {
                        QuickAction.PLAY -> stringResource(R.string.mintv_quick_play)
                        QuickAction.SOURCES -> stringResource(R.string.mintv_quick_sources)
                        QuickAction.FAVORITE -> stringResource(if (state.favorite) R.string.mintv_quick_unfavorite else R.string.mintv_quick_favorite)
                        QuickAction.REMIND -> if (state.reminded) stringResource(R.string.mintv_quick_unremind)
                            else stringResource(R.string.mintv_quick_remind, state.next!!.title, time(state.next.startMs))
                        QuickAction.RECORD -> stringResource(if (state.recording) R.string.mintv_quick_stop_recording else R.string.mintv_quick_record)
                        QuickAction.HIDE -> stringResource(R.string.mintv_quick_hide)
                    }
                    QuickMenuRow(label, { onAction(action) },
                        Modifier.testTag(action.tag).then(if (index == 0) Modifier.focusRequester(first) else Modifier))
                }
                TvText(stringResource(R.string.mintv_source_back_hint), size = 18, color = MinTvMuted, lines = 1)
            }
        }
    }
}

@Composable
private fun QuickMenuRow(label: String, onClick: () -> Unit, modifier: Modifier) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 60.mpx),
        contentPadding = PaddingValues(horizontal = 22.mpx, vertical = 10.mpx),
        shape = ButtonDefaults.shape(RoundedCornerShape(14.mpx)),
        colors = ButtonDefaults.colors(containerColor = Color(0xFF203944), focusedContainerColor = Color(0xFF29454D)),
        border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(3.mpx, MinTvTeal))),
        scale = ButtonDefaults.scale(focusedScale = 1f)) {
        TvText(label, size = 22, lines = 1)
    }
}
