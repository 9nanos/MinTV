package tv.own.owntv.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.features.live.source.logicalChannelKeys
import tv.own.owntv.features.sporthub.*
import java.time.Instant

internal sealed interface SportRailItem {
    val key: String
    val kickoff: Instant
    data class Swedish(val fixture: SportFixture): SportRailItem {
        override val key get() = fixture.id
        override val kickoff get() = fixture.kickoff
    }
    data class Public(val fixture: HubOverviewMatch): SportRailItem {
        override val key get() = "hub:" + fixture.match.id
        override val kickoff get() = fixture.match.startsAt
    }
}
internal fun sportRailItems(legacy: List<SportFixture>, extra: List<HubOverviewMatch>): List<SportRailItem> =
    if (extra.isEmpty()) legacy.distinctBy { it.id }.map { SportRailItem.Swedish(it) }
    else (legacy.map { SportRailItem.Swedish(it) } + extra.map { SportRailItem.Public(it) }).distinctBy { it.key }.sortedBy { it.kickoff }

internal data class NativeSportSnapshot(val profile: Long?, val now: Long, val preferences: SportPreferences,
    val hero: SportFixture?, val today: List<SportFixture>, val upcoming: List<SportFixture>,
    val channels: List<ChannelEntity>, val broadcastLabels: Map<String, String> = emptyMap(),
    val heroChannel: ChannelEntity? = null, val loading: Boolean = false, val enabled: Boolean = true, val issue: HockeyIssue? = null,
    val playableFixtures: Map<String, ChannelEntity> = emptyMap(), val publicSourceUsed: Boolean = false,
    val channelsLoading: Boolean = false,
    val broadcastAvailability: Map<String, HockeyChannelAvailability> = emptyMap(),
    /** Stored Now/Next for [channels], from the bounded Home guide owner; empty means honestly unknown. */
    val channelGuide: Map<tv.own.owntv.features.live.SwedishRowKey, tv.own.owntv.features.live.SwedishRowInfo> = emptyMap(),
    val guideAt: Long = now,
    /** My teams' games in the stored guide, with the channels carrying them (v0.23). */
    val teamBroadcasts: List<TeamBroadcast> = emptyList(),
    /** The followed teams searched in the guide, once a search has finished (null before the first one). */
    val guideTeamNames: List<String>? = null)
internal class NativeSportActions(val details: (SportFixture) -> Unit, val channel: (ChannelEntity) -> Unit,
    val browse: () -> Unit, val watch: () -> Unit, val settings: () -> Unit,
    val fixtureWatch: ((SportFixture, ChannelEntity) -> Unit)? = null,
    val chooseChannel: ((SportFixture) -> Unit)? = null,
    val teams: () -> Unit = settings,
    /** Plain, fixture-free channel browsing: a picked channel never becomes a match claim. */
    val allChannels: () -> Unit = browse)

