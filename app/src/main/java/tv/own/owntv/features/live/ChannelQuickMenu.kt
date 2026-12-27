package tv.own.owntv.features.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.source.sourcePickerOpeningGuard
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupOption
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
 * The Stage popup and its option rows (the design system's), no animation, so it opens at once on a
 * Chromecast. [openingDownTime] is the held press: its own release must not press the first row.
 */
@Composable
internal fun ChannelQuickMenu(state: QuickMenuState, at: Long, openingDownTime: Long?,
    onAction: (QuickAction) -> Unit, onDismiss: () -> Unit) {
    val actions = quickActions(state.channelKnown, state.next, at)
    val first = remember { FocusRequester() }
    val time = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    // Heading drawn here, not by StagePopup: the channel name in Title (26), "Now" one muted Meta line.
    StagePopup(onDismiss = onDismiss, title = null, width = 720.mpx,
        modifier = Modifier.sourcePickerOpeningGuard(openingDownTime).testTag("channel-quick-menu")) {
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(windowFocused) { if (windowFocused) repeat(3) { if (first.requestSafely()) return@LaunchedEffect; withFrameNanos { } } }
        Text(state.label, style = stageText(TvType.Title, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        state.now?.let {
            Text(stringResource(R.string.mintv_quick_now, it.title), style = stageText(TvType.Meta, 500), color = StageColors.Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.mpx))
        }
        Spacer(Modifier.height(18.mpx))
        Column(verticalArrangement = Arrangement.spacedBy(6.mpx)) {
            actions.forEachIndexed { index, action ->
                // The dangerous choice sits apart from the ordinary ones.
                if (action == QuickAction.HIDE) Spacer(Modifier.height(12.mpx))
                val label = when (action) {
                    QuickAction.PLAY -> stringResource(R.string.mintv_quick_play)
                    QuickAction.SOURCES -> stringResource(R.string.mintv_quick_sources)
                    QuickAction.FAVORITE -> stringResource(if (state.favorite) R.string.mintv_quick_unfavorite else R.string.mintv_quick_favorite)
                    QuickAction.REMIND -> if (state.reminded) stringResource(R.string.mintv_quick_unremind)
                        else stringResource(R.string.mintv_quick_remind, state.next!!.title, time(state.next.startMs))
                    QuickAction.RECORD -> stringResource(if (state.recording) R.string.mintv_quick_stop_recording else R.string.mintv_quick_record)
                    QuickAction.HIDE -> stringResource(R.string.mintv_quick_hide)
                }
                StagePopupOption(label, { onAction(action) }, danger = action == QuickAction.HIDE,
                    modifier = Modifier.testTag(action.tag).then(if (index == 0) Modifier.focusRequester(first) else Modifier))
            }
        }
    }
}
