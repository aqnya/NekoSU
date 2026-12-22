package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.InstalledAppsRepository
import me.aqnya.nekosu.data.SuProfile
import me.aqnya.nekosu.data.SuProfileStore
import me.aqnya.nekosu.data.groupApps
import me.aqnya.nekosu.data.isValidSelinuxContext

class AppProfileViewModel(
    private val uid: Int,
    packageName: String,
) : ViewModel() {
    private val defaultProfile = SuProfile.default(packageName, uid)

    val profile: StateFlow<SuProfile> =
        SuProfileStore.profiles
            .map { it[uid] ?: defaultProfile }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = SuProfileStore.get(uid) ?: defaultProfile,
            )

    fun save(profile: SuProfile) {
        SuProfileStore.save(profile)
    }

    fun reset() {
        SuProfileStore.save(defaultProfile.copy(allowSu = true))
    }

    fun isValidContext(value: String): Boolean = isValidSelinuxContext(value)
}

sealed interface AppProfileRouteState {
    data object Loading : AppProfileRouteState

    data object Missing : AppProfileRouteState

    data class Found(
        val group: AppGroup,
    ) : AppProfileRouteState
}

class AppProfileRouteViewModel(
    private val uid: Int,
) : ViewModel() {
    val state: StateFlow<AppProfileRouteState> =
        InstalledAppsRepository.apps
            .map { apps ->
                when {
                    apps == null -> {
                        AppProfileRouteState.Loading
                    }

                    else -> {
                        groupApps(apps)
                            .firstOrNull { it.uid == uid }
                            ?.let { AppProfileRouteState.Found(it) }
                            ?: AppProfileRouteState.Missing
                    }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = AppProfileRouteState.Loading,
            )
}
