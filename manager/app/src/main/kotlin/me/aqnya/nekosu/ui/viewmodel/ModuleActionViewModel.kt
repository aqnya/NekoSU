package me.aqnya.nekosu.ui.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import me.aqnya.nekosu.data.ModuleActionSession
import me.aqnya.nekosu.data.ModuleActionState

class ModuleActionViewModel : ViewModel() {
    val state: StateFlow<ModuleActionState> = ModuleActionSession.state

    fun ensureStarted(moduleId: String) {
        val current = ModuleActionSession.state.value
        if (current.moduleId != moduleId || !current.started) {
            ModuleActionSession.start(moduleId, moduleId)
        }
    }

    fun cancel() {
        ModuleActionSession.cancel()
    }

    fun dismiss() {
        ModuleActionSession.dismiss()
    }
}
