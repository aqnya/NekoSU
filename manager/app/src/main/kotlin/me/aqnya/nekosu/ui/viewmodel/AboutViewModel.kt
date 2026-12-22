package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.DeviceInfoRepository
import me.aqnya.nekosu.data.Reboot
import me.aqnya.nekosu.data.RebootTarget

class AboutViewModel(
    context: Context,
) : ViewModel() {
    private val _versionName = MutableStateFlow(DeviceInfoRepository.versionName(context.applicationContext))
    val versionName: StateFlow<String?> = _versionName.asStateFlow()
}

class RebootViewModel(
    context: Context,
) : ViewModel() {
    private val powerManager =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    @Suppress("DEPRECATION")
    val targets: List<RebootTarget> =
        Reboot.targets(powerManager?.isRebootingUserspaceSupported == true)

    fun perform(index: Int) {
        val target = targets.getOrNull(index) ?: return
        viewModelScope.launch { Reboot.perform(target) }
    }
}
