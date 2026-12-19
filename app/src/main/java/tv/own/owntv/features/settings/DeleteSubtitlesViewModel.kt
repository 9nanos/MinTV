package tv.own.owntv.features.settings

import tv.own.owntv.core.coroutines.loggingFailures
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.core.coroutines.launchCatching

private const val TAG = "DeleteSubtitlesVM"

/** Backs the "Delete subtitles" screen: downloaded subs per Movies/Series, with delete. */
class DeleteSubtitlesViewModel(
    private val controller: SubtitleController,
) : ViewModel() {
    /** Logs a failure left uncaught in a launch instead of taking the app down (B17). */
    private val scope = viewModelScope.loggingFailures("DeleteSubtitlesViewModel")


    enum class Section(val mediaType: String) {
        MOVIES("MOVIE"), SERIES("SERIES")
    }

    private val _section = MutableStateFlow(Section.MOVIES)
    val section: StateFlow<Section> = _section.asStateFlow()

    private val _items = MutableStateFlow<List<LinkedSubtitle>>(emptyList())
    val items: StateFlow<List<LinkedSubtitle>> = _items.asStateFlow()

    /** Counts per section for the toggle labels + empty states. */
    private val _movieCount = MutableStateFlow(0)
    val movieCount: StateFlow<Int> = _movieCount.asStateFlow()
    private val _seriesCount = MutableStateFlow(0)
    val seriesCount: StateFlow<Int> = _seriesCount.asStateFlow()

    init { refresh() }

    fun selectSection(section: Section) {
        _section.value = section
        reloadItems()
    }

    fun deleteOne(item: LinkedSubtitle) {
        scope.launchCatching(TAG) {
            controller.deleteCached(item.cacheId)
            refresh()
        }
    }

    fun deleteAll() {
        scope.launchCatching(TAG) { controller.deleteAllDownloads(); refresh() }
    }

    fun deleteAllMovies() {
        scope.launchCatching(TAG) { controller.deleteAllForType(Section.MOVIES.mediaType); refresh() }
    }

    fun deleteAllSeries() {
        scope.launchCatching(TAG) { controller.deleteAllForType(Section.SERIES.mediaType); refresh() }
    }

    private fun refresh() {
        scope.launchCatching(TAG) {
            _movieCount.value = controller.downloadsForType(Section.MOVIES.mediaType).size
            _seriesCount.value = controller.downloadsForType(Section.SERIES.mediaType).size
            reloadItems()
        }
    }

    private fun reloadItems() {
        scope.launchCatching(TAG) { _items.value = controller.downloadsForType(_section.value.mediaType) }
    }
}
