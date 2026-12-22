package tv.own.owntv.ui.components

import android.util.LruCache
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil

/**
 * [OwnTVIcon] for the icons in Home's first frame (roadmap A2g): the same drawing, made once on the CPU into
 * a bitmap of the icon's exact pixel size and then drawn as an image.
 *
 * Drawn as a vector, every icon is a path, and Skia needs path shader programs for it (an atlas of path
 * coverage: `DrawAtlasPath`, stencilled with `PathStencilCover`). A cold start on a new install compiles each
 * program the first frame uses, so a few small icons cost about 130 ms of RenderThread. As images they use
 * the texture program the logos and posters already need. Same layout as [OwnTVIcon] (a Spacer of
 * [modifier]'s size); a new tint, size or style makes a new bitmap.
 */
@Composable
internal fun OwnTVIconRaster(icon: OwnTVIcon, tint: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Spacer(modifier.drawWithCache {
        val image = rasterOwnTVIcon(icon, tint, filled, size, this, layoutDirection)
        onDrawBehind { if (image != null) drawImage(image) else drawOwnTVIcon(icon, tint, filled) }
    })
}

private data class OwnTVIconRasterKey(val icon: OwnTVIcon, val tint: Color, val filled: Boolean, val width: Int, val height: Int)

/** A few dozen small bitmaps at most: one per icon, size and tint that has been on screen. */
private val rasterCache = LruCache<OwnTVIconRasterKey, ImageBitmap>(48)

/** Larger than an icon: drawn as a vector instead (a bitmap would cost more memory than it saves). */
private const val MAX_RASTER_SIDE = 256

private fun rasterOwnTVIcon(icon: OwnTVIcon, tint: Color, filled: Boolean, size: Size, density: Density,
    layoutDirection: LayoutDirection): ImageBitmap? {
    val width = ceil(size.width).toInt()
    val height = ceil(size.height).toInt()
    if (width <= 0 || height <= 0 || width > MAX_RASTER_SIDE || height > MAX_RASTER_SIDE) return null
    val key = OwnTVIconRasterKey(icon, tint, filled, width, height)
    rasterCache.get(key)?.let { return it }
    val image = ImageBitmap(width, height, ImageBitmapConfig.Argb8888)
    CanvasDrawScope().draw(density, layoutDirection, Canvas(image), size) { drawOwnTVIcon(icon, tint, filled) }
    image.asAndroidBitmap().prepareToDraw()
    rasterCache.put(key, image)
    return image
}
