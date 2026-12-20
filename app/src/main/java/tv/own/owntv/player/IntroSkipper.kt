package tv.own.owntv.player

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import tv.own.owntv.features.home.TvText
import tv.own.owntv.ui.theme.mpx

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
        var window = IntroRules.learned(store.jumps(series))
        var autoTarget: Long? = null
        var skippedAt = 0L
        var settled = false
        var prev = player.position.value
        player.position.collect { pos ->
            val now = SystemClock.elapsedRealtime()
            val target = autoTarget
            when {
                // Straight back after our own skip: the viewer wanted the intro. Forget this series.
                target != null && now - skippedAt < IntroRules.REGRET_MS && pos < target - IntroRules.MIN_JUMP_MS / 2 -> {
                    store.forget(series); window = null; autoTarget = null; settled = true
                }
                // The viewer's own jump past the intro teaches it (never our own skip).
                !settled && target == null && IntroRules.isIntroJump(prev, pos) -> {
                    val jumps = IntroRules.record(store.jumps(series), IntroJump(episode, prev, pos))
                    store.save(series, jumps)
                    window = IntroRules.learned(jumps)
                    settled = true
                }
                !settled && target == null && player.isPlaying.value &&
                    window?.let { IntroRules.shouldSkip(it, pos) } == true -> {
                    val to = window!!.toMs
                    autoTarget = to; skippedAt = now; settled = true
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
        TvText(
            stringResource(R.string.mintv_intro_skipped), size = 20, lines = 1,
            modifier = modifier.background(androidx.compose.ui.graphics.Color(0xCC000000), RoundedCornerShape(8.mpx))
                .padding(horizontal = 16.mpx, vertical = 8.mpx),
        )
    }
}

private const val QA_FLAVOR = "qa"
private const val LABEL_MS = 4_000L
