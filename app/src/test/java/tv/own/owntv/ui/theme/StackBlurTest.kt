package tv.own.owntv.ui.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StackBlurTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 0xFF) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun red(p: Int) = p ushr 16 and 0xFF
    private fun green(p: Int) = p ushr 8 and 0xFF
    private fun blue(p: Int) = p and 0xFF

    /** Straightforward clamped-edge box blur, three H+V passes: what the sliding window must equal. */
    private fun reference(input: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val r = radius.coerceIn(1, 60)
        val denom = 2 * r + 1
        var a = input.copyOf()
        repeat(3) {
            val b = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var rs = 0; var gs = 0; var bs = 0
                for (i in -r..r) {
                    val p = a[y * w + (x + i).coerceIn(0, w - 1)]
                    rs += red(p); gs += green(p); bs += blue(p)
                }
                b[y * w + x] = argb(rs / denom, gs / denom, bs / denom)
            }
            val c = IntArray(w * h)
            for (x in 0 until w) for (y in 0 until h) {
                var rs = 0; var gs = 0; var bs = 0
                for (i in -r..r) {
                    val p = b[(y + i).coerceIn(0, h - 1) * w + x]
                    rs += red(p); gs += green(p); bs += blue(p)
                }
                c[y * w + x] = argb(rs / denom, gs / denom, bs / denom)
            }
            a = c
        }
        return a
    }

    @Test
    fun `uniform image stays exactly uniform at every radius`() {
        // The old 0..r window initialisation drove sums negative here and painted colour blocks.
        val colour = argb(0x12, 0xC8, 0xFF)
        for (radius in listOf(1, 2, 4, 18, 60)) {
            val pixels = IntArray(40 * 30) { colour }
            blurPixels(pixels, 40, 30, radius)
            assertTrue("radius $radius", pixels.all { it == colour })
        }
    }

    @Test
    fun `matches a naive box blur exactly`() {
        val random = Random(42)
        for ((w, h, radius) in listOf(Triple(3, 3, 1), Triple(17, 9, 2), Triple(48, 28, 4), Triple(10, 64, 18))) {
            val input = IntArray(w * h) { argb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
            val actual = input.copyOf()
            blurPixels(actual, w, h, radius)
            assertArrayEquals("${w}x$h r=$radius", reference(input, w, h, radius), actual)
        }
    }

    @Test
    fun `hard black and white edges never wrap into other channels`() {
        val w = 32; val h = 16
        val pixels = IntArray(w * h) { i -> if ((i % w) < w / 2) argb(0, 0, 0) else argb(255, 255, 255) }
        blurPixels(pixels, w, h, radius = 60)
        for (p in pixels) {
            assertEquals("grey stays grey", red(p), green(p))
            assertEquals("grey stays grey", green(p), blue(p))
            assertEquals(0xFF, p ushr 24)
        }
        // Left edge stays darker than the right edge.
        assertTrue(red(pixels[0]) < red(pixels[w - 1]))
    }

    @Test
    fun `output stays within the input's channel range`() {
        val random = Random(7)
        val pixels = IntArray(25 * 25) { argb(40 + random.nextInt(100), 10 + random.nextInt(50), 200 + random.nextInt(56)) }
        blurPixels(pixels, 25, 25, radius = 5)
        assertTrue(pixels.all { red(it) in 40..139 && green(it) in 10..59 && blue(it) in 200..255 })
    }

    @Test
    fun `radius is clamped to 1 to 60`() {
        val random = Random(3)
        val input = IntArray(20 * 20) { argb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val zero = input.copyOf().also { blurPixels(it, 20, 20, radius = 0) }
        val one = input.copyOf().also { blurPixels(it, 20, 20, radius = 1) }
        val huge = input.copyOf().also { blurPixels(it, 20, 20, radius = 500) }
        val sixty = input.copyOf().also { blurPixels(it, 20, 20, radius = 60) }
        assertArrayEquals(one, zero)
        assertArrayEquals(sixty, huge)
    }

    @Test
    fun `images under three pixels on a side are left untouched`() {
        val input = intArrayOf(argb(1, 2, 3, 0x10), argb(200, 100, 50, 0x80))
        for ((w, h) in listOf(2 to 1, 1 to 2)) {
            val pixels = input.copyOf()
            blurPixels(pixels, w, h, radius = 4)
            assertArrayEquals(input, pixels)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mismatched pixel count is rejected`() {
        blurPixels(IntArray(10), 4, 4, radius = 2)
    }

    @Test
    fun `frost pyramid has the requested levels, shrinking to the floor`() {
        val levels = frostMipDimensions(448, 252)
        assertEquals(10, levels.size)
        assertEquals(448 to 252, levels.first())
        levels.zipWithNext().forEach { (big, small) ->
            assertTrue(small.first <= big.first && small.second <= big.second)
        }
        assertTrue(levels.all { (w, h) -> w >= 48 && h >= 28 })
    }

    @Test
    fun `frost pyramid stays inside the former 768 px bitmap budget`() {
        // The doc's promise: all levels together cost no more than one 768 px wide 16:9 bitmap did.
        val budget = 768L * 432L
        for (width in listOf(384, 448)) {
            val pixels = frostMipDimensions(width, width * 9 / 16).sumOf { (w, h) -> w.toLong() * h }
            assertTrue("width $width: $pixels > $budget", pixels <= budget)
        }
    }

    @Test
    fun `frost pyramid tolerates degenerate input`() {
        assertEquals(listOf(48 to 28), frostMipDimensions(0, -5, levels = 0))
        assertEquals(3, frostMipDimensions(10, 10, levels = 3).size)
        assertTrue(frostMipDimensions(10, 10, levels = 3).all { it == 48 to 28 })
    }
}
