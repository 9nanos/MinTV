package tv.own.owntv.features.series

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.mpx

/** Prototype: on by default only in the QA build, as the other vision prototypes. */
internal fun seriesOnAirEnabled(flavor: String = BuildConfig.FLAVOR) = flavor == "qa"

/** The show's next airing in the guide (F10), read once after [SeriesOnAir.DWELL_MS] on the page. */
@Composable
internal fun rememberSeriesOnAir(series: SeriesEntity, enabled: Boolean): ProgrammeSearchResult? {
    if (!enabled || !seriesOnAirEnabled()) return null
    val reader: SeriesOnAirReader = koinInject()
    val found by produceState<ProgrammeSearchResult?>(null, series.id) {
        value = null
        delay(SeriesOnAir.DWELL_MS)
        value = try {
            withContext(Dispatchers.IO) { reader.find(series) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }
    return found
}

@Composable
internal fun SeriesOnAirButton(airing: ProgrammeSearchResult, onClick: () -> Unit) {
    val formatTime = rememberSystemTimeFormatter()
    val channel = ProviderTags.parse(airing.channel.name).name
    val text = if (airing.programme.startMs <= System.currentTimeMillis()) stringResource(R.string.mintv_onair_now, channel)
    else stringResource(R.string.mintv_onair_at, formatTime(airing.programme.startMs), channel)
    StageButton(text = text, onClick = onClick, icon = OwnTVIcon.LIVE_TV, height = 60.mpx, textSize = 20)
}
