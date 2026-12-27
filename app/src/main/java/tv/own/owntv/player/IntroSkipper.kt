package tv.own.owntv.player

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.BuildConfig
import tv.own.owntv.R

/**
 * Lärd introhoppning (F8) on the playing episode: learns from the viewer's own early jumps and, once a
 * series' intro is known, skips it and says so for a few seconds. Draws nothing otherwise. Prototype:
 * only in the QA build, like the backup stream.
 */
@Composable
internal fun IntroSkipper(
    player: OwnTVPlayer,
    modifier: Modifier = Modifier,
    enabled: Boolean = BuildConfig.FLAVOR == QA_FLAVOR,
) {
    if (!enabled) return
    val store: IntroStore = org.koin.compose.koinInject()
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val series = meta.trackKey?.takeIf { meta.episodeNumber != null }
    val episode = meta.contentKey
    var label by remember { mutableStateOf(false) }

    LaunchedEffect(series, episode) {
        if (series == null || episode == null) return@LaunchedEffect
        // B36: IntroSkip.jumps catches its own read failures (an unreadable file is no learned jumps).
        var window = IntroRules.learned(store.jumps(series))
        var autoTarget: Long? = null
        var regret: SkipRegret? = null
        var settled = false
        var prev = player.position.value
        val burst = SeekBurst()
        player.position.collect { pos ->
            val now = SystemClock.elapsedRealtime()
            val target = autoTarget
            val jump = if (target == null) burst.onSample(prev, pos, now)?.takeIf { IntroRules.isIntroJump(it.first, it.second) } else null
            when {
                // Straight back after our own skip has landed: the viewer wanted the intro. Forget this series.
                regret?.onSample(prev, pos, now) == true -> {
                    store.forget(series); window = null; autoTarget = null; regret = null; settled = true
                }
                // The viewer's own jump past the intro teaches it (never our own skip). Several presses of
                // the seek step a moment apart count as one jump.
                !settled && target == null && jump != null -> {
                    val (from, to) = jump
                    val jumps = IntroRules.record(store.jumps(series), IntroJump(episode, from, to))
                    store.save(series, jumps)
                    window = IntroRules.learned(jumps)
                    settled = true
                }
                !settled && target == null && !burst.pending() && player.isPlaying.value &&
                    window?.let { IntroRules.shouldSkip(it, pos) } == true -> {
                    val to = window!!.toMs
                    autoTarget = to; regret = SkipRegret(to); settled = true
                    player.seekBy(to - pos)
                    label = true
                }
            }
            prev = pos
        }
    }

    LaunchedEffect(label) {
        if (label) { delay(LABEL_MS); label = false }
    }
    if (label) {
        tv.own.owntv.ui.components.OsdToast(stringResource(R.string.mintv_intro_skipped), modifier)
    }
}

private const val QA_FLAVOR = "qa"
private const val LABEL_MS = 4_000L
