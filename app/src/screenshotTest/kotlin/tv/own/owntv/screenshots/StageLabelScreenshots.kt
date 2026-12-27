package tv.own.owntv.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.ui.stage.PlaylistMark
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageGroupItem
import tv.own.owntv.ui.stage.StageGroupLabel
import tv.own.owntv.ui.stage.StageLiveBadge
import tv.own.owntv.ui.stage.StageMenu
import tv.own.owntv.ui.stage.StageMenuChoice
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.stage.StagePlaylistMark
import tv.own.owntv.ui.stage.StageSheetItem
import tv.own.owntv.ui.stage.StageSpecChip
import tv.own.owntv.ui.stage.StageTab
import tv.own.owntv.ui.stage.StageTag
import tv.own.owntv.ui.theme.mpx

/*
 * D5: the small labels E12c lifted to 18 px (TvType.Label) — tags, playlist marks, the live badge, stream
 * chips, tab counts — and the menus they sit in. A plate that grows past its text, or a menu row whose value
 * no longer fits, shows here first. Every name is made up.
 */

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun StageLabelsScreenshot() = Shot(width = 1100.mpx) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
        StageTag("HD")
        StageTag("4K")
        StageTag("I bruk", tint = tv.own.owntv.ui.theme.StageColors.Ok)
        StagePlaylistMark(PlaylistMark("EXEM", 0xFF7FD1C7))
        StagePlaylistMark(PlaylistMark("B", 0xFFE7B35A))
        StageLiveBadge("LIVE")
        StageSpecChip("FHD")
        StageSpecChip("50 FPS")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
        StageTab("Kanaler", "1 240", selected = true, onClick = {})
        StageTab("Favoriter", "12", selected = false, onClick = {})
        StageTab("Historik", "3", selected = false, onClick = {})
    }
}

@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun StageMenuScreenshot() = StageMenus()

@PreviewTest
@Preview(name = "dark-amber", device = TV, uiMode = DARK, locale = SV)
@Composable
fun StageMenuAmberScreenshot() = StageMenus(AccentColor.AMBER)

@Composable
private fun StageMenus(accent: AccentColor = AccentColor.TEAL) = Shot(accent) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.mpx)) {
        StageMenu(Modifier.width(520.mpx)) {
            StageMenuHeader("Exempelkanal 1", "Nu: Kvällsnytt (exempel)")
            StageGroupLabel("Bild och ljud")
            StageMenuItem("Ljudspår", {}, icon = OwnTVIcon.AUDIO, value = "Svenska")
            StageMenuItem("Undertexter", {}, icon = OwnTVIcon.SUBTITLE, value = "Av")
            StageMenuItem("Källa", {}, leading = { StagePlaylistMark(PlaylistMark("EXEM", 0xFF7FD1C7)) }, value = "Exempelkälla A")
            StageGroupLabel("Visning")
            StageMenuChoice(listOf("Auto", "16:9", "Fyll"), selected = 0, onSelect = {})
            StageMenuItem("Inte tillgängligt", {}, enabled = false)
        }
        StageMenu(Modifier.width(520.mpx)) {
            StageGroupLabel("Kategorier", sheet = true)
            StageSheetItem("Alla kanaler", {}, icon = OwnTVIcon.LIVE_TV, count = "1 240", selected = true)
            StageSheetItem("Favoriter", {}, icon = OwnTVIcon.STAR, count = "12")
            StageSheetItem(
                "Exempelkategori med ett riktigt långt namn som bryts", {}, count = "87", maxLines = 2,
                tags = { StageTag("HD") },
            )
            StageGroupItem("Inställningar", OwnTVIcon.SETTINGS, {}, value = "3 ändrade")
            StageGroupItem("Varning", OwnTVIcon.SETTINGS, {}, value = "Kontrollera", warn = true)
        }
    }
}
