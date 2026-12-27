package tv.own.owntv.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.SettingsPanelState
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.StageSettingsHeading
import tv.own.owntv.features.settings.StageSettingsNote
import tv.own.owntv.features.settings.StageSettingsPage
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.OwnTVTheme
import tv.own.owntv.ui.theme.StagePalette

/*
 * D5: a whole Settings page at the TV's full 1920×1080 (and 1280×720): the path and search band, a
 * heading, every kind of value a row can carry (switch, choice, opens, stepper, segmented, saved, action),
 * a disabled row, a note, and the help panel on the right. Long Swedish titles and descriptions show where
 * a row cuts its text. Every name is made up.
 */

private const val TV720 = "spec:width=1280px,height=720px,dpi=192"

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Preview(name = "dark-720p", device = TV720, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun SettingsPageScreenshot() = SettingsPage()

@PreviewTest
@Preview(name = "dark-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun SettingsPageAmberScreenshot() = SettingsPage(AccentColor.AMBER)

@Composable
private fun SettingsPage(accent: AccentColor = AccentColor.TEAL) {
    val dark = isSystemInDarkTheme()
    OwnTVTheme(themeMode = ThemeMode.SYSTEM, accent = accent, systemInDarkTheme = dark) {
        val panel = remember {
            SettingsPanelState().apply {
                help = SettingHelp(
                    title = "Starta på",
                    text = "Vilken flik appen öppnar när den startar. Hem visar det du tittade på senast och dina kanaler.",
                    choices = listOf("Hem", "TV", "Senaste kanalen"),
                    chosen = 0,
                    recommended = 0,
                )
            }
        }
        Box(Modifier.fillMaxSize().background(if (dark) StagePalette.Dark.page else StagePalette.Light.page)) {
            StageSettingsPage(
                group = "Allmänt",
                count = "8 inställningar",
                searchQuery = "",
                onSearchQuery = {},
                scroll = rememberScrollState(),
                panel = panel,
            ) {
                StageSettingsHeading("Start", 3, first = true)
                StageSettingRow(OwnTVIcon.HOME, "Starta på", "Fliken som öppnas när appen startar", SettingValue.Choice("Hem"), {})
                StageSettingRow(OwnTVIcon.PLAY, "Spela senaste kanalen direkt", "Startar uppspelningen utan att visa Hem först, även efter en omstart av tv:n", SettingValue.Switch(true), {}, pinned = true)
                StageSettingRow(OwnTVIcon.ZOOM, "Textstorlek", null, SettingValue.Stepper("110 %"), {})
                StageSettingsHeading("Utseende", 4)
                StageSettingRow(OwnTVIcon.THEME, "Tema", null, SettingValue.Segmented(listOf("Mörkt", "Ljust", "System"), 2), {})
                StageSettingRow(OwnTVIcon.PALETTE, "Accentfärg", "Färgen på fokus och valda saker", SettingValue.Opens("Turkos"), {})
                StageSettingRow(OwnTVIcon.HISTORY, "Sparade sökningar", null, SettingValue.Saved("19 sparade", true), {})
                StageSettingRow(OwnTVIcon.SETTINGS, "Återställ utseendet", null, SettingValue.Action("Återställ"), {})
                StageSettingRow(OwnTVIcon.EPG, "Guidens tidszon", "Kräver en guide från Exempelkälla A", SettingValue.Choice("Automatisk"), {}, enabled = false)
                StageSettingsNote("Ändringar sparas direkt", "Inget behöver bekräftas; Tillbaka går ur sidan.")
            }
        }
    }
}
