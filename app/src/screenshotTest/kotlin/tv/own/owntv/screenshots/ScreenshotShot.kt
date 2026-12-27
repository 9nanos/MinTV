package tv.own.owntv.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import java.time.LocalDateTime
import java.time.ZoneId
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.ui.theme.OwnTVTheme
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx

/*
 * Shared set-up of the D5 screenshot previews (docs/testing/screenshots.md).
 *
 * The device is the TV's 1920×1080 at density 1.8 (288 dpi, the default 90% UI zoom), so one design pixel is
 * one image pixel; each image is the component's own size. The theme follows the preview's night mode, as
 * the app's System theme does. Every text and name is made up: the repository is public.
 */
internal const val TV = "spec:width=1920px,height=1080px,dpi=288"
internal const val DARK = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_YES
internal const val LIGHT = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_NO
internal const val SV = "sv"
/** The 130% font scale, for rows whose text has to fit. */
internal const val LARGE_FONT = 1.3f

/** The app's theme (teal unless [accent] says otherwise) on the page colour, with room for rings past the bounds. */
@Composable
internal fun Shot(accent: AccentColor = AccentColor.TEAL, width: Dp? = null, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    OwnTVTheme(themeMode = ThemeMode.SYSTEM, accent = accent, systemInDarkTheme = dark) {
        Box(Modifier.background(if (dark) StagePalette.Dark.page else StagePalette.Light.page).padding(40.mpx)) {
            Column(
                if (width != null) Modifier.width(width) else Modifier,
                verticalArrangement = Arrangement.spacedBy(24.mpx),
            ) { content() }
        }
    }
}

/** A wall-clock time in [zone]; the components format in that zone, so the image does not follow the machine's. */
internal fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0, zone: ZoneId = ZoneId.systemDefault()): Long =
    LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
