package tv.own.owntv.features.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.*
import coil3.compose.AsyncImage
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

internal val MinTvNavy = tv.own.owntv.ui.theme.StageSurfaces.Background
internal val MinTvTeal = tv.own.owntv.ui.theme.StageSurfaces.Cyan
internal val MinTvMuted = Color(0xFFA6B5CA) // Min TV screens are dark-only; same as the dark Stage palette
internal val MinTvPanel = tv.own.owntv.ui.theme.StageSurfaces.Panel
/** Min TV's surface states, named once (navy since the redesign): a chosen row/card, a focused one, and action buttons. */
internal val MinTvSelectedSurface = Color(0xFF1A2740) // navy family (redesign); was teal
internal val MinTvFocusedSurface = Color(0xFF1E2A3F)
internal val MinTvActionSelected = Color(0xFF203556)
internal val MinTvActionFocused = Color(0xFF26344C)
internal val MinTvLogoWell = Color(0xFF0D141E)
/** Redesign 2026-12-21: the one card surface on the dark page, and the same card focused (ring + this). */
internal val MinTvCard = Color(0xFF131B2A)
internal val MinTvCardFocused = Color(0xFF1E2A3F)

/**
 * Min TV's type scale in design pixels (1920×1080, see [mpx]). Nothing on a 10-foot screen is drawn
 * smaller than [Label]; TV Material's smallest body text (12 sp) is about 22 design pixels here.
 */
internal object TvType {
    /** Short tokens: LIVE, HD, section eyebrows, chip text. */
    const val Label = 18
    /** Secondary lines: times, "Next", sources, status. */
    const val Meta = 20
    const val Body = 22
    const val Title = 26
    const val Headline = 36
}

/** The one focus treatment on Min TV screens: the user's focus colour and ring width, a small lift, no shadow. */
internal val tvFocusColor: Color @Composable get() = tv.own.owntv.ui.theme.stageAccent.focus
internal val tvFocusWidth: androidx.compose.ui.unit.Dp @Composable get() = tv.own.owntv.ui.theme.LocalFocusBorderWidth.current
internal const val TvFocusScale = 1.02f

@Composable
internal fun TvText(value: String, modifier: Modifier = Modifier, size: Int = 22, color: Color = Color.White,
    lines: Int = 2, bold: Boolean = false, minLines: Int = 1) {
    Text(value, modifier = modifier, style = stageText(size, if (bold) 700 else 500), color = color,
        minLines = minLines, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/** Dark, inexpensive TV cards: focus changes outline/colour without relayout or new surfaces. */
@Composable
internal fun TvCard(onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit) {
    Button(onClick = onClick, modifier = modifier,
        contentPadding = PaddingValues(20.mpx),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(16.mpx)),
        colors = ButtonDefaults.colors(containerColor = if (selected) MinTvSelectedSurface else MinTvPanel,
            contentColor = Color.White, focusedContainerColor = MinTvFocusedSurface, focusedContentColor = Color.White),
        border = ButtonDefaults.border(border = Border(BorderStroke(1.mpx, if (selected) MinTvTeal else Color.Transparent)),
            focusedBorder = Border(BorderStroke(tvFocusWidth, tvFocusColor))),
        scale = ButtonDefaults.scale(focusedScale = TvFocusScale)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.mpx), content = content)
    }
}

@Composable
internal fun ChannelCard(name: String, logo: String?, detail: String?, onClick: () -> Unit,
    modifier: Modifier = Modifier, selected: Boolean = false, progress: Float? = null) {
    TvCard(onClick, modifier, selected) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
            Box(Modifier.size(68.mpx).background(MinTvLogoWell, RoundedCornerShape(12.mpx)), contentAlignment = Alignment.Center) {
                if (logo != null) AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(5.mpx))
                else TvText(name.take(2), size = 22, color = MinTvTeal, lines = 1, bold = true)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.mpx)) {
                TvText(name, size = 24, bold = true, lines = 2)
                detail?.let { TvText(it, size = TvType.Meta, color = MinTvMuted, lines = 1) }
            }
        }
        progress?.let { ProgrammeProgress(it) }
    }
}

@Composable
internal fun ProgrammeProgress(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.mpx).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(2.mpx))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(MinTvTeal, RoundedCornerShape(2.mpx)))
    }
}

/** Readable table/disclosure rows can receive D-pad focus and scroll into view without fake actions. */
@Composable
internal fun FocusPanel(highlighted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(if (highlighted) MinTvSelectedSurface else MinTvPanel, RoundedCornerShape(12.mpx))
        .onFocusChanged { focused = it.isFocused }.border(if (focused) tvFocusWidth else 1.mpx, if (focused) tvFocusColor else Color.Transparent,
            RoundedCornerShape(12.mpx)).focusable().padding(14.mpx), content = content)
}

/**
 * The one empty / error / offline state on Min TV screens: one sentence on why, optional quieter
 * lines (when the data is from, what failed) and at most one focusable action. Cached content stays
 * on screen elsewhere; this panel never replaces it. See docs/design/riktlinjer.md, "Tillstånd".
 */
@Composable
internal fun TvStatePanel(message: String, modifier: Modifier = Modifier, details: List<String> = emptyList(),
    actionLabel: String? = null, onAction: (() -> Unit)? = null, actionModifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().background(MinTvPanel, RoundedCornerShape(16.mpx)).padding(22.mpx),
        horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(12.mpx)) {
        TvText(message, size = 25, lines = 3)
        details.forEach { TvText(it, color = MinTvMuted, size = TvType.Meta, lines = 2) }
        if (actionLabel != null && onAction != null) HomeButton(actionLabel, onAction, actionModifier)
        footer()
    }
}
