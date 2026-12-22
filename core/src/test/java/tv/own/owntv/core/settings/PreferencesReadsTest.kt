package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import java.io.IOException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** B28b: an unreadable settings file gives the defaults instead of closing the app. */
class PreferencesReadsTest {

    private val key = intPreferencesKey("zap_delay")

    @Test
    fun `an IOException reads as the defaults and is logged`() = runTest {
        val logged = mutableListOf<Throwable>()
        val boom = IOException("EIO")

        val seen = flow { emit(preferencesOf(key to 3)); throw boom }.defaultsOnReadError { logged += it }.toList()

        assertEquals(listOf(preferencesOf(key to 3), emptyPreferences()), seen)
        assertEquals(listOf<Throwable>(boom), logged)
    }

    @Test
    fun `a readable file is passed through untouched`() = runTest {
        val logged = mutableListOf<Throwable>()

        val seen = flow { emit(preferencesOf(key to 1)) }.defaultsOnReadError { logged += it }.toList()

        assertEquals(listOf(preferencesOf(key to 1)), seen)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `any other failure is a bug and still throws`() {
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                flow<androidx.datastore.preferences.core.Preferences> { throw IllegalStateException("bug") }
                    .defaultsOnReadError { }.toList()
            }
        }
    }
}
