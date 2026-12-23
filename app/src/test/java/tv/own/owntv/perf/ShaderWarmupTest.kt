package tv.own.owntv.perf

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ShaderWarmupTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun warmsUpOnlyWithoutASavedCache() {
        val code = dir.root
        assertFalse(ShaderWarmup.cacheSaved(code))
        File(code, "com.android.skia.shaders_cache").writeBytes(ByteArray(0))
        assertFalse("an empty file is no cache", ShaderWarmup.cacheSaved(code))
        File(code, "com.android.skia.shaders_cache").writeBytes(ByteArray(16))
        assertTrue(ShaderWarmup.cacheSaved(code))
    }
}
