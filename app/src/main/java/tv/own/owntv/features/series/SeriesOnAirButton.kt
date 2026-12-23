package tv.own.owntv.features.series

import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
    // Tagged for the remote-only journey test, which finds the button by role and not by position.
    StageButton(text = text, onClick = onClick, icon = OwnTVIcon.LIVE_TV, height = 60.mpx, textSize = 20,
        modifier = androidx.compose.ui.Modifier.testTag("series-onair"))
}

/**
 * F10 del 2: an airing that has not started gets "Remind me" beside it, the guide's own reminder
 * (same profile, same lead time, same toggle), so following a show on TV takes one press.
 */
@Composable
internal fun SeriesOnAirRemindButton(airing: ProgrammeSearchResult) {
    if (airing.programme.startMs <= System.currentTimeMillis()) return
    val manager: tv.own.owntv.core.reminder.ReminderManager = koinInject()
    val settings: tv.own.owntv.core.settings.SettingsRepository = koinInject()
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("SeriesOnAirButton")
    val profileId by settings.activeProfileId.collectAsState(initial = -1L)
    val reminders by androidx.compose.runtime.remember(profileId) { manager.observe(profileId).loggingReadFailures(ON_AIR_TAG) }
        .collectAsState(initial = emptyList())
    val existing = tv.own.owntv.features.epg.GuideReminders.find(reminders, airing.channel, airing.programme)
    StageButton(
        text = stringResource(if (existing != null) R.string.content_reminder_set else R.string.content_remind_me),
        onClick = {
            scope.launch {
                val ch = airing.channel
                val p = airing.programme
                tv.own.owntv.features.epg.GuideReminders.toggle(
                    existing, { profileId.takeIf { it >= 0 } }, settings.reminderLeadMinutes.first(),
                    add = { pid, lead -> manager.add(pid, ch.id, ch.name, ch.epgChannelId, p.title, p.startMs, p.stopMs, lead) },
                    dismiss = { manager.dismiss(it) },
                )
            }
        },
        icon = OwnTVIcon.BELL, iconFilled = existing != null, height = 60.mpx, textSize = 20,
        modifier = androidx.compose.ui.Modifier.testTag("series-onair-remind"),
    )
}

/** Log tag for the reminders read behind the button (B28). */
private const val ON_AIR_TAG = "SeriesOnAirButton"
