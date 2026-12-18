package tv.own.owntv.features.more

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

/**
 * One film or show card on More › Favourites. Typed up front so the page never has to cast an
 * untyped list item back to [MovieEntity] / [SeriesEntity] (a hard cast there crashed on anything else).
 */
internal data class FavouriteVod(
    val type: MediaType,
    val id: Long,
    val name: String,
    val posterUrl: String?,
) {
    val isMovie: Boolean get() = type == MediaType.MOVIE

    /** LazyRow key: unique per type, so a film and a show with the same id never collide. */
    val key: String get() = type.name + id
}

/** The film/show cards to draw, films first, as the page always drew them. */
internal fun favouriteVodRows(
    movies: List<MovieEntity>,
    series: List<SeriesEntity>,
    showMovies: Boolean,
    showSeries: Boolean,
): List<FavouriteVod> {
    val m = if (showMovies) movies.map { FavouriteVod(MediaType.MOVIE, it.id, it.name, it.posterUrl) } else emptyList()
    val s = if (showSeries) series.map { FavouriteVod(MediaType.SERIES, it.id, it.name, it.posterUrl) } else emptyList()
    return m + s
}
