package tv.own.owntv.features.series

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether the "New episodes" row shows its placeholder while it reads. Pure, so it is unit tested. */
internal object NewEpisodesPlaceholderRule {
    /**
     * Only while loading, and only when the profile's row had content the last time it was read.
     * Unknown ([hadContent] null: never read, or the flag is still being read) means no placeholder,
     * so an empty row never leaves a hole that closes and makes the rows below jump.
     */
    fun show(hadContent: Boolean?, loading: Boolean): Boolean = loading && hadContent == true
}

/** Per profile: did the "New episodes" row have content the last time it was read. */
internal class NewEpisodesMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mintv_new_episodes", Context.MODE_PRIVATE)
    private fun key(profile: Long) = "had_content_$profile"

    suspend fun hadContent(profile: Long): Boolean? = withContext(Dispatchers.IO) {
        if (prefs.contains(key(profile))) prefs.getBoolean(key(profile), false) else null
    }

    suspend fun remember(profile: Long, hadContent: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(key(profile), hadContent).apply()
    }
}

@Composable
internal fun rememberNewEpisodesMemory(): NewEpisodesMemory {
    val context = LocalContext.current
    return remember(context.applicationContext) { NewEpisodesMemory(context) }
}

/** The profile's flag, read on IO when Serier is shown; null until read (and for no profile). */
@Composable
internal fun rememberNewEpisodesHadContent(enabled: Boolean, profileId: Long): Boolean? {
    val memory = rememberNewEpisodesMemory()
    var flag by remember(profileId, enabled) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(enabled, profileId) {
        flag = if (enabled && profileId >= 0) runCatching { memory.hadContent(profileId) }.getOrNull() else null
    }
    return flag
}
