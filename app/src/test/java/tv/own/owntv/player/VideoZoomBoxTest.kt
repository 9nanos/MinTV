package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** The zoom/aspect box math shared by the mpv and ExoPlayer surfaces. */
class VideoZoomBoxTest {

    private fun assertBox(expectedW: Float, expectedH: Float, box: Pair<Float, Float>) {
        assertEquals(expectedW, box.first, 0.01f)
        assertEquals(expectedH, box.second, 0.01f)
    }

    @Test
    fun `16-9 video on a 16-9 screen fills it exactly`() {
        assertBox(1920f, 1080f, zoomFitBox(1920f, 1080f, 16f / 9f))
    }

    @Test
    fun `4-3 video is pillarboxed to full height`() {
        assertBox(1440f, 1080f, zoomFitBox(1920f, 1080f, 4f / 3f))
    }

    @Test
    fun `cinemascope video is letterboxed to full width`() {
        assertBox(1920f, 1920f / 2.39f, zoomFitBox(1920f, 1080f, 2.39f))
    }

    @Test
    fun `fit never exceeds the container`() {
        for (aspect in listOf(0.5f, 1f, 4f / 3f, 16f / 9f, 20f / 9f, 3f)) {
            val (w, h) = zoomFitBox(1280f, 720f, aspect)
            assert(w <= 1280.01f && h <= 720.01f) { "aspect $aspect gave $w x $h" }
            assertEquals(aspect, w / h, 0.001f)
        }
    }

    @Test
    fun `fill overflows the fit box by 20 percent on both axes`() {
        assertBox(1920f * 1.2f, 1080f * 1.2f, zoomFillBox(1920f, 1080f, 16f / 9f))
        assertBox(1440f * 1.2f, 1080f * 1.2f, zoomFillBox(1920f, 1080f, 4f / 3f))
    }

    @Test
    fun `forced aspects keep their ratio inside the screen`() {
        for (mode in listOf(ZoomMode.FORCE_4_3, ZoomMode.FORCE_16_9, ZoomMode.FORCE_20_9)) {
            val aspect = mode.forcedAspect!!
            val (w, h) = zoomFitBox(1920f, 1080f, aspect)
            assertEquals(aspect, w / h, 0.001f)
        }
    }
}
