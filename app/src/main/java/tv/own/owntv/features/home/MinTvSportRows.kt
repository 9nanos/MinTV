package tv.own.owntv.features.home

import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.sports.SportsTopRows
import tv.own.owntv.ui.theme.mpx

/**
 * Min TV's two Sport rows on top of OwnTV's Sports page: the profile's sports channels with what is on
 * now (OK plays), and the followed teams' games in the stored TV guide with their channels. Both come
 * from local data only: the channel library and the stored guide; no match API.
 */
internal class MinTvSportRows(
    private val channels: List<ChannelEntity>,
    private val guide: HomeGuideState,
    private val games: List<TeamBroadcast>,
    private val teamNames: List<String>?,
    private val now: Long,
    /** Under the empty line: how far the sports channels' guide reaches, and the latest game. */
    private val reach: Long? = null,
    private val lastGame: tv.own.owntv.core.database.entity.EpgProgrammeEntity? = null,
    /** The profile's programme reminders: a game to come shows whether it has one. */
    private val reminders: List<tv.own.owntv.core.database.entity.ReminderEntity> = emptyList(),
    /** OK on a game still to come: set its reminder, or take it away again. */
    private val onRemind: (TeamBroadcast) -> Unit = {},
    /** The owner's sports still to come today and tomorrow on their own channels ([tv.own.owntv.features.sports.MinTvSports.upcoming]). */
    private val upcoming: List<TeamBroadcast> = emptyList(),
    /** The general channels that carry sport (SVT1 … TV12): in Live now while one of the owner's sports is on. */
    private val broadcasters: List<ChannelEntity> = emptyList(),
    /** The stored guide marks live broadcasts ("ᴸᶦᵛᵉ"): then an unmarked game on now is a replay. */
    private val liveMarks: Boolean = false,
    /** Booked pay-per-view slots carrying one of the owner's sports now ([tv.own.owntv.features.sports.MinTvSports.ppvSessions]). */
    private val ppvLive: List<TeamBroadcast> = emptyList(),
    /** The stored guide is still being read for the first time: "Coming up" says so instead of "no game". */
    private val reading: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onPlay: (ChannelEntity, List<ChannelEntity>) -> Unit,
) : SportsTopRows {
    // Followed teams count without a game: their row then says there is none in the guide (and how far it
    // reaches). Without sports channels the whole block used to vanish, so a quiet week looked like a fault.
    override val hasRows: Boolean get() = channels.isNotEmpty() || games.isNotEmpty() || !teamNames.isNullOrEmpty() || upcoming.isNotEmpty() || ppvLive.isNotEmpty()

    /**
     * The live row's cards: a channel showing the same programme as one before it (TV4 Hockey and TV4 Sport
     * Live 1 both carrying Nybro – Visby) is one card, and channels showing the owner's own sports (SHL,
     * junior worlds, golf, darts, skiing) come first, before HockeyAllsvenskan and NHL.
     */
    private fun nowOn(ch: ChannelEntity) = guide.rows[ch.homeEpgKey()]?.at(guide.at)?.now ?: teamNow(ch) ?: ppvNow(ch)

    /** The event a booked slot's name says is on now: such a slot has no guide of its own. */
    private fun ppvNow(ch: ChannelEntity): tv.own.owntv.features.live.SwedishProgramme? =
        ppvLive.firstOrNull { b -> b.channels.any { it.id == ch.id } }
            ?.let { tv.own.owntv.features.live.SwedishProgramme(0L, it.title, it.startMs, it.stopMs) }

    /**
     * A followed team's game on [ch] now, as the card's programme: the team search also reads descriptions
     * and other guide matches, so it can know the game while the card's own guide row has nothing.
     */
    private fun teamNow(ch: ChannelEntity): tv.own.owntv.features.live.SwedishProgramme? =
        games.firstOrNull { b -> !b.replay && b.live(guide.at) && b.channels.any { it.id == ch.id } }
            ?.let { tv.own.owntv.features.live.SwedishProgramme(0L, it.title, it.startMs, it.stopMs) }

    /** The card's guide: its own row, with the team's game on now when that row has no programme. */
    private fun cardInfo(ch: ChannelEntity): tv.own.owntv.features.live.SwedishRowInfo {
        val own = guide.rows[ch.homeEpgKey()]?.let { it.copy(logo = it.logo ?: ch.displayLogoUrl) }
            ?: tv.own.owntv.features.live.SwedishRowInfo(ch.displayLogoUrl, null, null)
        val team = teamNow(ch) ?: ppvNow(ch)
        return if (team != null && own.at(guide.at).now == null) own.copy(now = team) else own
    }
    private fun title(ch: ChannelEntity) = nowOn(ch)?.title?.trim()

    private val visible: List<ChannelEntity> by lazy {
        // Only the owner's sports on now (owner, 2027-01-01: football stories, highlights and a morning replay of
        // last night's SHL game filled the row). The provider marks a live broadcast "ᴸᶦᵛᵉ"; where its guide
        // does, an unmarked game is a replay.
        val marks = liveMarks || (channels + broadcasters).any { ch -> nowOn(ch)?.title?.let(tv.own.owntv.features.sports.MinTvSports::liveMarked) == true }
        val airing = (channels + broadcasters).filter { ch ->
            val p = nowOn(ch) ?: return@filter false
            tv.own.owntv.features.sports.MinTvSports.liveNow(p.title, p.startMs, p.stopMs, guide.at, requireMark = marks)
        }
        // A sports channel with no guide at all (Viaplay Sport, where darts and Tour de Ski are) may carry one
        // of the owner's sports: it stays, after them. One whose guide shows something else does not.
        val unknown = channels.filter { ch -> guide.rows[ch.homeEpgKey()]?.at(guide.at).let { it == null || it.now == null && it.next == null } && teamNow(ch) == null }
        // A followed team's game on now (found in the guide, also under a title like "Hockeylördag") puts its
        // channel first, then the owner's own sports (owner, 2026-12-28: no separate "Mina lag" row).
        val teamLive = games.filter { it.live(now) && !it.replay }.flatMap { b -> b.channels.map { it.id } }.toSet()
        val teamChannels = games.filter { it.live(now) && !it.replay }.map { it.channels.first() }
        val teamCards = teamChannels + (channels + broadcasters).filter { it.id in teamLive }
        // A booked slot showing one of the owner's sports now (Tour de Ski, a darts session): first of the slots
        // carrying it, in Swedish where there is one.
        val slots = ppvLive.map { it.channels.first() }
        ((teamCards + airing + slots).distinctBy { it.id }
            .distinctBy { ch -> title(ch)?.lowercase()?.takeIf { it.isNotEmpty() } ?: "channel:${ch.id}" }
            .sortedBy { ch -> when {
                ch.id in teamLive -> 0
                title(ch)?.let { tv.own.owntv.features.sports.MinTvSports.isOwnersPick(it) } == true -> 1
                else -> 2
            } } + unknown).distinctBy { it.id }
    }

    /** Followed teams' games for the "Coming up" row: not one whose channel already is a live card above. */
    private val teamComing: List<TeamBroadcast> by lazy {
        games.filter { b -> !(b.live(now) && !b.replay && b.channels.any { c -> visible.any { it.id == c.id } }) }
    }

    /** The card the entry goes to: the one last focused (back from the player), else the first one. */
    private val entryKey: String get() = listOf(played, lastFocused).firstOrNull { k ->
        k != null && (visible.any { LIVE + it.id == k } || teamComing.indices.any { "team:$it" == k } || upcoming.indices.any { NEXT + it == k })
    } ?: visible.firstOrNull()?.let { LIVE + it.id } ?: if (teamComing.isEmpty() && upcoming.isNotEmpty()) NEXT + 0 else "team:0"

    private fun Modifier.card(key: String, entry: FocusRequester): Modifier =
        (if (key == entryKey) focusRequester(entry) else this)
            .then(if (key == played || key == moveTo) Modifier.focusRequester(playedFocus) else Modifier)
            .onFocusChanged {
                if (!it.isFocused) return@onFocusChanged
                // Back from the player, the shell's way into the page can land on another card first (the
                // live row restores its own last card). Once, hand focus to the card that started the player.
                val target = played
                val back = away
                played = null; away = false
                // A focus request inside a focus change is refused, so the played card asks for it a frame later.
                val move = back && target != null && target != key
                note("focus $key played=$target away=$back move=$move")
                if (move) { moveTo = target; return@onFocusChanged }
                lastFocused = key; if (key.startsWith(LIVE)) lastLive = key else lastTeam = key
            }

    override fun LazyListScope.rows(contentStart: Dp, entry: FocusRequester, keep: (String?) -> Boolean) {
        val cards = visible.filter { keep(title(it)) }
        val games = games.filter { keep(it.title) }
        val upcoming = upcoming.filter { keep(it.title) }
        // One live list (owner, 2026-12-28): the owner's sport channels with what is on, as "Live now".
        if (cards.isNotEmpty() || channels.isNotEmpty()) item(key = "mintv-live") {
            Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                Row(Modifier.padding(start = contentStart), horizontalArrangement = Arrangement.spacedBy(18.mpx),
                    verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    TvText(stringResource(R.string.v020_sport_live_title), size = 27, bold = true, lines = 1)
                    TvText(stringResource(R.string.v020_sport_live_hint), size = TvType.Meta, color = MinTvMuted, lines = 1)
                }
                // Nothing of the owner's on now: say so; the channels themselves are under TV › Hockey & sport.
                if (cards.isEmpty()) TvText(stringResource(R.string.v030_sport_live_none), size = TvType.Meta, color = MinTvMuted, lines = 2,
                    modifier = Modifier.padding(start = contentStart).testTag("sport-live-none"))
                // Coming back from below (▲ from the tabs) lands on the card last focused in this row, also
                // after the row was scrolled out and disposed, and after a game card below was focused.
                val restore = remember { FocusRequester() }
                val liveKey = lastLive.takeIf { k -> cards.any { LIVE + it.id == k } }
                LazyRow(Modifier.focusProperties { onEnter = { if (liveKey != null) runCatching { restore.requestFocus() } } }
                    .focusRestorer().focusGroup(), contentPadding = PaddingValues(start = contentStart, end = 64.mpx, top = 6.mpx, bottom = 6.mpx),
                    horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
                    itemsIndexed(cards, key = { _, c -> c.id }) { i, channel ->
                        MoveFocusHere(LIVE + channel.id)
                        // Redesign: the TV tab's channel card (two-line title, "no guide" said honestly), five to a row.
                        tv.own.owntv.features.live.SwedishChannelCard(channelLabel(channel), tv.own.owntv.features.live.ChannelQuality.UNKNOWN,
                            cardInfo(channel), guide.at,
                            { played = LIVE + channel.id; note("play $played"); onPlay(channel, channels) },
                            Modifier.card(LIVE + channel.id, entry).then(if (LIVE + channel.id == liveKey) Modifier.focusRequester(restore) else Modifier)
                                .width(SPORT_CARD_WIDTH.mpx).testTag("sport-live-${channel.id}"))
                    }
                }
            }
        }
        // "Coming up": the followed teams' games first (owner, 2026-12-28: no separate "Mina lag" row), then
        // the owner's sports today and tomorrow. A team's game is one card, not again among the sports.
        // Where the guide marks live broadcasts ("ᴸᶦᵛᵉ"), an unmarked team game is a replay (TV4 Hockey's SHL at
        // 00:30): it is said so and comes after the live games and the owner's sports (owner's TV, 2027-01-01).
        val (teamLive, teamReplays) = teamComing.filter { keep(it.title) }
            .map { b -> if (liveMarks && !b.replay && !tv.own.owntv.features.sports.MinTvSports.liveMarked(b.title)) b.copy(replay = true) else b }
            .partition { !it.replay }
        val teamCards = teamLive + teamReplays
        val sports = upcoming.filter { u -> teamCards.none { g -> g.startMs == u.startMs && g.title.equals(u.title, ignoreCase = true) } }
        val noTeamGame = teamCards.isEmpty() && !teamNames.isNullOrEmpty() && !reading
        if (teamCards.isNotEmpty() || sports.isNotEmpty() || noTeamGame || reading || channels.isNotEmpty() && reach != null) item(key = "mintv-upcoming") {
            Column(verticalArrangement = Arrangement.spacedBy(10.mpx),
                modifier = Modifier.padding(top = if (cards.isNotEmpty()) 24.mpx else 0.mpx)) {
                Row(Modifier.padding(start = contentStart), horizontalArrangement = Arrangement.spacedBy(18.mpx),
                    verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    TvText(stringResource(R.string.v029_sport_upcoming_title), size = 27, bold = true, lines = 1)
                    TvText(stringResource(R.string.v029_sport_upcoming_hint), size = TvType.Meta, color = MinTvMuted, lines = 1)
                }
                val entries = teamLive.mapIndexed { i, b -> GameCard(b, TEAM + i, "sport-teamtv-$i") } +
                    sports.mapIndexed { i, b -> GameCard(b, NEXT + i, "sport-upcoming-$i") } +
                    teamReplays.mapIndexed { j, b -> (teamLive.size + j).let { i -> GameCard(b, TEAM + i, "sport-teamtv-$i") } }
                if (entries.isNotEmpty()) GameRow(entries, contentStart, entry)
                // The first read of the stored guide is still running (a guide sync can make it take a while).
                if (reading && entries.isEmpty()) TvText(stringResource(R.string.v030_sport_upcoming_reading), size = TvType.Meta, color = MinTvMuted, lines = 1,
                    modifier = Modifier.padding(start = contentStart).testTag("sport-upcoming-reading"))
                if (noTeamGame) {
                    // Say it, instead of showing nothing, when the guide has no game for the followed teams, and how
                    // far the guide reaches: the IPTV guide often covers only a day or two, not the week searched.
                    val names = teamNames.orEmpty().joinToString(stringResource(R.string.mintv_team_separator))
                    TvText(if (reach != null) stringResource(R.string.v026_team_tv_no_game_until, names, broadcastWhen(reach, now))
                        else stringResource(R.string.v023_team_tv_no_game, names),
                        size = TvType.Meta, color = MinTvMuted, lines = 2, modifier = Modifier.padding(start = contentStart))
                    lastGame?.let { last ->
                        TvText(stringResource(R.string.v025_team_tv_last_game, last.title.trim(), broadcastWhen(last.startMs, now)),
                            size = TvType.Meta, color = MinTvMuted, lines = 1,
                            modifier = Modifier.padding(start = contentStart).testTag("sport-teamtv-last"))
                    }
                }
                // Say how far the guide reaches when it stops before tomorrow ends: a game after that has no card
                // yet, and the IPTV guide often covers only about a day.
                val shortGuide = reach != null && reach < tv.own.owntv.features.sports.MinTvSports.upcomingUntil(now)
                if (!reading && reach != null && channels.isNotEmpty() && (entries.isEmpty() || shortGuide)) {
                    val until = broadcastWhen(reach, now)
                    TvText(stringResource(if (entries.isEmpty()) R.string.v029_sport_upcoming_none_until else R.string.v029_sport_upcoming_guide_until, until), size = TvType.Meta, color = MinTvMuted, lines = 2,
                        modifier = Modifier.padding(start = contentStart).testTag("sport-upcoming-reach"))
                }
            }
        }
    }

    private class GameCard(val b: TeamBroadcast, val key: String, val tag: String) {
        /** "sport-teamtv-1" → "sport-teamtv-reminder-1". */
        val reminderTag: String get() = tag.substringBeforeLast('-') + "-reminder-" + tag.substringAfterLast('-')
    }

    /**
     * The game cards as a grid, [UPCOMING_COLUMNS] across, instead of one row scrolled sideways: more than
     * half the screen stood empty under a single row, and a card scrolled out to the left went unseen
     * (owner's TV, 2027-01-02). ▲ from below lands on the card last focused in it.
     */
    @Composable
    private fun GameRow(list: List<GameCard>, contentStart: Dp, entry: FocusRequester) {
        val restore = remember { FocusRequester() }
        val lastKey = lastTeam.takeIf { k -> list.any { it.key == k } }
        Column(Modifier.focusProperties { onEnter = { if (lastKey != null) runCatching { restore.requestFocus() } } }
            .focusRestorer().focusGroup().padding(start = contentStart, end = 64.mpx, top = 6.mpx, bottom = 6.mpx),
            verticalArrangement = Arrangement.spacedBy(18.mpx)) {
          list.chunked(UPCOMING_COLUMNS).forEach { line ->
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
              line.forEach { c -> androidx.compose.runtime.key(c.key, c.b.teamId, c.b.startMs) {
                val b = c.b; val key = c.key; val tag = c.tag
                val channel = b.channels.first()
                MoveFocusHere(key)
                // The click reads the clock itself: [now] is refreshed only every few minutes.
                HomeSurface({ if (b.okReminds(clock())) onRemind(b) else { played = key; note("play $played"); onPlay(channel, b.channels) } },
                    Modifier.card(key, entry).then(if (key == lastKey) Modifier.focusRequester(restore) else Modifier)
                        .width(UPCOMING_CARD_WIDTH.mpx).fillMaxHeight().heightIn(min = 150.mpx).testTag(tag)) {
                    val time = if (b.live(now)) stringResource(R.string.v023_team_tv_live) else broadcastWhen(b.startMs, now)
                    TvText(if (b.replay) stringResource(R.string.v024_team_tv_replay, time) else time,
                        size = TvType.Meta, color = if (b.live(now) && !b.replay) MinTvTeal else MinTvMuted, lines = 1)
                    if (b.probable) {
                        // Darts timed from another country's guide: the channel is the likely one, said as such.
                        TvText(stringResource(if (b.teamId == tv.own.owntv.features.sports.MinTvSports.DARTS_WORLD) R.string.v029_darts_world else R.string.v029_darts),
                            size = 26, bold = true, lines = 2)
                        TvText(stringResource(R.string.v029_darts_probable_channel, channelLabel(channel)), size = TvType.Meta, color = MinTvMuted, lines = 2)
                    } else {
                        TvText(tv.own.owntv.features.live.GuideTitles.display(b.title), size = 26, bold = true, lines = 2)
                        TvText(if (b.channels.size > 1) stringResource(R.string.v023_team_tv_channels, channelLabel(channel), b.channels.size - 1) else channelLabel(channel),
                            size = TvType.Meta, color = MinTvMuted, lines = 2)
                    }
                    if (b.okReminds(now)) {
                        val reminded = b.reminderIn(reminders) != null
                        TvText(stringResource(if (reminded) R.string.v027_team_tv_reminder_set else R.string.v027_team_tv_remind_me),
                            size = TvType.Label, bold = reminded, color = if (reminded) MinTvTeal else MinTvMuted, lines = 1,
                            modifier = Modifier.testTag(c.reminderTag))
                    }
                }
              } }
            }
          }
        }
    }

    /** A booked slot's card says its slot ("SE: VIAPLAY PPV 5"), not the whole event line of its name. */
    private fun channelLabel(ch: ChannelEntity): String = tv.own.owntv.features.sports.PpvEvents.parseAny(ch.name, 0L)?.slot ?: ch.name

    internal companion object {
        const val LIVE = "live:"
        const val TEAM = "team:"
        const val NEXT = "next:"
        /** Five compact channel cards across 1920 design px, as on Home. */
        const val SPORT_CARD_WIDTH = 340
        /** Kommande's grid: four game cards across 1920 design px (64 px margins, 18 px gaps). */
        const val UPCOMING_COLUMNS = 4
        const val UPCOMING_CARD_WIDTH = 430
        /** Tests that reuse channel IDs start from nothing. */
        fun forgetFocus() { away = false; played = null; lastFocused = null; lastLive = null; lastTeam = null }
        /**
         * The card whose OK started the player, until it has focus again. Back from the player can focus the
         * page's first row before the entry runs, and that used to take the place of the game that played.
         */
        private var played by mutableStateOf<String?>(null)
        /** The page went inactive (the player opened) after [played] was set: the next focus is the way back. */
        private var away = false
        /** Called when the page stops being shown. */
        fun leftPage() { away = played != null; note("left played=$played") }
        /** The last focus decisions, for the remote journey's failure report (no names or ids beyond row keys). */
        val trail = java.util.concurrent.ConcurrentLinkedDeque<String>()
        fun note(line: String) { trail.addLast(line); while (trail.size > 20) trail.pollFirst() }
        /** The card to hand focus to on the next frames (see [MoveFocusHere]). */
        private var moveTo by mutableStateOf<String?>(null)
        /** Composed in each card: the one named by [moveTo] takes focus once it can. */
        @androidx.compose.runtime.Composable
        fun MoveFocusHere(key: String) {
            if (moveTo != key) return
            LaunchedEffect(key) {
                var done = false
                repeat(30) {
                    if (!done) {
                        done = runCatching { playedFocus.requestFocus() }.getOrDefault(false)
                        if (!done) androidx.compose.runtime.withFrameNanos { }
                    }
                }
                note("moved $key=$done")
                moveTo = null
            }
        }
        /** On the [played] card while there is one. */
        private val playedFocus = FocusRequester()
        /** Survives the Sport page leaving composition while a channel plays. */
        private var lastFocused by mutableStateOf<String?>(null)
        /** The live card last focused, for ▲ back into that row from below. */
        private var lastLive by mutableStateOf<String?>(null)
        /** The game card last focused, for ▲ back into that row from below. */
        private var lastTeam by mutableStateOf<String?>(null)
    }
}

