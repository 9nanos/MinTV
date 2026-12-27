package tv.own.owntv.features.home

internal const val SMART_SERIES_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
internal data class SmartSourceAccess(val profile: Long, val live: List<Long>, val movies: List<Long>, val series: List<Long>)
internal enum class SmartResumeKind { MOVIE, EPISODE }
internal data class SmartResume(
    val key: String, val kind: SmartResumeKind, val itemId: Long, val seriesId: Long? = null,
    val title: String, val seriesTitle: String? = null, val season: Int? = null, val episode: Int? = null,
    val poster: String? = null, val playedAt: Long, val position: Long, val duration: Long,
    val completed: Boolean = false,
)
internal fun SmartResume.eligible(): Boolean = !completed && position > 0 && duration > 0 &&
    position.toDouble() / duration.toDouble() < .9

/** Exact catalog identity only. No title matching, automatic next episode, or timer-driven promotion. */
internal fun smartResumeOrder(items: List<SmartResume>): List<SmartResume> = items.filter { it.eligible() }
    .sortedWith(compareByDescending<SmartResume> { it.playedAt }.thenBy { it.key }).distinctBy { it.key }

internal fun smartHeroResume(items: List<SmartResume>, livePlayedAt: Long?, now: Long): SmartResume? {
    val latest = smartResumeOrder(items).firstOrNull() ?: return null
    if (livePlayedAt == null) return latest
    return latest.takeIf { it.kind == SmartResumeKind.EPISODE && it.playedAt > livePlayedAt &&
        it.playedAt <= now && now - it.playedAt <= SMART_SERIES_WINDOW_MS }
}

/** Keep the logical key; removed controls fall to their nearest retained neighbour, then first. */
internal fun smartFocusKey(key: String?, previous: List<String>, current: List<String>): String? {
    if (key in current) return key
    val index = previous.indexOf(key)
    if (index >= 0) for (distance in 1..previous.size) {
        listOf(index + distance, index - distance).mapNotNull(previous::getOrNull)
            .firstOrNull { it in current }?.let { return it }
    }
    return current.firstOrNull()
}

internal fun selectSmartHome(profile: Long, hasSources: Boolean, channels: List<SmartChannel>,
    watched: tv.own.owntv.core.database.entity.ChannelEntity?, watchedAt: Long?,
    progress: List<SmartResume>, at: Long): SmartHomeSnapshot {
    if (!hasSources) return SmartHomeSnapshot(profile, false, emptyList(), null, null, null, emptyList())
    val eligible = smartResumeOrder(progress)
    val promoted = smartHeroResume(eligible, watchedAt, at)
    return SmartHomeSnapshot(profile, true, channels, watched ?: if (promoted == null) channels.firstOrNull()?.channel else null,
        watchedAt, promoted, eligible.filter { it.key != promoted?.key }.take(HOME_RESUME_CARDS))
}

/** Stable logical sections; absent rows have no focus target. */
internal fun smartHomeSectionIndices(channels: Boolean, favorites: Boolean, resumes: Boolean, apps: Boolean = true): List<Int> {
    // Section 4, the apps row (Twitch, SVT Play, Telenor Stream), is the item right under the hero unless hidden in Settings.
    var index = if (apps) 1 else 0
    val channelIndex = if (channels) ++index else -1
    val resumeIndex = if (resumes) ++index else -1
    return listOf(0, channelIndex, if (favorites) ++index else -1, resumeIndex, if (apps) 1 else -1)
}

/** A schedule or specific EPG can justify matchday, never a channel name alone. */
internal fun homeMatchdayEligible(game: SportFixture?, preferences: SportPreferences, now: Long,
    evidenceFresh: Boolean, zone: java.time.ZoneId = java.time.ZoneId.of("Europe/Stockholm")): Boolean =
    evidenceFresh && preferences.prominent && game != null && game.follows(preferences) &&
        game.kickoff.atZone(zone).toLocalDate() == java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

/** A match hero must not hide the episode/movie previously promoted out of Continue Watching. */
internal fun smartHomeResumeRows(promoted: SmartResume?, rows: List<SmartResume>, matchday: Boolean): List<SmartResume> =
    if (matchday) smartResumeOrder(listOfNotNull(promoted) + rows).take(HOME_RESUME_CARDS) else rows

/** Keep the exact fixture while browsing; refresh its labels, never redirect a reused/rescheduled ID. */
internal fun frozenHomeFixture(original: SportFixture?, current: List<SportFixture>): SportFixture? = original?.let { saved ->
    current.singleOrNull { it.id == saved.id }?.takeIf {
        it.competition.id == saved.competition.id && it.homeTeam.id == saved.homeTeam.id &&
            it.awayTeam.id == saved.awayTeam.id && it.kickoff == saved.kickoff
    }
}

/** Favourites already visible in Now keep their badge; only additional channels need a second rail. */
internal fun smartHomeExtraFavorites(channels: List<SmartChannel>, favorites: List<SmartChannel>): List<SmartChannel> {
    val shown = channels.mapTo(hashSetOf()) { it.key }
    return favorites.distinctBy { it.key }.filterNot { it.key in shown }
}

