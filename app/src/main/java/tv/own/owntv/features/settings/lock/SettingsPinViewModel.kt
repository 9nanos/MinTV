package tv.own.owntv.features.settings.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import tv.own.owntv.core.coroutines.loggingFailures
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsPinLock
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.activeSettingsPinLock

/** The active profile's Settings lock, and Settings › App › Settings lock's changes to it. */
class SettingsPinViewModel(private val settings: SettingsRepository) : ViewModel() {
    // viewModelScope with a logging exception handler: a failing database, Core or network call in
    // one of the launches below is logged instead of crashing the app. Same job, so leaving the
    // screen still cancels the work.
    private val scope = viewModelScope.loggingFailures("SettingsPinViewModel")


    val lock: StateFlow<SettingsPinLock> = settings.activeSettingsPinLock()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SettingsPinLock())

    /** A new PIN turns the lock on (or changes it); null turns it off. */
    fun setPin(pin: String?) = edit { settings.setSettingsLockPin(it, pin) }

    fun setLockMenus(enabled: Boolean) = edit { settings.setSettingsLockMenus(it, enabled) }

    private fun edit(block: suspend (Long) -> Unit) {
        val pid = lock.value.profileId
        if (pid < 0) return
        scope.launch { block(pid) }
    }
}
