package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.AppearanceState
import me.aqnya.nekosu.data.ModuleUpdates
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import me.aqnya.nekosu.data.SuProfile
import me.aqnya.nekosu.data.SuProfileStore

data class AppUiState(
    val status: NekoStatus = NekoStatus(),
    val appearance: AppearanceState = AppearanceState(),
    val profiles: Map<Int, SuProfile> = emptyMap(),
    val moduleUpdateCount: Int? = null,
)

class AppViewModel(
    context: Context,
    statusOverride: StateFlow<NekoStatus>? = null,
) : ViewModel() {
    private val appearance = AppearanceSettings.get(context.applicationContext)
    private val statusFlow: StateFlow<NekoStatus> = statusOverride ?: NekoStatusRepository.state
    val state: StateFlow<AppUiState> =
        combine(
            statusFlow,
            appearance.state,
            SuProfileStore.profiles,
            ModuleUpdates.updates,
        ) { status, appearanceState, profiles, updates ->
            AppUiState(
                status = status,
                appearance = appearanceState,
                profiles = profiles,
                moduleUpdateCount = updates.size,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue =
                AppUiState(
                    status = statusFlow.value,
                    appearance = appearance.state.value,
                    profiles = SuProfileStore.profiles.value,
                ),
        )

    init {
        viewModelScope.launch {
            combine(statusFlow, appearance.state) { status, appearanceState -> status.phase to appearanceState.tabBadge }
                .distinctUntilChanged()
                .collect { (phase, tabBadge) ->
                    if (tabBadge && (phase == NekoStatus.Phase.Active || phase == NekoStatus.Phase.Detached)) {
                        ModuleUpdates.startOnce()
                    }
                }
        }
    }
}