/** Resolve only through the existing profile-owned M3 grouping, never by guessed name similarity. */
internal fun smartHomeFavorite(channel: tv.own.owntv.core.database.entity.ChannelEntity, logicalBySource: Map<String, String>): SmartChannel {
    val sourceKey = tv.own.owntv.core.customize.CustomizeKeys.channel(channel)
    return SmartChannel(logicalBySource[sourceKey] ?: sourceKey, channel.name, channel)
}

/** Home shows one card per broadcaster: "svt1", "svt1varmland" and "svt1:<regional epg>" are one family. */
internal fun homeChannelFamily(identity: String): String = identity.substringBefore(':').removeSuffix("varmland")

/** How long Home waits before reading its local data again after [failures] failed reads; null: no more tries. */
internal fun homeReadRetryDelay(failures: Int): Long? = listOf(5_000L, 15_000L, 45_000L).getOrNull(failures)

/** A failed local read cannot invent a channel or progress: an empty, source-backed snapshot keeps TV reachable. */
internal fun smartHomeReadFailed(profile: Long) =
    SmartHomeSnapshot(profile, true, emptyList(), null, null, null, emptyList(), readFailed = true)

/** What the hero's primary button does: real progress, then the actual channel, then the source/TV fallbacks. */
internal enum class SmartHeroAction { RESUME, WATCH_CHANNEL, ADD_SOURCE, OPEN_TV }
internal fun smartHeroAction(snapshot: SmartHomeSnapshot?): SmartHeroAction = when {
    snapshot?.heroResume != null -> SmartHeroAction.RESUME
    snapshot?.live != null -> SmartHeroAction.WATCH_CHANNEL
    snapshot?.hasSources == false -> SmartHeroAction.ADD_SOURCE
    else -> SmartHeroAction.OPEN_TV
}
internal fun smartHeroActionLabel(action: SmartHeroAction): Int = when (action) {
    SmartHeroAction.RESUME -> tv.own.owntv.R.string.content_action_resume
    SmartHeroAction.WATCH_CHANNEL -> tv.own.owntv.R.string.mintv_watch_channel
    SmartHeroAction.ADD_SOURCE -> tv.own.owntv.R.string.mintv_smart_add_source
    SmartHeroAction.OPEN_TV -> tv.own.owntv.R.string.mintv_home_live
}
internal fun smartHeroEyebrow(snapshot: SmartHomeSnapshot?): Int = when {
    snapshot?.heroResume?.kind == SmartResumeKind.EPISODE -> tv.own.owntv.R.string.mintv_smart_continue_series
    snapshot?.heroResume != null -> tv.own.owntv.R.string.search_continue
    snapshot?.liveWatchedAt != null -> tv.own.owntv.R.string.mintv_smart_back_channel
    else -> tv.own.owntv.R.string.mintv_smart_evening
}
/** Title when neither progress, programme nor channel name exists: loading until a snapshot, then a start prompt. */
internal fun smartHeroFallbackTitle(snapshot: SmartHomeSnapshot?): Int = when {
    snapshot?.live != null -> tv.own.owntv.R.string.mintv_v08_empty_now
    snapshot == null -> tv.own.owntv.R.string.mintv_smart_loading
    else -> tv.own.owntv.R.string.mintv_smart_start
}
/** Only a published snapshot with nothing to play explains itself; loading stays quiet. */
internal fun smartHeroHint(snapshot: SmartHomeSnapshot?): Int? =
    if (snapshot?.readFailed == true) tv.own.owntv.R.string.mintv_smart_read_failed
    else if (snapshot == null || snapshot.live != null || snapshot.heroResume != null) null
    else if (snapshot.hasSources) tv.own.owntv.R.string.mintv_smart_browse_hint else tv.own.owntv.R.string.mintv_smart_source_hint

/**
 * The hero's headline for an episode: providers name episodes "Series - S10E10 - Episode", and the hero
 * already shows the series above it and "S10 · E10" below, so only the episode's own name is left.
 * Falls back to [title] when nothing remains (an episode with no name of its own).
 */
internal fun episodeHeadline(title: String, seriesTitle: String?): String {
    var rest = title.trim()
    if (!seriesTitle.isNullOrBlank() && rest.startsWith(seriesTitle.trim(), ignoreCase = true)) {
        rest = rest.substring(seriesTitle.trim().length)
    }
    rest = rest.trimStart(' ', '-', '–', '—', ':', '|', '·')
    rest = EPISODE_CODE.find(rest)?.let { rest.substring(it.range.last + 1) } ?: rest
    rest = rest.trim(' ', '-', '–', '—', ':', '|', '·')
    return rest.ifBlank { title.trim() }
}

private val EPISODE_CODE = Regex("""^S\d{1,3}\s*E\d{1,4}\b""", RegexOption.IGNORE_CASE)
