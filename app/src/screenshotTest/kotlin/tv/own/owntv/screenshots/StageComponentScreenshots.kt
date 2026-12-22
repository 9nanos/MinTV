package tv.own.owntv.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPlaceholderRows
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.StageTile
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/*
 * D5: shared Stage components. Focus is drawn only where the component has a switch for it
 * (StageTile's focusedLook): a preview is one static frame, so a focus request never lands.
 */

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Composable
fun StatePanelScreenshot() = StatePanels()

@PreviewTest
@Preview(name = "dark-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StatePanelAmberScreenshot() = StatePanels(AccentColor.AMBER)

@Composable
private fun StatePanels(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    StatePanel(title = "Inga favoriter än", body = "Håll OK på en kanal för att lägga till den här.")
    StatePanel(
        title = "Kunde inte hämta guiden",
        kind = StateKind.ERROR,
        body = "Exempelkällan svarade inte inom 30 sekunder.",
        meta = "Sparad guide från i går 21:40 visas tills vidare.",
        action = StateAction("Försök igen", onClick = {}, icon = OwnTVIcon.REFRESH),
        secondaryAction = StateAction("Källor", onClick = {}),
    )
    StatePanel(
        title = "Ingen anslutning",
        kind = StateKind.OFFLINE,
        meta = "Senast uppdaterad 08:00.",
        action = StateAction("Försök igen", onClick = {}),
    )
}

/** Loading: static placeholders in the size of the rows that are coming, nothing animates. */
@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Composable
fun PlaceholderRowsScreenshot() = Shot(width = 900.mpx) {
    OwnTVPlaceholderRows(count = 4, rowHeight = 88.mpx, gap = 12.mpx)
}

@PreviewTest
@Preview(name = "idle", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StageButtonScreenshot() = StageButtons()

@PreviewTest
@Preview(name = "idle-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StageButtonAmberScreenshot() = StageButtons(AccentColor.AMBER)

@Composable
private fun StageButtons(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
        StageButton("Spela", onClick = {}, icon = OwnTVIcon.PLAY, iconFilled = true)
        StageButton("Påminn mig", onClick = {}, icon = OwnTVIcon.BELL, tinted = true)
        StageButton("Fler avsnitt", onClick = {}, trailing = "12")
        StageButton(null, onClick = {}, icon = OwnTVIcon.INFO, round = true)
    }
}

@PreviewTest
@Preview(name = "idle-and-focused", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Composable
fun StageTileScreenshot() = StageTiles()

@PreviewTest
@Preview(name = "amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StageTileAmberScreenshot() = StageTiles(AccentColor.AMBER)

@Composable
private fun StageTiles(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.mpx)) {
        TileSample("Exempelkälla A", "120 kanaler · uppdaterad 08:00", focusedLook = false)
        TileSample("Exempelkälla B", "48 kanaler · uppdaterad i går", focusedLook = true)
    }
}

@Composable
private fun TileSample(title: String, detail: String, focusedLook: Boolean) {
    StageTile(Modifier.width(420.mpx), focusedLook = focusedLook) {
        Column {
            Text(title, style = stageText(24, 700), color = StageColors.Text)
            Text(detail, style = stageText(20, 500), color = StageColors.Muted, modifier = Modifier.padding(top = 6.mpx))
        }
    }
}

/** Regular, compact, with a line under the title, part watched and watched. Idle: focus needs an interaction test. */
@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Composable
fun StagePosterScreenshot() = StagePosters()

@PreviewTest
@Preview(name = "dark-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StagePosterAmberScreenshot() = StagePosters(AccentColor.AMBER)

@Composable
private fun StagePosters(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    Row(horizontalArrangement = Arrangement.spacedBy(28.mpx)) {
        StagePoster("Påhittad film", {}, 200.mpx, 300.mpx, rating = "7.4") { Artwork(Color(0xFF2C4A6B)) }
        StagePoster("Kompakt exempel", {}, 160.mpx, 240.mpx, rating = "6.9", compact = true) { Artwork(Color(0xFF5B3A6E)) }
        StagePoster("Exempelserien", {}, 200.mpx, 300.mpx, line = "Serie") { Artwork(Color(0xFF3E5E3A)) }
        StagePoster("Halvvägs", {}, 200.mpx, 300.mpx, progress = 0.45f) { Artwork(Color(0xFF6B4A2C)) }
        StagePoster("Redan sedd", {}, 200.mpx, 300.mpx, watched = true) { Artwork(Color(0xFF2C5F66)) }
    }
}

/** Made-up artwork: a plain gradient, no image. */
@Composable
private fun Artwork(top: Color) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, Color(0xFF0B111B)))))
}
