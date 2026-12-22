package tv.own.owntv.core.settings

import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

/**
 * A settings file that cannot be read (an I/O error on the flash, a file another process holds) makes
 * DataStore's `data` throw [IOException] — in every collector at once, which took the app down from
 * whichever screen happened to read a setting (B28b). This reads the defaults instead, the pattern
 * DataStore's own documentation gives; the next successful read brings the stored values back.
 * Anything other than an [IOException] is a bug and still throws.
 */
internal fun Flow<Preferences>.defaultsOnReadError(
    log: (Throwable) -> Unit = { Log.w(TAG, READ_ERROR, it) },
): Flow<Preferences> = catch { error ->
    if (error !is IOException) throw error
    log(error)
    emit(emptyPreferences())
}

private const val TAG = "SettingsRepository"
private const val READ_ERROR = "Settings file unreadable; using defaults"
