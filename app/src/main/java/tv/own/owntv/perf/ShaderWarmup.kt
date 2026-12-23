package tv.own.owntv.perf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import java.io.File
import tv.own.owntv.core.util.Perf

/**
 * Roadmap A2g part 2: the first frame of Home made Skia compile a shader program for each new kind
 * of draw (rounded rectangles filled and stroked, bitmaps, text, plain rectangles), about 190 ms on
 * the RenderThread right when the frame is due. Here the same kinds of draw go to a tiny offscreen
 * surface at the start of onCreate, so the one RenderThread compiles them while the main thread is
 * still building Home, and Home's frame finds them in the program cache.
 *
 * Only when there is no saved shader cache: a device keeps its cache between starts, so this runs
 * on the first start after an install or update (the cache lives in the code cache, which an update
 * clears), and on emulators, which never get to save one. Nothing is drawn on screen; the renderer
 * and its surface are released a few seconds later. Any failure is ignored: it is only a head start.
 */
object ShaderWarmup {
    private const val SIZE = 64
    private const val RELEASE_AFTER_MS = 3_000L
    /** HWUI's saved Skia and GL program caches, in the app's code cache. */
    private val CACHE_FILES = listOf("com.android.skia.shaders_cache", "com.android.opengl.shaders_cache")

    /** Whether a program cache was saved, so the programs load from it and need no warm-up. */
    fun cacheSaved(codeCacheDir: File): Boolean = CACHE_FILES.any { File(codeCacheDir, it).length() > 0L }

    fun startIfNeeded(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            if (cacheSaved(context.codeCacheDir)) return
            start()
        } catch (_: Throwable) { } // A head start only: the first frame compiles them as before.
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun start() {
        Perf.stamp("shader-warmup-start")
        val reader = ImageReader.newInstance(SIZE, SIZE, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        val node = RenderNode("shader-warmup").apply { setPosition(0, 0, SIZE, SIZE) }
        val canvas = node.beginRecording()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(32, 57, 68) }
        val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 32, 57, 68) }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.WHITE }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; color = Color.WHITE }
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        // The kinds of draw the trace showed in Home's first frame: FillRectOp, CircularRRectOp
        // (filled, translucent and stroked), TextureOp and AtlasTextOp.
        canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), fill)
        canvas.drawRoundRect(4f, 4f, 40f, 40f, 12f, 12f, fill)
        canvas.drawRoundRect(4f, 4f, 40f, 40f, 12f, 12f, glass)
        canvas.drawRoundRect(6f, 6f, 38f, 38f, 10f, 10f, stroke)
        canvas.drawBitmap(bitmap, null, android.graphics.RectF(8f, 8f, 24f, 24f), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawText("MinTV 12:34", 2f, 58f, text)
        node.endRecording()
        val renderer = HardwareRenderer().apply {
            setContentRoot(node)
            setSurface(reader.surface)
        }
        renderer.createRenderRequest().setFrameCommitCallback({ it.run() }) { Perf.stamp("shader-warmup-drawn") }.syncAndDraw()
        Handler(Looper.getMainLooper()).postDelayed({
            try { renderer.destroy(); reader.close(); bitmap.recycle() } catch (_: Throwable) { }
        }, RELEASE_AFTER_MS)
    }
}
