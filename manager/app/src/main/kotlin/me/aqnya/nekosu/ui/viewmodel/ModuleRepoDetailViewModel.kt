package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.ModuleInstallSession
import me.aqnya.nekosu.data.StagedModule
import me.aqnya.nekosu.data.registry.ModuleInstallService
import me.aqnya.nekosu.data.registry.ModuleRepoRepository
import me.aqnya.nekosu.data.registry.ModuleRepoSource
import me.aqnya.nekosu.data.registry.RegistryIntegrityException
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.data.registry.RepoModuleDetail
import me.aqnya.nekosu.data.registry.RepoRelease
import java.io.File

sealed interface InstallPhase {
    data object Idle : InstallPhase

    data class Downloading(
        val progress: Float,
    ) : InstallPhase

    data class DownloadFailed(
        val message: String,
    ) : InstallPhase
}

data class ModuleRepoDetailUiState(
    val detail: RepoModuleDetail? = null,
    val error: Throwable? = null,
    val phase: InstallPhase = InstallPhase.Idle,
    val confirm: Boolean = false,
    val selectedRelease: RepoRelease? = null,
) {
    val chosenRelease: RepoRelease?
        get() = selectedRelease ?: detail?.stableRelease
}

class ModuleRepoDetailViewModel(
    context: Context,
    private val module: RepoModule,
    sourceOverride: ModuleRepoSource? = null,
    installerOverride: ModuleInstallService? = null,
) : ViewModel() {
    private val appContext = context.applicationContext
    private val repository = ModuleRepoRepository.get(appContext)
    private val source: ModuleRepoSource = sourceOverride ?: repository
    private val installer: ModuleInstallService = installerOverride ?: repository
    private val _state = MutableStateFlow(ModuleRepoDetailUiState())
    val state: StateFlow<ModuleRepoDetailUiState> = _state.asStateFlow()

    private val eventsChannel = Channel<Unit>(Channel.BUFFERED)
    val openInstallEvents: Flow<Unit> = eventsChannel.receiveAsFlow()

    val iconDir: File = File(appContext.filesDir, "module_registry/icons")

    init {
        loadDetail()
    }

    private fun loadDetail() {
        viewModelScope.launch {
            try {
                val detail = source.detail(module)
                _state.update { it.copy(detail = detail, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(error = e) }
            }
        }
    }

    fun selectRelease(release: RepoRelease) {
        _state.update { it.copy(selectedRelease = release) }
    }

    fun requestInstall() {
        if (_state.value.phase is InstallPhase.Downloading) return
        _state.update { it.copy(confirm = true) }
    }

    fun dismissConfirm() {
        _state.update { it.copy(confirm = false) }
    }

    fun install(release: RepoRelease) {
        if (_state.value.phase is InstallPhase.Downloading) return
        _state.update { it.copy(confirm = false, phase = InstallPhase.Downloading(0f)) }
        viewModelScope.launch {
            val downloaded =
                try {
                    installer.download(release) { progress ->
                        _state.update { state ->
                            if (state.phase is InstallPhase.Downloading) {
                                state.copy(phase = InstallPhase.Downloading(progress))
                            } else {
                                state
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    _state.update { it.copy(phase = InstallPhase.Idle) }
                    throw e
                } catch (e: Throwable) {
                    val message =
                        if (e is RegistryIntegrityException) {
                            e.message.orEmpty()
                        } else {
                            e.message ?: appContext.getString(R.string.repo_download_failed)
                        }
                    _state.update { it.copy(phase = InstallPhase.DownloadFailed(message)) }
                    return@launch
                }
            _state.update { it.copy(phase = InstallPhase.Idle) }
            ModuleInstallSession.start(
                listOf(StagedModule(downloaded.file, module.name, downloaded.file.length())),
            )
            eventsChannel.trySend(Unit)
        }
    }
}

sealed interface RepoModuleLookupState {
    data object Loading : RepoModuleLookupState

    data object Missing : RepoModuleLookupState

    data class Found(
        val module: RepoModule,
    ) : RepoModuleLookupState
}

class ModuleRepoLookupViewModel(
    context: Context,
    private val moduleId: String,
) : ViewModel() {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<RepoModuleLookupState>(RepoModuleLookupState.Loading)
    val state: StateFlow<RepoModuleLookupState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val repository = ModuleRepoRepository.get(appContext)
            val cached = repository.cachedModule(moduleId)
            if (cached != null) {
                _state.value = RepoModuleLookupState.Found(cached)
                return@launch
            }
            _state.value =
                try {
                    repository
                        .catalog()
                        .modules
                        .firstOrNull { it.id == moduleId }
                        ?.let { RepoModuleLookupState.Found(it) }
                        ?: RepoModuleLookupState.Missing
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    RepoModuleLookupState.Missing
                }
        }
    }
}
