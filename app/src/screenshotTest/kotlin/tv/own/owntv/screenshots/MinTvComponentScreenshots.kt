package tv.own.owntv.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.features.home.ChannelCard
import tv.own.owntv.features.home.DashboardAction
import tv.own.owntv.features.home.MinTvMuted
import tv.own.owntv.features.home.TvCard
import tv.own.owntv.features.home.TvStatePanel
import tv.own.owntv.features.home.TvText
import tv.own.owntv.features.home.TvType
import tv.own.owntv.features.live.ChannelQuality
import tv.own.owntv.features.live.SwedishChannelRow
import tv.own.owntv.features.live.SwedishProgramme
import tv.own.owntv.features.live.SwedishRowInfo
import tv.own.owntv.ui.theme.mpx

/*
 * D5: Min TV's own components (Hem, TV). These screens are dark-only, so there is no light variant; the
 * idle and selected looks are drawn, focus is not (TV Material's focus state needs an interaction test).
 */

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Composable
fun TvStatePanelScreenshot() = Shot(width = 900.mpx) {
    TvStatePanel("Inga matcher i guiden i dag.", details = listOf("Guiden uppdaterades 08:00."))
    TvStatePanel(
        "Kunde inte hämta tablån från Exempelkällan.",
        details = listOf("Sparad tablå från i går visas.", "Nästa försök om 5 minuter."),
        actionLabel = "Försök igen", onAction = {},
    )
}

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun TvCardScreenshot() = Shot(width = 1240.mpx) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
        TvCard({}, Modifier.width(380.mpx)) {
            TvText("Vilande kort", size = 24, bold = true)
            TvText("Påhittad rad om innehållet", size = TvType.Meta, color = MinTvMuted)
        }
        TvCard({}, Modifier.width(380.mpx), selected = true) {
            TvText("Valt kort", size = 24, bold = true)
            TvText("Påhittad rad om innehållet", size = TvType.Meta, color = MinTvMuted)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
        ChannelCard("Exempelkanal 1", null, "Nu: Kvällsnytt (exempel)", {}, Modifier.width(380.mpx), progress = 0.4f)
        ChannelCard("Exempelkanal 2", null, "Nu: Väder", {}, Modifier.width(380.mpx), selected = true, progress = 0.8f)
        ChannelCard("Exempelkanal 3 med ett långt namn", null, null, {}, Modifier.width(380.mpx))
    }
}

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun DashboardActionScreenshot() = DashboardActions()

@PreviewTest
@Preview(name = "dark-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun DashboardActionAmberScreenshot() = DashboardActions(AccentColor.AMBER)

@Composable
private fun DashboardActions(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
        DashboardAction("Spela upp", {}, primary = true)
        DashboardAction("Alla kanaler", {})
        DashboardAction("Kompakt", {}, compact = true)
        DashboardAction("Hoppa över", {}, quiet = true)
    }
}

/** With a guide and HD, without a guide, and the selected row. */
@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun SwedishChannelRowScreenshot() = Shot(width = 820.mpx) {
    val now = at(2026, 3, 6, 20, 30)
    val guide = SwedishRowInfo(
        logo = null,
        now = SwedishProgramme(1, "Kvällsnytt (exempel)", at(2026, 3, 6, 20, 0), at(2026, 3, 6, 21, 0)),
        next = SwedishProgramme(2, "Dokumentär: Fjällen", at(2026, 3, 6, 21, 0), at(2026, 3, 6, 22, 0)),
    )
    SwedishChannelRow("Exempelkanal 1", ChannelQuality.HD, guide, now, selected = false, onPlay = {})
    SwedishChannelRow("Exempelkanal 2", ChannelQuality.UNKNOWN, null, now, selected = false, onPlay = {})
    SwedishChannelRow("Exempelkanal 3", ChannelQuality.FHD, guide, now, selected = true, onPlay = {})
}
