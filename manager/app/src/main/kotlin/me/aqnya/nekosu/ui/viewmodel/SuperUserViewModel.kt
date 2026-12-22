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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.AppListAccess
import me.aqnya.nekosu.data.AppSort
import me.aqnya.nekosu.data.InstalledApp
import me.aqnya.nekosu.data.InstalledAppsRepository
import me.aqnya.nekosu.data.ProfileTrimmer
import me.aqnya.nekosu.data.SuProfile
import me.aqnya.nekosu.data.SuProfileStore
import me.aqnya.nekosu.data.SuperUserSections
import me.aqnya.nekosu.data.buildSuperUserApps
import me.aqnya.nekosu.data.recentAppGroups
import me.aqnya.nekosu.data.splitSuperUserSections

data class SuperUserControls(
    val query: String = "",
    val sort: AppSort = AppSort.Name,
    val reversed: Boolean = false,
    val showSystem: Boolean = false,
)

data class SuperUserUiState(
    val apps: List<InstalledApp>? = null,
    val profiles: Map<Int, SuProfile> = emptyMap(),
    val query: String = "",
    val sort: AppSort = AppSort.Name,
    val reversed: Boolean = false,
    val showSystem: Boolean = false,
    val filtered: List<AppGroup> = emptyList(),
    val recent: List<AppGroup> = emptyList(),
    val sections: SuperUserSections = SuperUserSections(emptyList(), emptyList(), emptyList()),
    val restricted: Boolean = false,
    val miuiFamily: Boolean = false,
)

class SuperUserViewModel(
    private val appContext: Context,
) : ViewModel() {
    private val controls = MutableStateFlow(SuperUserControls())
    private var pendingPermissionPrompt = false

    val state: StateFlow<SuperUserUiState> =
        combine(InstalledAppsRepository.apps, SuProfileStore.profiles, controls) { apps, profiles, controls ->
            val filtered =
                buildSuperUserApps(
                    apps = apps,
                    profiles = profiles,
                    query = controls.query,
                    sort = controls.sort,
                    reversed = controls.reversed,
                    showSystem = controls.showSystem,
                )
            SuperUserUiState(
                apps = apps,
                profiles = profiles,
                query = controls.query,
                sort = controls.sort,
                reversed = controls.reversed,
                showSystem = controls.showSystem,
                filtered = filtered,
                recent = recentAppGroups(apps, controls.showSystem),
                sections = splitSuperUserSections(filtered, profiles),
                restricted = apps != null && AppListAccess.looksRestricted(apps),
                miuiFamily = AppListAccess.isMiuiFamily(),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = SuperUserUiState(apps = InstalledAppsRepository.apps.value),
        )

    init {
        pendingPermissionPrompt = AppListAccess.shouldAskOnce(appContext)
    }

    /** Returns true once when the runtime app-list permission should be requested. */
    fun consumePermissionPrompt(): Boolean {
        val pending = pendingPermissionPrompt
        pendingPermissionPrompt = false
        return pending
    }

    fun onEnter() {
        viewModelScope.launch {
            refreshNow()
            refreshProfiles()
        }
    }

    fun refresh() {
        viewModelScope.launch { refreshNow() }
    }

    suspend fun refreshNow() {
        try {
            InstalledAppsRepository.refresh(appContext)
            ProfileTrimmer.trim(appContext)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Repository state remains the source of truth for failures.
        }
    }

    fun refreshProfiles() {
        viewModelScope.launch {
            try {
                SuProfileStore.refreshFromKernel(appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep the last known profiles.
            }
        }
    }

    fun setQuery(query: String) {
        controls.update { it.copy(query = query) }
    }

    fun setSort(sort: AppSort) {
        controls.update { it.copy(sort = sort) }
    }

    fun toggleReversed() {
        controls.update { it.copy(reversed = !it.reversed) }
    }

    fun toggleShowSystem() {
        controls.update { it.copy(showSystem = !it.showSystem) }
    }
}
