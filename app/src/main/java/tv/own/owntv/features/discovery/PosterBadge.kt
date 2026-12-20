package tv.own.owntv.features.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.home.TvType
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/**
 * The one context mark a poster can carry (Levande hyllor, step 2; roadmap F1): "Ny" for a title that came in
 * since the profile's last visit, "Nytt avsnitt" or "3 nya" for a followed series that gained episodes. Never
 * both: a followed title is not new to you.
 */
internal sealed interface PosterBadge {
    data object New : PosterBadge
    data class NewEpisodes(val count: Int) : PosterBadge
}

internal object PosterBadges {
    /** "Ny" goes after a week, whatever the visit window says. */
    const val NEW_FOR_MS = 7L * 24 * 60 * 60_000
    /** Providers stamp a little ahead of the clock; past a day ahead the date is wrong, not new. */
    private const val FUTURE_SLACK_MS = 24L * 60 * 60_000

    /**
     * [addedAt] is the provider's stamp (seconds or millis); for a series it moves when episodes are added.
     * [lastWatched] is when the profile last watched the title (null: never), [since] the start of the visit
     * window ([VisitWindow.since]), [newEpisodes] the cached episodes that aired after [lastWatched].
     */
    fun of(type: MetadataType, addedAt: Long?, completed: Boolean, since: Long?, now: Long, lastWatched: Long?, newEpisodes: Int = 0): PosterBadge? {
        val added = addedAt?.takeIf { it > 0 }?.let(VisitWindow::millis)?.takeIf { it <= now + FUTURE_SLACK_MS }
        if (lastWatched != null) {
            return if (type == MetadataType.TV && added != null && added > lastWatched) PosterBadge.NewEpisodes(maxOf(newEpisodes, 1)) else null
        }
        if (completed || since == null || added == null) return null
        return if (added > since && now - added <= NEW_FOR_MS) PosterBadge.New else null
    }
}

/** The mark in the poster's top right corner: 18 px, no animation, clear of the rating chip on the left. */
@Composable
internal fun BoxScope.PosterBadgeChip(badge: PosterBadge) {
    val accent = stageAccent
    val text = when (badge) {
        PosterBadge.New -> stringResource(R.string.mintv_badge_new)
        is PosterBadge.NewEpisodes -> if (badge.count > 1) pluralStringResource(R.plurals.mintv_badge_new_episodes, badge.count, badge.count)
            else stringResource(R.string.mintv_badge_new_episode)
    }
    // "Ny" on the status green with near-black ink (no token: the green is light in both themes); episodes in
    // the user's accent with its own ink.
    val (fill, ink) = if (badge == PosterBadge.New) StageColors.Ok to Color(0xFF090F1C) else accent.accent to accent.onAccent
    Text(
        text,
        style = stageText(TvType.Label, 800),
        color = ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.TopEnd).padding(12.mpx)
            .background(fill, RoundedCornerShape(6.mpx)).padding(horizontal = 8.mpx, vertical = 2.mpx),
    )
}
