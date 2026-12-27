package tv.own.owntv.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import coil3.compose.AsyncImage
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.metadata.VodTitles
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.theme.mpx

/** The scene's fixed height in design pixels: the top of Movies/Series, above the shelves. */
internal const val VOD_SCENE_HEIGHT = 220

/**
 * The redesign's scene (2026-12-21): the top of Movies and Series shows the card that has focus, so
 * moving along a shelf changes the picture above it. One image (the title's wide still, or its poster from
 * the shelf's cache), beside its title and facts: no blur, no backdrop decoding, no animation, so a press on the
 * remote costs one recomposition of this box. Screen readers already hear the focused card itself.
 */
@Composable
internal fun VodScene(card: DiscoveryCard?, shelf: String?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(VOD_SCENE_HEIGHT.mpx).clearAndSetSemantics { }.testTag("vod-scene"),
        horizontalArrangement = Arrangement.spacedBy(36.mpx), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
            if (shelf != null) TvText(shelf.uppercase(), size = TvType.Meta, color = tv.own.owntv.ui.theme.stageAccent.accent, bold = true, lines = 1)
            TvText(card?.let { VodTitles.display(it.name) }.orEmpty(), size = TvType.Headline, bold = true, lines = 2)
            vodSceneFacts(card)?.let { TvText(it, size = TvType.Body, color = MinTvMuted, lines = 1) }
        }
        // A wide still when the title has one (TMDB w780 or the provider's), else the shelf's poster.
        val backdrop = card?.backdrop?.takeIf { it.isNotBlank() }
        val image = backdrop ?: card?.poster?.takeIf { it.isNotBlank() }
        // No picture at all (no film data, no poster): no empty plate either.
        if (image != null) Box(Modifier.fillMaxHeight().aspectRatio(if (backdrop != null) 16f / 9f else 2f / 3f).clip(RoundedCornerShape(16.mpx)).background(MinTvCard)) {
            AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().fillMaxHeight())
        }
    }
}

/** "2024 · ★ 7,6": year and rating, whichever the card has; null when it has neither. */
@Composable
private fun vodSceneFacts(card: DiscoveryCard?): String? {
    card ?: return null
    val parts = listOfNotNull(card.year?.toString(), card.rating?.takeIf { it > 0 }?.let { "★ " + vodRating(it) })
    return parts.takeIf { it.isNotEmpty() }?.joinToString(androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.mintv_v08_separator))
}
