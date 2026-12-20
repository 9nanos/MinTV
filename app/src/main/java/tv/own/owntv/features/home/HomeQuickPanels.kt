package tv.own.owntv.features.home

import tv.own.owntv.features.live.source.logicalChannelKeys
import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.theme.mpx
import java.text.NumberFormat
import androidx.compose.ui.platform.LocalConfiguration

/** Supporting strips, not independent dashboard panels. Evidence/actions keep their existing owners. */
@Composable
internal fun HockeyQuickCard(game: SportFixture?, now: Long, channel: String?, watch: Boolean,
    teams: String, onOpen: () -> Unit, modifier: Modifier = Modifier, cachedAt: Long? = null, manual: Boolean = false, epgTime: Boolean = false, onDetails: () -> Unit = onOpen, hero: Boolean = false,
    onChooseChannel: (() -> Unit)? = null, probable: Boolean = false, onAir: Boolean = false, hideScores: Boolean = false) {
    if (hero && game != null) {
        // C1: the matchday hero is the match card itself. OK opens the match; only a verified
        // channel ([watch]) gets the separate watch button, so an uncertain channel never plays.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
            MatchScorecard(game, now, hideScores, favorite = false, broadcaster = channel, onClick = onDetails, onWatch = onOpen.takeIf { watch },
                modifier = Modifier.fillMaxWidth(), onAir = onAir, probable = probable,
                cardModifier = modifier.testTag("smart-hero-match").then(if (onChooseChannel != null) Modifier.logicalChannelKeys(onDetails, { onChooseChannel() }) else Modifier))
            if (onChooseChannel != null) TvText(stringResource(R.string.v016_sport_hold_channel), size = TvType.Meta, color = MinTvMuted, lines = 1)
        }
        return
    }
    if (hero) {
        Column(Modifier.fillMaxWidth().heightIn(min = 252.mpx)
            .background(Brush.horizontalGradient(listOf(Color(0xFF17352E), Color(0xFF15282C))), RoundedCornerShape(20.mpx)).padding(24.mpx),
            verticalArrangement = Arrangement.spacedBy(6.mpx)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TvText(game?.competition?.name ?: stringResource(R.string.mintv_my_hockey), size = TvType.Meta, color = MinTvTeal, bold = true)
                game?.let { TvText(fixtureWhen(it, now), size = 21, color = MinTvMuted, lines = 1) }
            }
            TvText(game?.let { pairLabel(it) } ?: teams.ifBlank { stringResource(R.string.mintv_choose_teams) }, size = 48, bold = true, lines = 2)
            TvText(channel?.let { if (probable) stringResource(R.string.mintv_probable_channel, it) else it } ?: stringResource(R.string.mintv_v08_channel_unconfirmed), size = 20, color = MinTvMuted, lines = 1)
            if (manual && channel != null) TvText(stringResource(R.string.mintv_hockey_manual_evidence), size = TvType.Meta, color = MinTvMuted, lines = 1)
            if (epgTime) TvText(stringResource(R.string.mintv_hockey_epg_time), size = TvType.Meta, color = MinTvMuted, lines = 1)
            val primary = if (watch) onOpen else onDetails
            Row(horizontalArrangement = Arrangement.spacedBy(18.mpx), verticalAlignment = Alignment.CenterVertically) {
                SmartAction(stringResource(if (watch) R.string.mintv_watch_match else if (game != null) R.string.mintv_v0111_match_details else R.string.mintv_v011_browse_hockey), primary,
                    modifier.then(if (game != null && onChooseChannel != null) Modifier.logicalChannelKeys(primary, { onChooseChannel() }) else Modifier), primary = true)
                if (game != null && onChooseChannel != null) TvText(stringResource(R.string.v016_sport_hold_channel), size = TvType.Meta, color = MinTvMuted, lines = 2)
            }
        }
        return
    }
    val imminent = game != null && game.faceoff - now in -3 * 60 * 60_000L..12 * 60 * 60_000L
    Row(Modifier.fillMaxWidth().background(if (imminent) MinTvSelectedSurface else HomeSurfaceColor, RoundedCornerShape(HomeRadius))
        .padding(end = if (watch) 14.mpx else 0.mpx),
        horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
    HomeSurface(onDetails, modifier.weight(1f).heightIn(min = (if (hero) 252 else 128).mpx), highlighted = imminent) {
    Row(Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(18.mpx), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.mpx)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.mpx)) {
                TvText(if (hero && game != null) game.competition.name else stringResource(R.string.mintv_my_hockey), Modifier.weight(1f), size = TvType.Label, color = MinTvTeal, bold = true, lines = 1)
                game?.let { TvText(fixtureWhen(it, now), size = TvType.Label, color = MinTvMuted, lines = 1) }
            }
            TvText(game?.let { pairLabel(it) } ?: teams.ifBlank { stringResource(R.string.mintv_choose_teams) }, size = if (hero) 52 else 22, bold = true, lines = if (hero) 2 else 1)
            TvText(channel ?: stringResource(if (game == null) R.string.mintv_v08_no_fixture else R.string.mintv_v08_channel_unconfirmed),
                size = TvType.Meta, color = if (channel == null) MinTvMuted else MinTvTeal, lines = 1)
            val evidence = buildList {
                if (epgTime) add(stringResource(R.string.mintv_hockey_epg_time))
                if (manual && channel != null) add(stringResource(R.string.mintv_hockey_manual_evidence))
                cachedAt?.let { add(stringResource(R.string.mintv_cached_updated, updateLabel(it, now))) }
            }
            if (evidence.isNotEmpty()) TvText(evidence.joinToString(stringResource(R.string.mintv_v08_separator)), size = TvType.Label, color = MinTvMuted, lines = 1)
        }
    }
    }
    if (watch) DashboardAction(stringResource(R.string.mintv_watch_match), onOpen, compact = true)
    }
}

@Composable
internal fun TwitchQuickCard(state: TwitchState, onOpen: () -> Unit, modifier: Modifier = Modifier, authenticated: Boolean = true) {
    // One compact tile in Home's apps row: two lines, so the resume row stays above the fold.
    HomeSurface(onOpen, modifier.testTag("twitch-app-entry").fillMaxWidth(), surfaceColor = Color(0xFF221D32)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            tv.own.owntv.ui.components.OwnTVIcon(tv.own.owntv.ui.components.OwnTVIcon.HEADPHONES, Color(0xFFC1A8EE), Modifier.size(30.mpx))
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
                    TvText(stringResource(R.string.mintv_ohnepixel), Modifier.weight(1f, fill = false), size = TvType.Meta, bold = true, lines = 1)
                    val status = when {
                        state is TwitchState.Live -> stringResource(R.string.mintv_v08_live) + stringResource(R.string.mintv_v08_separator) + stringResource(R.string.mintv_v08_viewers,
                            NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(state.viewers))
                        !authenticated && state == TwitchState.Unavailable -> stringResource(R.string.mintv_v011_signed_out)
                        state == TwitchState.Offline -> stringResource(R.string.mintv_twitch_offline)
                        else -> stringResource(R.string.mintv_companion_unavailable)
                    }
                    TvText(status, size = TvType.Label, color = if (state is TwitchState.Live) MinTvTeal else MinTvMuted, lines = 1)
                }
                if (state is TwitchState.Live) TvText(state.title, size = TvType.Meta, lines = 1)
                else TvText(stringResource(R.string.mintv_twitch_open_app), size = TvType.Meta, color = MinTvTeal, bold = true, lines = 1)
            }
        }
    }
}
