package tv.own.owntv.ui.stage

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/**
 * TMDB title art (a film's or show's logo). In dark it is drawn as it is. On the light page white
 * lettering would vanish, so each logo is looked at once when it loads: if it sits on a transparent
 * background, its white and near-white pixels are redrawn in the text colour and coloured parts keep their
 * colour (INSIDIOUS' red letters stay red); art with its own solid background is left as it is (Bambi).
 * [onFailed] lets the caller fall back to the text title.
 */
@Composable
fun StageTitleArt(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.CenterStart,
    onFailed: () -> Unit,
) {
    val light = LocalStagePalette.current.isLight
    val ink = StageColors.Text.toArgb()
    var inked by remember(url, light) { mutableStateOf(if (light) LightArt.cache.get(url) else null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Pixels can only be read from a software bitmap, so light asks for one; dark keeps the default.
    val model = remember(url, light) {
        if (light) ImageRequest.Builder(context).data(url).allowHardware(false).build() else url
    }
    val shown = inked
    if (shown != null) {
        Image(shown, contentDescription, modifier, alignment = alignment, contentScale = ContentScale.Fit)
        return
    }
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alignment = alignment,
        onState = { state ->
            when (state) {
                is AsyncImagePainter.State.Error -> onFailed()
                is AsyncImagePainter.State.Success -> if (light) {
                    val source = state.result.image.toBitmap()
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { LightArt.inkOnClear(source, ink) }
                        if (result != null) {
                            LightArt.cache.put(url, result)
                            inked = result
                        }
                    }
                }
                else -> Unit
            }
        },
        modifier = modifier,
    )
}

private object LightArt {
    /**
     * Per logo URL, so a logo is not redrawn every time it comes back. Bounded by bytes: the app stays on
     * for hours and every title browsed in the light theme added a full ARGB copy of its logo, which
     * never left memory on a 2 GB device (long-run stability; docs/performance/chromecast-budget.md).
     */
    val cache = object : android.util.LruCache<String, ImageBitmap>(TITLE_ART_CACHE_KIB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = argbKib(value.width, value.height)
    }

    /**
     * Null when the art has its own background (under a quarter of it transparent) or nothing to change;
     * otherwise a copy with every light pixel (luma ≥ 0.6, low colour) in [ink], its alpha kept, so
     * anti-aliased edges stay smooth.
     */
    fun inkOnClear(source: Bitmap, ink: Int): ImageBitmap? {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return null
        val px = IntArray(w * h)
        source.getPixels(px, 0, w, 0, 0, w, h)
        val clear = px.count { (it ushr 24) < 26 }
        if (clear < px.size / 4) return null
        val inkRgb = ink and 0xFFFFFF
        var changed = 0
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a < 8) continue
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 255.0
            if (luma >= 0.6 && chroma < 0.25) {
                px[i] = (a shl 24) or inkRgb
                changed++
            }
        }
        if (changed == 0) return null
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** At most this many KiB of recoloured title art stay in memory (a few dozen logos). */
internal const val TITLE_ART_CACHE_KIB = 8 * 1024

/** What an ARGB_8888 bitmap of [width] × [height] costs, in KiB, at least 1 so every entry counts. */
internal fun argbKib(width: Int, height: Int): Int =
    ((width.toLong() * height * 4 + 1023) / 1024).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
