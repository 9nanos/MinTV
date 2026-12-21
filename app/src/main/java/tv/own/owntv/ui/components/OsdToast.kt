package tv.own.owntv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.features.home.TvType
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * A short note over the picture ("Bytte till reservström", "Hoppade över introt"): meta size, one line, never
 * focusable, nothing animated. Each caller decides how long it shows. One look for every such note, so two
 * features never draw their own slightly different plates.
 */
@Composable
fun OsdToast(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = stageText(TvType.Meta, 600),
        // Over video in both themes: white on near-black, not the page palette (which is light in light mode).
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(OsdPlate, RoundedCornerShape(StageRadii.Plate))
            .padding(horizontal = 16.mpx, vertical = 8.mpx),
    )
}

/** 80 % black: readable over a bright picture without hiding it. No token: it belongs to video, not to a theme. */
private val OsdPlate = Color(0xCC000000)
