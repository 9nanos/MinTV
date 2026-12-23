package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.stage.StageTile
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

// ---------------------------------------------------------------------------------------------
// Pure parts: what the diagnostics say, worked out without Android so they can be unit tested.
// ---------------------------------------------------------------------------------------------

/** How long ago something happened, in the one unit it reads best in. */
sealed interface DiagnosticAge {
    data object Never : DiagnosticAge
    data object JustNow : DiagnosticAge
    data class Minutes(val n: Int) : DiagnosticAge
    data class Hours(val n: Int) : DiagnosticAge
    data class Days(val n: Int) : DiagnosticAge
}

/** [atMs] as an age at [nowMs]. A time in the future (clock changed) reads as just now. */
fun diagnosticAge(atMs: Long?, nowMs: Long): DiagnosticAge {
    if (atMs == null || atMs <= 0) return DiagnosticAge.Never
    val minutes = ((nowMs - atMs) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> DiagnosticAge.JustNow
        minutes < 60 -> DiagnosticAge.Minutes(minutes.toInt())
        minutes < 48 * 60 -> DiagnosticAge.Hours((minutes / 60).toInt())
        else -> DiagnosticAge.Days((minutes / (24 * 60)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }
}

/** When the guide last got data: the newest successful sync of any guide source. */
fun latestGuideSync(sources: List<EpgSource>): Long? = sources.mapNotNull { it.lastSyncAt?.takeIf { at -> at > 0 } }.maxOrNull()

enum class SourceHealth { OK, ERROR, EMPTY, NOT_SYNCED }

/** A playlist: never synced, synced with no live channels (while it should have some), or fine. */
fun playlistHealth(lastSyncAt: Long?, syncLive: Boolean, channels: Int): SourceHealth = when {
    lastSyncAt == null -> SourceHealth.NOT_SYNCED
    syncLive && channels == 0 -> SourceHealth.EMPTY
    else -> SourceHealth.OK
}

/** A guide source: its last attempt failed, it has never synced, or it is fine. */
fun guideHealth(lastSyncAt: Long?, lastError: String?): SourceHealth = when {
    lastError != null -> SourceHealth.ERROR
    lastSyncAt == null -> SourceHealth.NOT_SYNCED
    else -> SourceHealth.OK
}

/** One line of source status. [channels] is null for a guide source. */
data class SourceDiagnostic(val name: String, val guide: Boolean, val health: SourceHealth, val channels: Int?)

data class AppDiagnosticsData(val guideSyncedAt: Long?, val sources: List<SourceDiagnostic>)

/** Problems first, so the few lines there is room for show what needs attention. */
fun orderForDisplay(sources: List<SourceDiagnostic>): List<SourceDiagnostic> =
    sources.sortedBy { if (it.health == SourceHealth.OK) 1 else 0 }

// ---------------------------------------------------------------------------------------------
// Loading and drawing.
// ---------------------------------------------------------------------------------------------

/** Reads the active profile's playlists and every guide source once. Nothing here runs at start-up. */
suspend fun loadAppDiagnostics(
    settings: SettingsRepository,
    sourceDao: SourceDao,
    channelDao: ChannelDao,
    epgStore: EpgSourceStore,
): AppDiagnosticsData = withContext(Dispatchers.IO) {
    val playlists = activeProfileSources(settings, sourceDao).first().sources
    val guides = epgStore.getAll()
    val rows = playlists.map { src ->
        val channels = tv.own.owntv.core.coroutines.runCatchingCancellable { channelDao.countForSourceOnce(src.id) }.getOrDefault(0)
        SourceDiagnostic(src.name, guide = false, playlistHealth(src.lastSyncAt, src.syncLive, channels), channels)
    } + guides.map { SourceDiagnostic(it.name, guide = true, guideHealth(it.lastSyncAt, it.lastError), null) }
    AppDiagnosticsData(latestGuideSync(guides), rows)
}

private const val MAX_SOURCE_LINES = 4

@Composable
fun diagnosticAgeText(age: DiagnosticAge): String = when (age) {
    DiagnosticAge.Never -> stringResource(R.string.common_never)
    DiagnosticAge.JustNow -> stringResource(R.string.mintv_diag_age_now)
    is DiagnosticAge.Minutes -> pluralStringResource(R.plurals.mintv_diag_age_minutes, age.n, age.n)
    is DiagnosticAge.Hours -> pluralStringResource(R.plurals.mintv_diag_age_hours, age.n, age.n)
    is DiagnosticAge.Days -> pluralStringResource(R.plurals.mintv_diag_age_days, age.n, age.n)
}

/**
 * The About page's diagnostics: app and Core version, how old the guide is and each source's state.
 * The data is read when this is first drawn — that is, only when About is opened.
 */
@Composable
fun AppDiagnosticsTile(modifier: Modifier = Modifier) {
    val settings: SettingsRepository = koinInject()
    val sourceDao: SourceDao = koinInject()
    val channelDao: ChannelDao = koinInject()
    val epgStore: EpgSourceStore = koinInject()
    val data by produceState<AppDiagnosticsData?>(null) {
        value = runCatching { loadAppDiagnostics(settings, sourceDao, channelDao, epgStore) }.getOrNull()
    }
    val sep = stringResource(R.string.content_epg_bits_separator)
    val line = stageText(20, 500)
    StageTile(modifier.testTag("about-diagnostics")) {
        Text(stringResource(R.string.settings_diagnostics), style = stageText(20, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(Modifier.padding(top = 6.mpx)) {
            Text(
                stringResource(R.string.mintv_diag_versions, BuildConfig.VERSION_NAME, tv.own.owntv.core.BuildConfig.CORE_VERSION),
                style = line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val d = data ?: return@Column
            Text(
                stringResource(R.string.mintv_diag_guide_updated, diagnosticAgeText(diagnosticAge(d.guideSyncedAt, System.currentTimeMillis()))),
                style = line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val shown = orderForDisplay(d.sources)
            shown.take(MAX_SOURCE_LINES).forEach { s ->
                val status = when (s.health) {
                    SourceHealth.OK -> s.channels?.let { pluralStringResource(R.plurals.mintv_diag_channels, it, it) }
                        ?: stringResource(R.string.mintv_diag_ok)
                    SourceHealth.ERROR -> stringResource(R.string.mintv_diag_error)
                    SourceHealth.EMPTY -> pluralStringResource(R.plurals.mintv_diag_channels, 0, 0)
                    SourceHealth.NOT_SYNCED -> stringResource(R.string.mintv_diag_not_synced)
                }
                val kind = stringResource(if (s.guide) R.string.mintv_diag_kind_guide else R.string.mintv_diag_kind_playlist)
                Text(
                    listOf(s.name, kind, status).joinToString(sep),
                    style = line, color = if (s.health == SourceHealth.OK) StageColors.Muted else StageColors.Danger,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val more = shown.size - MAX_SOURCE_LINES
            if (more > 0) Text(pluralStringResource(R.plurals.mintv_diag_more_sources, more, more), style = line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
