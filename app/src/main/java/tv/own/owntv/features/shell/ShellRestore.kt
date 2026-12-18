package tv.own.owntv.features.shell

import tv.own.owntv.core.nav.MainSection

/**
 * What the shell keeps across process death (the system killing the app in the background): the
 * selected top-level section, so the app comes back on the tab it was left on rather than on Home.
 * Stored by enum name in the Activity's saved state through [ShellViewModel]'s SavedStateHandle.
 */
internal object ShellRestore {
    const val SECTION_KEY = "shell_selected_section"
    const val BEFORE_SETTINGS_KEY = "shell_section_before_settings"

    /** The saved section, or [fallback] when nothing was saved or the name is no longer a section. */
    fun section(saved: String?, fallback: MainSection): MainSection =
        saved?.let { name -> MainSection.entries.firstOrNull { it.name == name } } ?: fallback
}

/** What an app-icon (ACTION_MAIN) entry does to the shell; see [appEntryAction]. */
internal enum class AppEntryAction { NONE, KEEP_RESTORED, RESET_TO_HOME }

/**
 * A recreated Activity (configuration change, or process restore) still carries the launcher's
 * ACTION_MAIN intent, so its first entry signal is not a new visit from the app icon: it keeps the
 * restored section, player and focus. Every other app-icon entry resets to Home, as before.
 */
internal fun appEntryAction(normalAppEntry: Int, recreated: Boolean, firstRun: Boolean): AppEntryAction = when {
    normalAppEntry <= 0 -> AppEntryAction.NONE
    recreated && firstRun -> AppEntryAction.KEEP_RESTORED
    else -> AppEntryAction.RESET_TO_HOME
}
