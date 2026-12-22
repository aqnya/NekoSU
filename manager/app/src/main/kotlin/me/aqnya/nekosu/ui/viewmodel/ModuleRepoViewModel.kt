package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.registry.ModuleRepoSource
import me.aqnya.nekosu.data.registry.RepoCatalog
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.data.registry.RepoSort
import me.aqnya.nekosu.data.registry.ModuleRepoRepository
import me.aqnya.nekosu.data.registry.filterRepoModules
import java.io.File

data class ModuleRepoUiState(
    val catalog: RepoCatalog? = null,
    val error: Throwable? = null,
    val loading: Boolean = true,
    val query: String = "",
    val sort: RepoSort = RepoSort.UPDATED,
) {
    val modules: List<RepoModule>
        get() = filterRepoModules(catalog, query, sort)

    val searching: Boolean get() = query.isNotBlank()
}

class ModuleRepoViewModel(
    context: Context,
    sourceOverride: ModuleRepoSource? = null,
) : ViewModel() {
    private val appContext = context.applicationContext
    private val source: ModuleRepoSource = sourceOverride ?: ModuleRepoRepository.get(appContext)
    val iconDir: File = File(appContext.filesDir, "module_registry/icons")

    private val _state = MutableStateFlow(ModuleRepoUiState())
    val state: StateFlow<ModuleRepoUiState> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            try {
                reloadNow()
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    suspend fun reloadNow() {
        _state.update { it.copy(loading = true) }
        try {
            val catalog = source.catalog()
            _state.update { it.copy(catalog = catalog, error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update { it.copy(error = e) }
        } finally {
            _state.update { it.copy(loading = false) }
        }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun setSort(sort: RepoSort) {
        _state.update { it.copy(sort = sort) }
    }
}
