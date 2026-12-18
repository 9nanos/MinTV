package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import tv.own.owntv.core.coroutines.loggingFailures
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.i18n.SupportedLocale
import tv.own.owntv.core.i18n.SupportedLocales
import java.util.Locale

/**
 * Thin ViewModel for the in-app language picker. [LocaleStore] owns persistence and process-level
 * locale application; this only exposes the current tag, English-name-sorted picker rows, and a write entry point.
 */
class LanguageSettingsViewModel(
    private val localeStore: LocaleStore,
) : ViewModel() {
    // viewModelScope with a logging exception handler: a failing database, Core or network call in
    // one of the launches below is logged instead of crashing the app. Same job, so leaving the
    // screen still cancels the work.
    private val scope = viewModelScope.loggingFailures("LanguageSettingsViewModel")


    val currentTag: StateFlow<String> = localeStore.currentTag

    /** Packaged + picker-visible catalogue rows, A–Z by English name. System default is not in this list. */
    val pickerRows: List<SupportedLocale> =
        SupportedLocales.pickerRows.sortedBy { it.englishName.lowercase(Locale.ROOT) }

    fun setLocale(tag: String) {
        scope.launch { localeStore.set(tag) }
    }
}
