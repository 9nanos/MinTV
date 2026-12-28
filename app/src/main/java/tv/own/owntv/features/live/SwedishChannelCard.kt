package tv.own.owntv.features.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.tv.material3.*
import tv.own.owntv.R
import tv.own.owntv.features.home.*
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.mpx

/** The stored guide has no programme artwork contract. Never substitute an unrelated photo. */
@Composable
internal fun SwedishChannelCard(label: String, quality: ChannelQuality, info: SwedishRowInfo?, at: Long,
    onPlay: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, favorite: Boolean = false) {
    val current = info?.at(at)
    val time = rememberSystemTimeFormatter()
    Button(onClick = onPlay, modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(6.mpx),
        shape = ButtonDefaults.shape(RoundedCornerShape(12.mpx)),
        colors = ButtonDefaults.colors(containerColor = MinTvCard, contentColor = Color.White,
            focusedContainerColor = MinTvCardFocused, focusedContentColor = Color.White),
        border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(tvFocusWidth, tvFocusColor))),
        scale = ButtonDefaults.scale(focusedScale = 1f)) {
        // Redesign 2026-12-21: a small card, logo beside the programme, so a whole collection (14
        // channels, sport up to 25) fits on one screen. Next is in the guide; the title gets the room.
        Row(Modifier.fillMaxWidth().padding(6.mpx), horizontalArrangement = Arrangement.spacedBy(12.mpx),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.mpx).background(MinTvLogoWell, RoundedCornerShape(12.mpx)), contentAlignment = Alignment.Center) {
                ChannelLogoTile(current?.logo, Modifier.size(50.mpx), fill = Color.Transparent) {
                    TvText(label, size = TvType.Label, bold = true, lines = 2)
                }
                if (favorite) {
                    val favoriteLabel = stringResource(R.string.mintv_favorites_title)
                    tv.own.owntv.ui.components.OwnTVIconRaster(tv.own.owntv.ui.components.OwnTVIcon.STAR,
                        MinTvTeal, Modifier.align(Alignment.TopStart).padding(2.mpx).size(18.mpx).semantics { contentDescription = favoriteLabel }, filled = true)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.mpx)) {
                TvText(current?.now?.title?.let(GuideTitles::display) ?: if (compact) label else stringResource(R.string.v016_guide_missing_short),
                    // Two lines for what is on (owner, 2026-12-21), always reserved: a late guide entry must
                    // not change the card's size (PerformanceJourneyTest TV_LATE_GUIDE).
                    size = TvType.Body, bold = true, lines = if (compact) 1 else 2, minLines = if (compact) 1 else 2)
                // The chosen quality stays visible (a manual UHD pick must show), in the meta line.
                val qualityTag = if (quality != ChannelQuality.UNKNOWN && !compact) stringResource(R.string.mintv_v08_separator) + quality.name else null
                // A regional service (SVT1 Värmland) has the national logo, so its region leads the line in
                // the accent; on the beta the two SVT1 cards looked the same.
                val region = swedishRegion(label)
                TvText((region ?: label) + qualityTag.orEmpty() + current?.now?.let {
                    stringResource(R.string.mintv_v08_separator) + stringResource(R.string.content_live_time_range_plain, time(it.startMs), time(it.stopMs))
                }.orEmpty(), size = TvType.Meta, color = if (region != null) tv.own.owntv.ui.theme.stageAccent.accent else MinTvMuted, lines = 1, bold = region != null)
                // The bar's room is kept while the guide is missing, so a guide arriving never moves the card.
                Box(Modifier.fillMaxWidth().height(4.mpx)) {
                    current?.now?.let { programme -> ProgrammeProgress(programme.progress(at), Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
