package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SwedishLibraryDiskCacheTest {
    private val dir = File(System.getProperty("java.io.tmpdir"), "swedish-library-${System.nanoTime()}").apply { mkdirs() }
    private val file = File(dir, "library.json")
    private val svt1 = SwedishName("svt1", "SVT1", ChannelQuality.HD, SwedishCollection.GENERAL, 0)
    private fun key(profile: Long = 1, forbidden: Set<Long> = emptySet(), hidden: Set<String> = emptySet(), version: Int = 7) =
        SwedishLibraryDiskCache.key(profile, 100, false, listOf(3L, 4L), forbidden, hidden, version)

    @Test fun roundTripsTheEntry() {
        val cache = SwedishLibraryDiskCache(file)
        cache.save(key(), SwedishLibraryDiskCache.Entry(42L, 1200, true, mapOf(9L to svt1), setOf(11L, 12L)))
        val loaded = cache.load(key())!!
        assertEquals(42L, loaded.fingerprint)
        assertEquals(1200, loaded.scanned)
        assertEquals(true, loaded.ended)
        assertEquals(mapOf(9L to svt1), loaded.names)
        assertEquals(setOf(11L, 12L), loaded.ppv)
    }

    @Test fun roundTripsTheVerifiedLibraryForTheFirstPicture() {
        val cache = SwedishLibraryDiskCache(file)
        val variants = SwedishLibraryDiskCache.Variants(listOf(
            SwedishVariant(9L, 3L, "3:svt1", "SE: SVT1 HD", svt1, 1),
            SwedishVariant(10L, 4L, "4:SVT 1", "SVT 1", svt1.copy(quality = ChannelQuality.UNKNOWN), null)), bounded = true)
        cache.save(key(), SwedishLibraryDiskCache.Entry(1L, 2, true, mapOf(9L to svt1), emptySet(), variants))
        assertEquals(variants, cache.load(key())!!.variants)
        // No library saved (an older writer or a failed scan): the first picture waits for the verified read.
        cache.save(key(), SwedishLibraryDiskCache.Entry(1L, 2, true, emptyMap(), emptySet()))
        assertNull(cache.load(key())!!.variants)
    }

    @Test fun anotherProfileVersionOrHiddenCategoryMisses() {
        val cache = SwedishLibraryDiskCache(file)
        cache.save(key(), SwedishLibraryDiskCache.Entry(1L, 1, true, emptyMap(), emptySet()))
        assertNull(cache.load(key(profile = 2)))
        assertNull(cache.load(key(version = 8)))
        assertNull(cache.load(key(forbidden = setOf(5L))))
        assertNull(cache.load(key(hidden = setOf("3:abc"))))
    }

    @Test fun brokenOrMissingFileIsAMiss() {
        val cache = SwedishLibraryDiskCache(file)
        assertNull(cache.load(key()))
        file.writeText("{not json")
        assertNull(cache.load(key()))
        file.writeText("""{"v":1,"key":"${key()}","fp":1,"scanned":1,"ended":true,"names":[[1,"a","A","NOPE","OTHER",0]],"ppv":[]}""")
        assertNull(cache.load(key()))
    }

    @Test fun fingerprintSeesASameLengthRename() {
        fun fp(name: String) = CatalogFingerprint.add(CatalogFingerprint.START, 1, 3, "r1", name, null, null, null)
        assertNotEquals(fp("TV4 HD"), fp("TV4 SD"))
        assertEquals(fp("TV4 HD"), fp("TV4 HD"))
        assertNotEquals(CatalogFingerprint.add(CatalogFingerprint.START, 1, 3, null, "x", null, null, null),
            CatalogFingerprint.add(CatalogFingerprint.START, 1, 3, "", "x", null, null, null))
    }
}
