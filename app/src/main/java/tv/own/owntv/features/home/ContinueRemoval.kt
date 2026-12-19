package tv.own.owntv.features.home

import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind

/**
 * "Remove from Continue watching": what to delete, and what the rows look like straight afterwards.
 * Pure, so the rules are tested without Room or Compose.
 *
 * Removal goes through Core's existing user-data deletions (the same ones "Remove from history" in
 * Movies / Series uses): a movie loses its history row and resume position; a show loses its history
 * and every episode's resume position, because Home's rows and the Continue chip are built from those
 * episode rows and a show with any left would come straight back.
 */
internal sealed interface ContinueRemovalTarget {
    data class Movie(val movieId: Long) : ContinueRemovalTarget
    /** [seriesId] may be unknown (Core's launcher item carries only episode ids); it is then looked up. */
    data class Series(val episodeId: Long, val seriesId: Long?) : ContinueRemovalTarget
}

internal object ContinueRemoval {

    /** A launcher card ([HomeContinuationRow]). Live entries are not continuation history. */
    fun target(item: LauncherContinuationItem): ContinueRemovalTarget? = target(item.kind, item.sourceItemId)

    /** The card's watched item ([LauncherContinuationItem.sourceItemId]), not a NEXT item's target episode. */
    fun target(kind: LauncherContinuationKind, sourceItemId: Long): ContinueRemovalTarget? = when {
        sourceItemId <= 0 -> null
        kind == LauncherContinuationKind.MOVIE -> ContinueRemovalTarget.Movie(sourceItemId)
        kind == LauncherContinuationKind.EPISODE -> ContinueRemovalTarget.Series(sourceItemId, null)
        else -> null
    }

    /** A Home "Fortsätt titta" card. */
    fun target(item: SmartResume): ContinueRemovalTarget? = when (item.kind) {
        SmartResumeKind.MOVIE -> ContinueRemovalTarget.Movie(item.itemId).takeIf { item.itemId > 0 }
        SmartResumeKind.EPISODE -> ContinueRemovalTarget.Series(item.itemId, item.seriesId?.takeIf { it > 0 }).takeIf { item.itemId > 0 }
    }

    /** The top-bar Continue chip. The last channel is not something to remove. */
    fun target(chip: ContinueTarget): ContinueRemovalTarget? = when (chip.kind) {
        ContinueKind.MOVIE -> ContinueRemovalTarget.Movie(chip.movieId).takeIf { chip.movieId > 0 }
        ContinueKind.EPISODE -> ContinueRemovalTarget.Series(chip.episodeId, chip.seriesId.takeIf { it > 0 })
            .takeIf { chip.episodeId > 0 || chip.seriesId > 0 }
        ContinueKind.LIVE -> null
    }

    /** Hide the removed card at once, before the background deletion and reload finish. */
    fun without(state: HomeUiState, stableKey: String): HomeUiState = state.copy(
        continueMovies = state.continueMovies.filterNot { it.stableKey == stableKey },
        continueSeries = state.continueSeries.filterNot { it.stableKey == stableKey },
    )

    fun without(snapshot: SmartHomeSnapshot, key: String): SmartHomeSnapshot = snapshot.copy(
        heroResume = snapshot.heroResume?.takeUnless { it.key == key },
        resumes = snapshot.resumes.filterNot { it.key == key },
    )

    /**
     * Where focus lands once [removed] has left [before]: the next card, else the previous one, else
     * null (the row is gone and focus moves to the next row).
     */
    fun focusAfter(removed: String, before: List<String>): String? {
        val after = before.filterNot { it == removed }
        if (after.isEmpty()) return null
        return smartFocusKey(removed, before, after)
    }
}

/**
 * A hold-OK action for [item], or null when [enabled] is false. Built here rather than with an inline
 * `if (…) ({ … }) else null` in the screens: inside the shell's very large content lambda that shape made
 * R8's output fail ART verification (VerifyError, "type Conflict unexpected as arg to if-eqz").
 */
internal fun <T> holdAction(enabled: Boolean, item: T, open: (T) -> Unit): (() -> Unit)? =
    if (enabled) ({ open(item) }) else null