/** The rows' data for [profileId] while Sport is shown ([active]); refreshed every 5 minutes. */
@Composable
internal fun rememberMinTvSportRows(liveVm: LiveViewModel, profileId: Long?, favorites: List<ChannelEntity>, active: Boolean,
    onPlay: (ChannelEntity, List<ChannelEntity>) -> Unit): MinTvSportRows {
    val swedishChannels = koinInject<tv.own.owntv.features.live.SwedishChannelStore>()
    val libraryContext by liveVm.homeLibraryContext.collectAsStateWithLifecycle()
    val libraryCount by liveVm.homeChannelCount.collectAsStateWithLifecycle()
    var channels by remember(profileId) { mutableStateOf(SportLiveRowMemory.get(profileId)) }
    LaunchedEffect(active, profileId, libraryContext, libraryCount) {
        if (!active || profileId == null || libraryContext.first != profileId) return@LaunchedEffect
        try {
            val rows = liveVm.homeSportsChannels("", favorites, profileId)
            val loaded = logicalSportChannels(rows, swedishChannels.choices(profileId)).take(48)
            if (liveVm.homeLibraryContext.value == libraryContext) { channels = loaded; SportLiveRowMemory.put(profileId, loaded) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }
    val broadcastersSeen = SportBroadcasterMemory.get(profileId)
    var broadcasters by remember(profileId) { mutableStateOf(broadcastersSeen) }
    val guide = rememberHomeDashboardGuide(liveVm, profileId, active, remember(channels, broadcasters) { (channels + broadcasters).map { it.homeEpgKey() } })

    // Followed teams: Min TV's (Färjestad …) and the upstream Sports settings' team picker alike.
    val teamStore = koinInject<SportsPreferences>()
    val teamRevision by teamStore.changes.collectAsStateWithLifecycle()
    var minTvTeams by remember(profileId) { mutableStateOf<List<String>>(emptyList()) }
    var remindGames by remember(profileId) { mutableStateOf(false) }
    LaunchedEffect(profileId, teamRevision) {
        val selection = try { profileId?.let { teamStore.read(it) } } catch (c: CancellationException) { throw c } catch (_: Exception) { null }
        minTvTeams = selection?.teamIds.orEmpty()
        remindGames = selection?.remindGames == true
    }
    val upstream by koinInject<tv.own.owntv.core.settings.SettingsRepository>().activeSportsConfig
        .collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.sports.SportsConfig())
    val epgDao = koinInject<tv.own.owntv.core.database.dao.EpgDao>()
    val watchData = koinInject<tv.own.owntv.core.sports.WatchData>()
    val liveChannels by rememberUpdatedState(channels)
    // The guide each channel really reads, as the cards above show it: a manual or automatic guide match
    // first, the playlist's own id second. Reading only the playlist id lost every game on a channel whose
    // guide comes from a match (TV4 Sport Live in many playlists): found in the guide, then no channel.
    val rowContext by liveVm.swedishRowContext.collectAsStateWithLifecycle()
    val custom = rowContext?.takeIf { it.profileId == profileId }?.custom
    val currentCustom by rememberUpdatedState(custom)
    // The reads below start again when the stored guide or its channel matches change, a few seconds after
    // the last change: keyed on the matches themselves, a guide sync that keeps rewriting them cancelled
    // every read before it finished, and Kommande stayed empty (owner's TV, 2027-01-01).
    val guideDb = koinInject<tv.own.owntv.core.database.OwnTVDatabase>()
    var guideRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        // Both flows start with the current state, which the first reads already see: only later changes
        // count, or the first reads were started again after 4 s and the row waited twice as long.
        kotlinx.coroutines.flow.merge(guideDb.invalidationTracker.createFlow("epg_programmes").drop(1),
            snapshotFlow { currentCustom?.epgMatches }.drop(1))
            .debounce(GUIDE_SETTLE_MS).collect { guideRevision++ }
    }
    val reader = remember(epgDao, watchData) {
        TeamOnChannels({ q, from, to -> epgDao.searchTitlesAscii(q, from, to, 500) },
            channels = { keys ->
                mergeGuideChannels(watchData.channelsForGuideKeys(keys),
                    liveChannelsByGuideKey(liveChannels, keys) { guideKeyOf(it, currentCustom) })
            },
            sportsGuide = { from, to -> sportsProgrammes(epgDao, liveChannels, from, to) { guideKeyOf(it, currentCustom) } })
    }
    // From the last read: back from the player the page is new, and an empty row until the guide is read
    // again sent the entry to the first channel card instead of the game that played.
    var games by remember(profileId) { mutableStateOf(SportTeamRowMemory.games(profileId)) }
    var lastGame by remember(profileId) { mutableStateOf<tv.own.owntv.core.database.entity.EpgProgrammeEntity?>(null) }
    var teamNames by remember(profileId) { mutableStateOf(SportTeamRowMemory.names(profileId)) }
    // Whether the guide has been read once for this profile (kept across visits): until then the rows say
    // they are reading, not that there is no game.
    var teamsRead by remember(profileId) { mutableStateOf(SportTeamRowMemory.read(profileId)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Also keyed on the live channels: the description search reads their guide, and on a first visit
    // they load after this starts. Without the key that search had no channels until the next refresh.
    val liveIds = channels.map { it.id }
    LaunchedEffect(profileId, minTvTeams, upstream.teams, active, liveIds, guideRevision) {
        if (!active) return@LaunchedEffect
        val teams = (minTvTeams.mapNotNull(SportsCatalog::team).map { if (it.sport == Sport.ICE_HOCKEY) GuideTeam.swedish(it) else GuideTeam.swedishFootball(it) } +
            upstream.teams.map { followed ->
                SportsCatalog.team(followed.id)?.takeIf { it.sport == Sport.ICE_HOCKEY }?.let(GuideTeam::swedish)
                    ?: GuideTeam(followed.key, followed.name, listOf(followed.abbreviation).filter { it.length >= 3 }, swedishHockey = false)
            }).distinctBy { it.id }
        while (true) {
            games = try { reader.read(teams).also { found ->
                lastGame = reader.lastGame
            } } catch (c: CancellationException) { throw c }
                catch (e: Exception) { games }
            teamNames = teams.map { it.name }
            SportTeamRowMemory.put(profileId, games, teamNames)
            teamsRead = true; SportTeamRowMemory.markRead(profileId)
            now = System.currentTimeMillis()
            delay(TeamOnChannels.REFRESH_MS)
        }
    }
    // How far the sports channels' guide reaches, read once their list is in: the teams' search above can
    // run before the live channels have loaded, and then had none to read.
    var reach by remember(profileId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(channels.map { it.id }, active, now, guideRevision) {
        if (active && channels.isNotEmpty()) reach = guideEnd(epgDao, channels) { guideKeyOf(it, currentCustom) }
    }
    // "Kommande på dina kanaler": the owner's sports still to come today and tomorrow, from the guide of
    // their sport channels and of the general channels that carry sport (SVT1 … TV12). Beta 9 showed only
    // what was on, so tomorrow's SHL game or tonight's darts had no card until it began.
    LaunchedEffect(active, profileId, libraryContext, libraryCount) {
        if (!active || profileId == null || libraryContext.first != profileId) return@LaunchedEffect
        try {
            val rows = BROADCASTER_SEARCHES.flatMap { liveVm.homeSportsChannels(it, emptyList(), profileId) }.distinctBy { it.id }
            val loaded = logicalBroadcasterChannels(rows, swedishChannels.choices(profileId))
            if (liveVm.homeLibraryContext.value == libraryContext) { broadcasters = loaded; SportBroadcasterMemory.put(profileId, loaded) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }
    var upcoming by remember(profileId) { mutableStateOf(SportBroadcasterMemory.upcoming(profileId)) }
    var upcomingRead by remember(profileId) { mutableStateOf(SportBroadcasterMemory.read(profileId)) }
    var liveMarks by remember { mutableStateOf(SportBroadcasterMemory.liveMarks) }
    // Booked pay-per-view slots: their names carry Tour de Ski and the darts sessions, which no Swedish
    // channel's guide lists (owner's TV, 2027-01-01).
    var ppvSlots by remember(profileId) { mutableStateOf(SportBroadcasterMemory.slots(profileId)) }
    LaunchedEffect(active, profileId, libraryContext, libraryCount, now) {
        if (!active || profileId == null || libraryContext.first != profileId) return@LaunchedEffect
        try {
            val loaded = liveVm.homePpvSlots(profileId)
            if (liveVm.homeLibraryContext.value == libraryContext) { ppvSlots = loaded; SportBroadcasterMemory.putSlots(profileId, loaded) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }
    LaunchedEffect(active, now, liveIds, broadcasters.map { it.id }, guideRevision, ppvSlots.map { it.id to it.name }) {
        if (!active) return@LaunchedEffect
        val own = (channels + broadcasters).distinctBy { it.id }
        if (own.isEmpty()) return@LaunchedEffect
        try {
            val at = System.currentTimeMillis()
            val custom = currentCustom
            val byKey = own.mapNotNull { ch -> guideKeyOf(ch, custom)?.let { it to ch } }.groupBy({ it.first }, { it.second })
            val until = tv.own.owntv.features.sports.MinTvSports.upcomingUntil(at)
            // What is on now is in these rows too, so a live mark on it counts.
            val rows = if (byKey.isEmpty()) emptyList() else epgDao.programmeSummariesForChannels(byKey.keys.toList(), at, until)
            if (rows.any { tv.own.owntv.features.sports.MinTvSports.liveMarked(it.title) }) { liveMarks = true; SportBroadcasterMemory.liveMarks = true }
            // Darts is not in any Swedish channel's guide (Viaplay Sport has none): its times come from
            // other countries' channels that list it, and the card plays the likely Swedish channel.
            val carriers = tv.own.owntv.features.sports.MinTvSports.dartsCarriers(channels)
            val dartsGuide = if (carriers.isEmpty()) emptyList() else
                (epgDao.searchTitlesAscii("dart", at - 8 * 3_600_000L, until, 300) + epgDao.searchTitlesAscii("pdc", at - 8 * 3_600_000L, until, 100))
                    .distinctBy { it.id }
            val own = tv.own.owntv.features.sports.MinTvSports.upcoming(rows, byKey, at, until, requireMark = liveMarks)
            // A session one of the owner's channels lists itself (TV10 on New Year's Day) is shown from there.
            val ownDarts = own.filter { it.teamId == "sport:DARTS" }
            val probable = tv.own.owntv.features.sports.MinTvSports.dartsSessions(dartsGuide, byKey.keys, carriers, at, until)
                .filter { s -> ownDarts.none { it.startMs < s.stopMs && s.startMs < it.stopMs } }
            // Booked slots to come: a session an own channel's guide lists too (TV10's darts) gets the slot as
            // another channel on that card, not a second card.
            val ppvComing = tv.own.owntv.features.sports.MinTvSports.ppvSessions(ppvSlots, at, until).filter { it.startMs > at }
            val merged = own.map { o ->
                val same = ppvComing.filter { p -> p.teamId.substringAfter(':') == o.teamId.substringAfter(':') && kotlin.math.abs(p.startMs - o.startMs) <= 20 * 60_000L }
                if (same.isEmpty()) o else o.copy(channels = (o.channels + same.flatMap { it.channels }).distinctBy { it.id })
            }
            val ppvOnly = ppvComing.filter { p -> own.none { o -> p.teamId.substringAfter(':') == o.teamId.substringAfter(':') && kotlin.math.abs(p.startMs - o.startMs) <= 20 * 60_000L } }
            val probableLeft = probable.filter { s -> ppvOnly.none { p -> p.startMs < s.stopMs && s.startMs < p.stopMs && p.teamId == "ppv:DARTS" } }
            upcoming = (merged + ppvOnly + probableLeft).sortedWith(tv.own.owntv.features.sports.MinTvSports.comingOrder)
            upcomingRead = true; SportBroadcasterMemory.markRead(profileId)
            SportBroadcasterMemory.putUpcoming(profileId, upcoming)
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) {
            // A failed read still ends "reading": the row then says what it knows.
            upcomingRead = true
        }
    }
    // "Remind me" on a game to come: the guide's own programme reminders, so the usual prompt (or switch)
    // comes up when the game starts, over whatever is on screen.
    val reminderManager = koinInject<tv.own.owntv.core.reminder.ReminderManager>()
    val reminders by remember(profileId, reminderManager) {
        profileId?.let { reminderManager.observe(it).loggingReadFailures("MinTvSportRows") } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    val lead by koinInject<tv.own.owntv.core.settings.SettingsRepository>().reminderLeadMinutes
        .collectAsStateWithLifecycle(tv.own.owntv.core.reminder.ReminderSchedule.DEFAULT_LEAD_MINUTES)
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("MinTvSportRows")
    val currentReminders by rememberUpdatedState(reminders)
    val currentLead by rememberUpdatedState(lead)
    val onRemind: (TeamBroadcast) -> Unit = remember(profileId, reminderManager) { { b ->
        val pid = profileId
        if (pid != null) scope.launch {
            val existing = b.reminderIn(currentReminders)
            if (existing != null) reminderManager.dismiss(existing.id)
            else b.channels.first().let { ch ->
                reminderManager.add(pid, ch.id, ch.name, ch.epgChannelId, b.title, b.startMs, b.stopMs, currentLead)
            }
            // Taken away while the team is watched: do not set it again by itself. Set again: forget that.
            runCatching { teamStore.setReminderSkipped(pid, b.reminderKey, skipped = existing != null, now = System.currentTimeMillis()) }
        }
    } }
    // "Bevaka laget": each read of the guide gives the followed teams' games to come a reminder. The
    // reminders are read from the database here, not the composed list, which starts empty.
    LaunchedEffect(profileId, remindGames, games) {
        val pid = profileId ?: return@LaunchedEffect
        if (!remindGames || games.isEmpty()) return@LaunchedEffect
        try {
            val now = System.currentTimeMillis()
            gamesToRemind(games, reminderManager.observe(pid).first(), teamStore.skippedReminders(pid), now).forEach { b ->
                val ch = b.channels.first()
                reminderManager.add(pid, ch.id, ch.name, ch.epgChannelId, b.title, b.startMs, b.stopMs, currentLead)
            }
        } catch (c: CancellationException) { throw c } catch (_: Exception) { }
    }
    // The cards' clock, ahead of the 5-minute guide read: a game turns Live when it starts and leaves the
    // row when it ends, not up to five minutes later.
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active, now) {
        clock = maxOf(now, System.currentTimeMillis())
        while (active) { delay(CLOCK_TICK_MS); clock = System.currentTimeMillis() }
    }
    val shown = remember(games, clock) { gamesOnAt(games, clock) }
    // The player either keeps the page composed but inactive, or takes its place: both count as leaving.
    LaunchedEffect(active) { if (!active) MinTvSportRows.leftPage() }
    DisposableEffect(Unit) { onDispose { MinTvSportRows.leftPage() } }
    val currentPlay by rememberUpdatedState(onPlay)
    // A sports card whose start has passed leaves the row (it is on now, in Live nu); a likely darts
    // session stays while on, as its channel has no guide to show it in Live nu.
    val coming = remember(upcoming, clock) { upcoming.filter { u -> u.startMs > clock || u.probable && u.live(clock) } }
    val ppvLive = remember(ppvSlots, clock) {
        tv.own.owntv.features.sports.MinTvSports.ppvSessions(ppvSlots, clock).filter { it.live(clock) }
    }
    return MinTvSportRows(channels, guide, shown, teamNames, clock, reach, lastGame, reminders, onRemind, coming, broadcasters, liveMarks, ppvLive,
        reading = active && channels.isNotEmpty() && !(upcomingRead && teamsRead)) { c, list -> currentPlay(c, list) }
}

private const val CLOCK_TICK_MS = 30_000L
/** How long the stored guide must be quiet before the rows read it again. */
private const val GUIDE_SETTLE_MS = 4_000L

/** The read [games] still to come or on at [at]: one that has ended leaves the row before the next read. */
internal fun gamesOnAt(games: List<TeamBroadcast>, at: Long): List<TeamBroadcast> =
    games.filter { it.stopMs > at }.let { if (it.size == games.size) games else it }

/** The live sports channels' programmes from [from] to [to], descriptions included (each read up to 600 rows). */
private suspend fun sportsProgrammes(epgDao: tv.own.owntv.core.database.dao.EpgDao, channels: List<ChannelEntity>, from: Long, to: Long,
    keyOf: (ChannelEntity) -> String?) =
    channels.take(12).mapNotNull(keyOf).distinct()
        .flatMap { key -> tv.own.owntv.core.coroutines.runCatchingCancellable { epgDao.upcoming(key, from, 600).first() }.getOrDefault(emptyList()) }
        .filter { it.startMs < to }

/** The latest stop in the stored guide of the first live sports channels (each read up to 600 rows ahead). */
private suspend fun guideEnd(epgDao: tv.own.owntv.core.database.dao.EpgDao, channels: List<ChannelEntity>,
    keyOf: (ChannelEntity) -> String?): Long? {
    val at = System.currentTimeMillis()
    return channels.take(6).mapNotNull(keyOf).distinct()
        .mapNotNull { key -> tv.own.owntv.core.coroutines.runCatchingCancellable { epgDao.upcoming(key, at, 600).first().lastOrNull()?.stopMs }.getOrNull() }
        .maxOrNull()
}

/** The last loaded live sports channels per profile, for an instant row on a revisit. In memory only. */
internal object SportLiveRowMemory {
    private val lists = java.util.concurrent.ConcurrentHashMap<Long, List<ChannelEntity>>()
    fun get(profile: Long?): List<ChannelEntity> = profile?.let { lists[it] }.orEmpty()
    fun put(profile: Long?, channels: List<ChannelEntity>) { if (profile != null) lists[profile] = channels }
    /** Tests that reuse profile IDs start from nothing. */
    fun clear() = lists.clear()
}

/** The general channels and the coming games last read for each profile, for an instant row on a revisit. In memory only. */
internal object SportBroadcasterMemory {
    private val lists = java.util.concurrent.ConcurrentHashMap<Long, List<ChannelEntity>>()
    private val games = java.util.concurrent.ConcurrentHashMap<Long, List<TeamBroadcast>>()
    fun get(profile: Long?): List<ChannelEntity> = profile?.let { lists[it] }.orEmpty()
    fun put(profile: Long?, channels: List<ChannelEntity>) { if (profile != null) lists[profile] = channels }
    fun upcoming(profile: Long?): List<TeamBroadcast> = profile?.let { games[it] }.orEmpty()
    fun putUpcoming(profile: Long?, list: List<TeamBroadcast>) { if (profile != null) games[profile] = list }
    private val slotLists = java.util.concurrent.ConcurrentHashMap<Long, List<ChannelEntity>>()
    fun slots(profile: Long?): List<ChannelEntity> = profile?.let { slotLists[it] }.orEmpty()
    fun putSlots(profile: Long?, list: List<ChannelEntity>) { if (profile != null) slotLists[profile] = list }
    private val readProfiles = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    fun read(profile: Long?): Boolean = profile != null && profile in readProfiles
    fun markRead(profile: Long?) { if (profile != null) readProfiles += profile }
    /** The stored guide was seen marking live broadcasts ("ᴸᶦᵛᵉ"). */
    @Volatile var liveMarks = false
    /** Tests that reuse profile IDs start from nothing. */
    fun clear() { lists.clear(); games.clear(); slotLists.clear(); readProfiles.clear(); liveMarks = false }
}

/** The followed teams' games and names last read for each profile, kept while a channel plays. */
internal object SportTeamRowMemory {
    private class Row(val games: List<TeamBroadcast>, val names: List<String>?)
    private val rows = java.util.concurrent.ConcurrentHashMap<Long, Row>()
    fun games(profile: Long?): List<TeamBroadcast> = profile?.let { rows[it] }?.games.orEmpty()
    fun names(profile: Long?): List<String>? = profile?.let { rows[it] }?.names
    fun put(profile: Long?, games: List<TeamBroadcast>, names: List<String>?) { if (profile != null) rows[profile] = Row(games, names) }
    private val readProfiles = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    fun read(profile: Long?): Boolean = profile != null && profile in readProfiles
    fun markRead(profile: Long?) { if (profile != null) readProfiles += profile }
    /** Tests that reuse profile IDs start from nothing. */
    fun clear() { rows.clear(); readProfiles.clear() }
}

/** "Today 19:00", "Tomorrow 19:00", "Tue 2 Dec 19:00" in Stockholm time, as the fixture cards say it. */
@Composable
internal fun broadcastWhen(startMs: Long, now: Long): String {
    val date = when (broadcastDay(startMs, now)) {
        BroadcastDay.TODAY -> stringResource(R.string.mintv_today)
        BroadcastDay.TOMORROW -> stringResource(R.string.mintv_tomorrow)
        BroadcastDay.OTHER -> stockholmDate(startMs)
    }
    return stringResource(R.string.mintv_fixture_time, date, stockholmTime(startMs))
}

/** Which day [broadcastWhen] names for [startMs] seen at [now]: by the Stockholm calendar, not UTC. */
internal enum class BroadcastDay { TODAY, TOMORROW, OTHER }
internal fun broadcastDay(startMs: Long, now: Long): BroadcastDay = when (stockholmDay(startMs)) {
    stockholmDay(now) -> BroadcastDay.TODAY
    stockholmDay(now).plusDays(1) -> BroadcastDay.TOMORROW
    else -> BroadcastDay.OTHER
}

/** The guide id [channel] reads, as Home's cards and the Guide read it: its guide match first, its own id second. */
internal fun guideKeyOf(channel: ChannelEntity, custom: tv.own.owntv.core.customize.SectionCustomizations?): String? =
    (custom?.epgMatchResolver?.epgIdFor(channel) ?: channel.epgChannelId)
        ?.trim()?.lowercase(java.util.Locale.ROOT)?.takeIf { it.isNotEmpty() }

/** The already-loaded live sports [channels] reading each of [keys], by [keyOf]. */
internal fun liveChannelsByGuideKey(channels: List<ChannelEntity>, keys: Set<String>, keyOf: (ChannelEntity) -> String?): Map<String, List<ChannelEntity>> =
    channels.mapNotNull { ch -> keyOf(ch)?.takeIf { it in keys }?.let { it to ch } }.groupBy({ it.first }, { it.second })

/** Both lookups per guide id, each channel once, the library's order first. */
internal fun mergeGuideChannels(a: Map<String, List<ChannelEntity>>, b: Map<String, List<ChannelEntity>>): Map<String, List<ChannelEntity>> =
    (a.keys + b.keys).associateWith { key -> (a[key].orEmpty() + b[key].orEmpty()).distinctBy { it.id } }

