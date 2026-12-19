package tv.own.owntv.features.search

import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.CategoryEntity

/**
 * The provider category ids a profile may not see, per section — built once per profile (and again
 * only when its categories, Customize hides, locks or kids flag change), never looked up per result.
 */
data class HiddenSearchCategories(
    val live: Set<Long> = emptySet(),
    val movie: Set<Long> = emptySet(),
    val series: Set<Long> = emptySet(),
) {
    val isEmpty: Boolean get() = live.isEmpty() && movie.isEmpty() && series.isEmpty()

    companion object {
        val NONE = HiddenSearchCategories()

        /**
         * The same rule the browse tabs use: a category the user hid in Customize, a locked category the
         * PIN has not opened this session (the visible customizations fold those into the hidden set,
         * and [SectionCustomizations.sealedCategoryIds] names them by id), and on a kids profile every
         * adult provider category ([AdultCategoryClassifier]).
         */
        fun of(
            isKids: Boolean,
            liveCategories: List<CategoryEntity>,
            liveCust: SectionCustomizations,
            movieCategories: List<CategoryEntity>,
            movieCust: SectionCustomizations,
            seriesCategories: List<CategoryEntity>,
            seriesCust: SectionCustomizations,
        ): HiddenSearchCategories = HiddenSearchCategories(
            live = section(liveCategories, liveCust, isKids),
            movie = section(movieCategories, movieCust, isKids),
            series = section(seriesCategories, seriesCust, isKids),
        )

        private fun section(categories: List<CategoryEntity>, cust: SectionCustomizations, isKids: Boolean): Set<Long> =
            AdultCategoryClassifier.hiddenCategoryIds(categories, cust.hiddenCategories, isKids) + cust.sealedCategoryIds
    }
}

/**
 * Drops every search row filed under a category the profile has hidden or locked — channels, films,
 * series and the guide programmes (by the channel that shows them). Core's typed search already applies
 * the same rule; this is the app's guarantee for every list on the Search page, curated ones included.
 */
object SearchCategoryFilter {
    fun apply(results: SearchResults, hidden: HiddenSearchCategories): SearchResults {
        if (hidden.isEmpty || results.isEmpty) return results
        return SearchResults(
            channels = results.channels.filter { visible(it.channel.categoryId, hidden.live) },
            movies = results.movies.filter { visible(it.categoryId, hidden.movie) },
            series = results.series.filter { visible(it.categoryId, hidden.series) },
            programmes = results.programmes.filter { visible(it.channel.categoryId, hidden.live) },
        )
    }

    /** True when an item in [categoryId] may be shown; an item without a category is never hidden by one. */
    fun visible(categoryId: Long?, hidden: Set<Long>): Boolean = categoryId == null || categoryId !in hidden
}