/** Presentation only; every fixture, result and playable assignment comes from existing owners. */
@Composable
internal fun NativeSportDashboard(data: NativeSportSnapshot, actions: NativeSportActions, first: FocusRequester,
    onEntry: ((() -> Boolean)?) -> Unit, onHeader: () -> Unit, modifier: Modifier = Modifier, onExplore: (() -> Unit)? = null,
    hubReads: Map<String,HubRead> = emptyMap(), onHubTeam: ((HubFollow) -> Unit)? = null, onHubMatch: ((HubMatch) -> Unit)? = null,
    onHubMine: (() -> Unit)? = null, onLiveEntry: ((() -> Boolean)?) -> Unit = {}) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    // The featured scheduled fixture already has its own primary/detail actions.
    val featured = data.hero?.takeIf { it.status == MatchStatus.SCHEDULED }?.id
    val groups = sportDashboardGroups(data.today, data.upcoming, data.preferences, featured)
    val mine = groups.mine
    val extra = if (onHubMatch != null && data.profile != null) hubOverviewMatches(hubReads,data.preferences,Instant.ofEpochMilli(data.now)) else emptyList()
    val followed = if (onHubTeam != null && data.profile != null) data.preferences.hubTeams else emptyList()
    val personalHero = data.hero == null && followed.isNotEmpty() && onHubMine != null
    val publicHero = if (personalHero) extra.firstOrNull { it.match.startsAt.toEpochMilli() >= data.now } ?: extra.firstOrNull() else null
    val railExtra = extra.filterNot { personalHero && it.match.id == publicHero?.match?.id }
    val mineItems = sportRailItems(mine.take(12),railExtra)
    val today = groups.today
    val upcoming = groups.upcoming
    // Sport is for watching first: real local sports channels lead, independent of any match data.
    // A background channel reload (guide refresh, source sync) must not blank the row the remote is
    // on: keep the last loaded list until the reload finishes, so focus never falls off a removed card.
    // The last loaded list also survives leaving Sport (in memory, per profile), so a revisit shows the
    // row at once instead of after the reload, and header entry can land on it.
    val loadedLive = remember(data.profile) { mutableStateOf(SportLiveRowMemory.get(data.profile)) }
    LaunchedEffect(data.profile, data.channels, data.channelsLoading) {
        if (!data.channelsLoading) { loadedLive.value = data.channels; SportLiveRowMemory.put(data.profile, data.channels) }
    }
    val live = if (data.channelsLoading) loadedLive.value else data.channels
    val rows = buildList {
        if (live.isNotEmpty()) add(NativeRow("sport-live", live.map { "sport-live-${it.id}" } + "sport-live-all"))
        if (data.teamBroadcasts.isNotEmpty()) add(NativeRow("sport-teamtv", data.teamBroadcasts.indices.map { "sport-teamtv-$it" }))
        add(NativeRow("sport-hero", (if (personalHero) listOf("sport-hero-action") + if (publicHero != null) listOf("sport-hero-teams") else emptyList()
            else if (data.hero != null) listOf("sport-hero-action", "sport-hero-details", "sport-hero-teams")
            else listOf("sport-empty-action", "sport-hero-teams")) + if (onExplore != null) listOf("sport-hero-explore") else emptyList(), horizontalRail = false))
        if (mineItems.isNotEmpty()) add(NativeRow("sport-mine", mineItems.map { "sport-mine-${it.key}" }))
        if (followed.isNotEmpty()) add(NativeRow("sport-followed", followed.map { "sport-followed-${it.id}" }))
        if (today.isNotEmpty()) add(NativeRow("sport-today", today.take(16).map { "sport-today-${it.id}" }))
        if (upcoming.isNotEmpty()) add(NativeRow("sport-upcoming", upcoming.take(12).map { "sport-upcoming-${it.id}" }))
        if (data.publicSourceUsed) add(NativeRow("sport-attribution", listOf("sport-attribution-link"), horizontalRail = false))
    }
    // v0.20: header entry (only) lands on the first live sports channel; returns restore exactly.
    val hasLive = live.isNotEmpty()
    val currentHasLive by rememberUpdatedState(hasLive)
    val nav = rememberNativeRowsNavigation(rows, data.profile, first, onEntry, onHeader)
    val currentNav by rememberUpdatedState(nav)
    DisposableEffect(onLiveEntry) {
        onLiveEntry { currentHasLive && currentNav.enterFirst() }
        onDispose { onLiveEntry(null) }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(DesignLabBackground)) {
        val width = (maxWidth - 128.mpx - 54.mpx) / 4
        LazyColumn(state = nav.list, contentPadding = PaddingValues(horizontal = 64.mpx, vertical = 28.mpx),
            verticalArrangement = Arrangement.spacedBy(24.mpx), modifier = Modifier.fillMaxSize().then(nav.modifier).focusGroup()) {
            if (live.isNotEmpty()) item(key = "sport-live") {
                Column(verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                    TvText(stringResource(R.string.mintv_nav_sport), size = 34, bold = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(18.mpx), verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                        TvText(stringResource(R.string.v020_sport_live_title), size = 27, bold = true, lines = 1)
                        TvText(stringResource(R.string.v020_sport_live_hint), size = 18, color = MinTvMuted, lines = 1)
                    }
                    LazyRow(state = nav.rails.getValue("sport-live"), horizontalArrangement = Arrangement.spacedBy(18.mpx), contentPadding = PaddingValues(5.mpx)) {
                        items(live, key = { it.id }) { channel ->
                            val info = data.channelGuide[channel.homeEpgKey()]
                            HomeNowChannelCard(channel.name, info?.logo ?: channel.displayLogoUrl, null, info, data.guideAt,
                                { actions.channel(channel) }, nav.item("sport-live-${channel.id}").width(width).testTag("sport-live-${channel.id}"))
                        }
                        item(key = "sport-live-all") {
                            HomeSurface(actions.allChannels, nav.item("sport-live-all").width(width).heightIn(min = 186.mpx).testTag("sport-live-all")) {
                                TvText(stringResource(R.string.v020_sport_all_channels), size = 24, bold = true, lines = 2)
                                TvText(stringResource(R.string.v020_sport_all_channels_detail), size = 18, color = MinTvMuted, lines = 2)
                            }
                        }
                    }
                }
            }
            if (data.teamBroadcasts.isNotEmpty()) item(key = "sport-teamtv") {
                Column(verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.mpx), verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                        TvText(stringResource(R.string.v023_team_tv_title), size = 27, bold = true, lines = 1)
                        TvText(stringResource(R.string.v023_team_tv_hint), size = 18, color = MinTvMuted, lines = 1)
                    }
                    LazyRow(state = nav.rails.getValue("sport-teamtv"), horizontalArrangement = Arrangement.spacedBy(18.mpx), contentPadding = PaddingValues(5.mpx)) {
                        itemsIndexed(data.teamBroadcasts, key = { i, b -> "${b.teamId}:${b.startMs}:$i" }) { i, b ->
                            val channel = b.channels.first()
                            HomeSurface({ actions.channel(channel) }, nav.item("sport-teamtv-$i").width(width * 1.3f).heightIn(min = 178.mpx).testTag("sport-teamtv-$i")) {
                                TvText((if (b.live(data.now)) stringResource(R.string.v023_team_tv_live) else broadcastWhen(b.startMs, data.now))
                                    .let { if (b.replay) stringResource(R.string.v024_team_tv_replay, it) else it },
                                    size = 18, color = if (b.live(data.now) && !b.replay) MinTvTeal else MinTvMuted, lines = 1)
                                TvText(b.title, size = 26, bold = true, lines = 2)
                                TvText(if (b.channels.size > 1) stringResource(R.string.v023_team_tv_channels, channel.name, b.channels.size - 1) else channel.name,
                                    size = 19, color = MinTvMuted, lines = 2)
                            }
                        }
                    }
                }
            }
            item(key = "sport-hero") {
                Column(verticalArrangement = Arrangement.spacedBy(16.mpx)) {
                    if (live.isEmpty()) TvText(stringResource(R.string.mintv_nav_sport), size = 34, bold = true)
                    if (personalHero) NativePublicSportHero(publicHero,followed,data.preferences,data.now,nav,onHubMatch,onHubMine,onExplore)
                    // v0.23: no featured game from the old hockey reader: no empty "Min hockey" card, just the
                    // actions that still lead somewhere (where the team plays is in Mina lag på TV above).
                    else if (data.hero == null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.mpx)).background(MinTvPanel.copy(alpha = .6f)).padding(22.mpx),
                        verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                        TvText(stringResource(R.string.v023_more_sport), size = 22, color = MinTvTeal, bold = true, lines = 1)
                        // Say it when the guide has no game for the followed teams, instead of showing nothing.
                        data.guideTeamNames?.takeIf { it.isNotEmpty() && data.teamBroadcasts.isEmpty() }?.let { names ->
                            TvText(stringResource(R.string.v023_team_tv_no_game, names.joinToString(stringResource(R.string.mintv_team_separator))),
                                size = 19, color = MinTvMuted, lines = 2)
                        }
                        if (data.channels.isEmpty()) TvText(stringResource(if (data.channelsLoading) R.string.mintv_companion_loading
                            else R.string.mintv_v011_no_hockey_channels), size = 19, color = MinTvMuted, lines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            SmartAction(stringResource(if (data.enabled) R.string.v016_choose_channel else R.string.v016_hockey_settings),
                                if (data.enabled) actions.browse else actions.settings,
                                nav.item("sport-empty-action").testTag("sport-empty-action"), primary = true)
                            SmartAction(stringResource(R.string.mintv_choose_teams), actions.teams,
                                nav.item("sport-hero-teams").testTag("sport-hero-teams"), compact = true)
                            onExplore?.let { SmartAction(stringResource(R.string.hub_explore), it,
                                nav.item("sport-hero-explore").testTag("sport-hero-explore"), compact = true) }
                        }
                    }
                    else
                    Row(Modifier.fillMaxWidth().heightIn(min = if (data.hero != null) 268.mpx else 120.mpx).clip(RoundedCornerShape(20.mpx)).neutralArtwork().padding(26.mpx),
                        horizontalArrangement = Arrangement.spacedBy(32.mpx), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                            TvText(data.hero?.competition?.name ?: stringResource(R.string.mintv_my_hockey), size = 20, color = MinTvTeal, bold = true)
                            // v0.23: the guide answers "where do my teams play"; the old match reader's fetch error is not shown.
                            TvText(data.hero?.let { pairLabel(it) } ?: when {
                                data.teamBroadcasts.isNotEmpty() -> stringResource(R.string.v023_team_tv_above)
                                data.issue != null && data.preferences.teamIds.isNotEmpty() -> stringResource(R.string.v023_team_tv_none)
                                else -> sportsStatusText(SportsCatalog.shl, data.enabled, SportsLoadState(data.loading, data.issue))
                            },
                                size = if (data.hero == null) 30 else 42, bold = true, lines = 2)
                            data.hero?.let { TvText(fixtureWhen(it, data.now), size = 23, color = MinTvMuted) }
                        }
                        Column(Modifier.width((if (onExplore != null) 740 else 560).mpx).background(MinTvPanel.copy(alpha = .72f), RoundedCornerShape(16.mpx)).padding(20.mpx),
                            verticalArrangement = Arrangement.spacedBy(14.mpx)) {
                            val teams = data.preferences.teamIds.mapNotNull { SportsCatalog.team(it)?.name }
                            if (teams.isNotEmpty()) TvText(teams.joinToString(stringResource(R.string.mintv_team_separator)), size = 18, color = MinTvMuted, lines = 2)
                            if (data.hero != null) TvText(data.broadcastLabels[data.hero.id] ?: data.heroChannel?.name
                                ?: stringResource(R.string.mintv_v08_channel_unconfirmed), size = 22, color = MinTvMuted, lines = 3)
                            if (data.channels.isEmpty()) TvText(stringResource(if (data.channelsLoading) R.string.mintv_companion_loading
                                else R.string.mintv_v011_no_hockey_channels), size = 19, color = MinTvMuted, lines = 2)
                            data.hero?.let { game ->
                                val availability = data.broadcastAvailability[game.id] ?: if (data.heroChannel != null)
                                    HockeyChannelAvailability.PLAYABLE else HockeyChannelAvailability.UNKNOWN
                                if (availability != HockeyChannelAvailability.PLAYABLE) TvText(stringResource(when (availability) {
                                    HockeyChannelAvailability.MISSING -> R.string.v016_sport_channel_missing
                                    HockeyChannelAvailability.CHOICE_REQUIRED -> R.string.v016_sport_choose_source
                                    HockeyChannelAvailability.CHECKING -> R.string.mintv_companion_loading
                                    else -> R.string.v016_sport_manual_available
                                }), size = 18, color = MinTvMuted, lines = 3)
                                val choose = { actions.chooseChannel?.invoke(game) ?: actions.details(game) }
                                val play = if (data.heroChannel != null) actions.watch else choose
                                Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    SmartAction(stringResource(if (data.heroChannel != null) R.string.mintv_watch_match else R.string.v016_choose_channel),
                                        play, nav.item("sport-hero-action").testTag("sport-hero-action")
                                            .then(if (data.heroChannel != null) Modifier.logicalChannelKeys(play, { choose() }) else Modifier), primary = true)
                                    SmartAction(stringResource(R.string.v016_match_info_short), { actions.details(game) },
                                        nav.item("sport-hero-details").testTag("sport-hero-details"), compact = true)
                                    SmartAction(stringResource(R.string.mintv_choose_teams), actions.teams,
                                        nav.item("sport-hero-teams").testTag("sport-hero-teams"), compact = true)
                                    onExplore?.let { SmartAction(stringResource(R.string.hub_explore), it,
                                        nav.item("sport-hero-explore").testTag("sport-hero-explore"), compact = true) }
                                }
                                if (data.heroChannel != null) TvText(stringResource(R.string.v016_sport_hold_channel), size = 17, color = MinTvMuted, lines = 2)
                            } ?: Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                // Local settings/channel browsing need not wait for remote schedule or
                                // catalogue hydration. Keep the entry key stable across loading -> empty.
                                SmartAction(stringResource(if (data.enabled) R.string.v016_choose_channel else R.string.v016_hockey_settings),
                                    if (data.enabled) actions.browse else actions.settings,
                                    nav.item("sport-empty-action").testTag("sport-empty-action"), primary = true)
                                SmartAction(stringResource(R.string.mintv_choose_teams), actions.teams,
                                    nav.item("sport-hero-teams").testTag("sport-hero-teams"), compact = true)
                                onExplore?.let { SmartAction(stringResource(R.string.hub_explore), it,
                                    nav.item("sport-hero-explore").testTag("sport-hero-explore"), compact = true) }
                            }
                        }
                    }
                }
            }
            if (mineItems.isNotEmpty()) item(key = "sport-mine") {
                SportFixtureRail(stringResource(R.string.mintv_my_teams), mine.take(12), "sport-mine", data, nav, width * 1.3f, actions,railExtra,onHubMatch)
            }
            if (followed.isNotEmpty()) item(key = "sport-followed") {
                Column(verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                    TvText(stringResource(R.string.hub_followed),size=27,bold=true)
                    LazyRow(state=nav.rails.getValue("sport-followed"),horizontalArrangement=Arrangement.spacedBy(18.mpx),contentPadding=PaddingValues(5.mpx)) {
                        items(followed,key={it.id}) { team -> HomeSurface({ onHubTeam?.invoke(team) },
                            nav.item("sport-followed-${team.id}").width(width).testTag("sport-followed-${team.id}")) {
                            TvText(team.name,size=24,bold=true,lines=2)
                            TvText(stringResource(R.string.hub_matches),size=19,color=MinTvMuted)
                        } }
                    }
                }
            }
            if (today.isNotEmpty()) item(key = "sport-today") {
                SportFixtureRail(stringResource(R.string.mintv_today), today.take(16), "sport-today", data, nav, width, actions)
            }
            if (upcoming.isNotEmpty()) item(key = "sport-upcoming") {
                SportFixtureRail(stringResource(R.string.mintv_shl_upcoming), upcoming.take(12), "sport-upcoming", data, nav, width * 1.3f, actions)
            }
            if (data.publicSourceUsed) item(key = "sport-attribution") {
                HomeButton(stringResource(R.string.mintv_public_hockey_source),
                    { runCatching { uri.openUri("https://tvprogramidag.se") } }, nav.item("sport-attribution-link"))
            }
        }
    }
}
@Composable
private fun SportFixtureRail(label: String, fixtures: List<SportFixture>, id: String, data: NativeSportSnapshot,
    nav: NativeRowsNavigation, width: androidx.compose.ui.unit.Dp, actions: NativeSportActions,
    extra: List<HubOverviewMatch> = emptyList(), onHub: ((HubMatch) -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.mpx)) {
        TvText(label, size = 27, bold = true)
        LazyRow(state = nav.rails.getValue(id), horizontalArrangement = Arrangement.spacedBy(18.mpx), contentPadding = PaddingValues(5.mpx)) {
            items(sportRailItems(fixtures,extra), key = { it.key }) { item ->
                if (item is SportRailItem.Public) {
                    val game = item.fixture.match
                    HomeSurface({ onHub?.invoke(game) },nav.item("$id-${item.key}").width(width).heightIn(min=178.mpx).testTag("$id-${item.key}")) {
                        TvText(tv.own.owntv.ui.format.formatBestDateTime(androidx.compose.ui.platform.LocalContext.current,"dMMM",game.startsAt.toEpochMilli()),size=18,color=MinTvMuted)
                        TvText(stringResource(R.string.hub_pair,game.home.name,game.away.name),size=26,bold=true,lines=2)
                        TvText(if (data.preferences.hideScores) stringResource(R.string.hub_scores_hidden) else game.score?.let {
                            stringResource(R.string.hub_score,it.home,it.away)
                        } ?: stringResource(R.string.mintv_v08_channel_unconfirmed),size=19,color=MinTvMuted,lines=2)
                        if (item.fixture.source.freshness(Instant.ofEpochMilli(data.now)) != HubFreshness.FRESH || item.fixture.source.snapshot?.coverage?.isNotEmpty() == true)
                            TvText(stringResource(R.string.hub_partial),size=16,color=MinTvMuted,lines=2)
                    }
                } else if (item is SportRailItem.Swedish) {
                val game = item.fixture
                val playable = data.playableFixtures[game.id]?.takeIf { game.status == MatchStatus.SCHEDULED }
                val activate = { if (playable != null && actions.fixtureWatch != null) actions.fixtureWatch.invoke(game, playable) else actions.details(game) }
                HomeSurface(activate, nav.item("$id-${game.id}")
                    .then(if (playable != null) Modifier.logicalChannelKeys(activate, { actions.details(game) }) else Modifier).width(width).heightIn(min = (if (id == "sport-upcoming") 164 else 178).mpx).testTag("$id-${game.id}")) {
                    Column(Modifier.fillMaxWidth().heightIn(min = (if (id == "sport-upcoming") 136 else 150).mpx).neutralArtwork().padding(8.mpx), verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                        TvText(fixtureWhen(game, data.now), size = 18, color = MinTvMuted, lines = 1)
                        TvText(pairLabel(game), size = if (id == "sport-upcoming") 23 else 28, bold = true, lines = if (id == "sport-upcoming") 1 else 2)
                        TvText(game.result?.takeUnless { data.preferences.hideScores } ?: data.broadcastLabels[game.id]
                            ?: stringResource(R.string.mintv_v08_channel_unconfirmed), size = 19, color = MinTvMuted, lines = 2)
                        if (game.result != null && !data.preferences.hideScores) TvText(stringResource(R.string.mintv_saved_result), size = 16, color = MinTvMuted)
                    }
                }
                }
            }
        }
    }
}

/** The last loaded live sports channels per profile, for an instant row on a revisit. In memory only. */
internal object SportLiveRowMemory {
    private val lists = java.util.concurrent.ConcurrentHashMap<Long, List<ChannelEntity>>()
    fun get(profile: Long?): List<ChannelEntity> = profile?.let { lists[it] }.orEmpty()
    fun put(profile: Long?, channels: List<ChannelEntity>) { if (profile != null) lists[profile] = channels }
    /** Tests that reuse profile IDs start from nothing. */
    fun clear() = lists.clear()
}

/** "Today 19:00", "Tomorrow 19:00", "Tue 2 Dec 19:00" in Stockholm time, as the fixture cards say it. */
@Composable
internal fun broadcastWhen(startMs: Long, now: Long): String {
    val date = when (stockholmDay(startMs)) {
        stockholmDay(now) -> stringResource(R.string.mintv_today)
        stockholmDay(now).plusDays(1) -> stringResource(R.string.mintv_tomorrow)
        else -> stockholmDate(startMs)
    }
    return stringResource(R.string.mintv_fixture_time, date, stockholmTime(startMs))
}
