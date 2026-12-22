package tv.own.owntv.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageTile
import tv.own.owntv.ui.theme.OwnTVTheme
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/*
 * D5 part 1: reference images of small shared Stage components (docs/testing/screenshots.md).
 *
 * The device is the TV's 1920×1080 at the default 90% UI zoom (1.8 px per dp, so one design pixel is one
 * image pixel); each image is the component's own size. Dark theme, teal accent, as the app starts.
 * Every text here is made up: the repository is public, so no real channel, provider or person goes into
 * an image.
 */
private const val TV = "spec:width=1920px,height=1080px,dpi=288"
private const val TV_MODE = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_YES

@PreviewTest
@Preview(name = "error", device = TV, uiMode = TV_MODE)
@Composable
fun StatePanelErrorScreenshot() = Shot {
    StatePanel(
        title = "Kunde inte hämta guiden",
        kind = StateKind.ERROR,
        body = "Exempelkällan svarade inte inom 30 sekunder.",
        meta = "Sparad guide från i går 21:40 visas tills vidare.",
        action = StateAction("Försök igen", onClick = {}, icon = OwnTVIcon.REFRESH),
        secondaryAction = StateAction("Källor", onClick = {}),
    )
}

/**
 * Idle only: a preview is one static frame, so a focus request never lands, and StageButton has no
 * "drawn as focused" switch. The focused button waits for an interaction test (D5 part 2).
 */
@PreviewTest
@Preview(name = "idle", device = TV, uiMode = TV_MODE)
@Composable
fun StageButtonScreenshot() = Shot {
    Row(horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
        StageButton("Spela", onClick = {}, icon = OwnTVIcon.PLAY, iconFilled = true)
        StageButton("Påminn mig", onClick = {}, icon = OwnTVIcon.BELL, tinted = true)
        StageButton("Fler avsnitt", onClick = {}, trailing = "12")
        StageButton(null, onClick = {}, icon = OwnTVIcon.INFO, round = true)
    }
}

@PreviewTest
@Preview(name = "idle-and-focused", device = TV, uiMode = TV_MODE)
@Composable
fun StageTileScreenshot() = Shot {
    Row(horizontalArrangement = Arrangement.spacedBy(32.mpx)) {
        TileSample("Exempelkälla A", "120 kanaler · uppdaterad 08:00", focusedLook = false)
        TileSample("Exempelkälla B", "48 kanaler · uppdaterad i går", focusedLook = true)
    }
}

/** The theme the app starts in, on the dark page colour, with room for rings and lifts past the bounds. */
@Composable
private fun Shot(content: @Composable () -> Unit) {
    OwnTVTheme(themeMode = ThemeMode.DARK, accent = AccentColor.TEAL, systemInDarkTheme = true) {
        Box(Modifier.background(StagePalette.Dark.page).padding(40.mpx)) { content() }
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
