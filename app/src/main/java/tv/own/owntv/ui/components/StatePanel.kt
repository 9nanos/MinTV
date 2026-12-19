package tv.own.owntv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.features.home.TvType
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Why a screen has nothing to show. Decides only the mark beside the title and its colour. */
enum class StateKind { EMPTY, ERROR, OFFLINE }

/** A button on a [StatePanel]: what it says, its glyph, and what it does. */
data class StateAction(val text: String, val onClick: () -> Unit, val icon: OwnTVIcon? = null)

/**
 * The one empty, error and offline panel (docs/design/riktlinjer.md, "Tillstånd"; roadmap E1): a title,
 * at most one sentence about the cause, an optional meta line (when cached content was saved, what comes next), and up to two
 * focusable actions. The type follows the scale (title 26, body 22, meta 20, buttons 20), nothing animates,
 * and the buttons are plain [StageButton]s, so focus follows the user's accent and ring width.
 *
 * [actionFocus] is put on the first action, for screens that hand focus into the panel the way they would
 * into their first item.
 */
@Composable
fun StatePanel(
    title: String,
    modifier: Modifier = Modifier,
    kind: StateKind = StateKind.EMPTY,
    body: String? = null,
    meta: String? = null,
    action: StateAction? = null,
    secondaryAction: StateAction? = null,
    actionFocus: FocusRequester? = null,
    centered: Boolean = false,
) {
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    Column(modifier.widthIn(max = StatePanelDefaults.MaxWidthMpx.mpx), horizontalAlignment = align) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.mpx)) {
            stateMark(kind)?.let { (icon, tint) -> OwnTVIcon(icon, tint = tint, modifier = Modifier.size(StatePanelDefaults.TitleSize.mpx)) }
            Text(
                title,
                style = stageText(StatePanelDefaults.TitleSize, 700),
                color = StageColors.Text,
                textAlign = textAlign,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (body != null) {
            Text(
                body,
                style = stageText(StatePanelDefaults.BodySize, 500),
                color = StageColors.Muted,
                textAlign = textAlign,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.mpx),
            )
        }
        if (meta != null) {
            Text(
                meta,
                style = stageText(StatePanelDefaults.MetaSize, 500),
                color = StageColors.Muted,
                textAlign = textAlign,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.mpx),
            )
        }
        if (action != null || secondaryAction != null) {
            Spacer(Modifier.height(24.mpx))
            Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                action?.let {
                    StageButton(
                        it.text, onClick = it.onClick, icon = it.icon,
                        height = 56.mpx, textSize = StatePanelDefaults.ButtonSize,
                        modifier = if (actionFocus != null) Modifier.focusRequester(actionFocus) else Modifier,
                    )
                }
                secondaryAction?.let {
                    StageButton(it.text, onClick = it.onClick, icon = it.icon, height = 56.mpx, textSize = StatePanelDefaults.ButtonSize)
                }
            }
        }
    }
}

/** Error and offline carry a mark so they don't read as "nothing here yet"; empty stays quiet. */
@Composable
private fun stateMark(kind: StateKind): Pair<OwnTVIcon, Color>? = when (kind) {
    StateKind.EMPTY -> null
    StateKind.ERROR -> OwnTVIcon.WARNING to StageColors.Danger
    StateKind.OFFLINE -> OwnTVIcon.NETWORK to StageColors.Warn
}

/** Sizes in mpx, from the type scale (TvType). Kept here so a test can hold them to the scale. */
object StatePanelDefaults {
    const val TitleSize = TvType.Title
    const val BodySize = TvType.Body
    const val MetaSize = TvType.Meta
    const val ButtonSize = TvType.Meta
    const val MaxWidthMpx = 900
}
