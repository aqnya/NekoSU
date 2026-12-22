package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.DeviceInfo
import me.aqnya.nekosu.data.DeviceInfoRepository
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import me.aqnya.nekosu.data.SuProfile
import me.aqnya.nekosu.data.SuProfileStore

data class HomeUiState(
    val status: NekoStatus = NekoStatus(),
    val profiles: Map<Int, SuProfile> = emptyMap(),
    val device: DeviceInfo? = null,
)

class HomeViewModel(
    private val appContext: Context,
) : ViewModel() {
    private val device = MutableStateFlow(DeviceInfoRepository.current())

    val state: StateFlow<HomeUiState> =
        combine(NekoStatusRepository.state, SuProfileStore.profiles, device) { status, profiles, info ->
            HomeUiState(status = status, profiles = profiles, device = info)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue =
                HomeUiState(
                    status = NekoStatusRepository.state.value,
                    profiles = SuProfileStore.profiles.value,
                    device = device.value,
                ),
        )

    fun refresh() {
        viewModelScope.launch { refreshNow() }
    }

    suspend fun refreshNow() {
        try {
            NekoStatusRepository.refresh(appContext)
            SuProfileStore.refreshFromKernel(appContext)
            device.value = DeviceInfoRepository.current() ?: DeviceInfoRepository.load(appContext)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Repository failures already surface through the state flows.
        }
    }
}
