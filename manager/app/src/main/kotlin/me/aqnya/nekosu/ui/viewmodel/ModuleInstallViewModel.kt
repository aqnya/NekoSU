package me.aqnya.nekosu.ui.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import me.aqnya.nekosu.data.InstallState
import me.aqnya.nekosu.data.ModuleInstallSession

class ModuleInstallViewModel : ViewModel() {
    val state: StateFlow<InstallState> = ModuleInstallSession.state

    fun dismiss() {
        ModuleInstallSession.dismiss()
    }

    fun reboot() {
        ModuleInstallSession.reboot()
    }
}
