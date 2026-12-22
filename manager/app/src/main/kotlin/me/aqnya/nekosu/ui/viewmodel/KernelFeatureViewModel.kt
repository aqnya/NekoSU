package me.aqnya.nekosu.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.aqnya.nekosu.data.KernelFeature

data class KernelFeatureUiState(
    val features: List<KernelFeature.Info> = emptyList(),
    val busy: Boolean = false,
)

class KernelFeatureViewModel : ViewModel() {
    private val _state = MutableStateFlow(KernelFeatureUiState())
    val state: StateFlow<KernelFeatureUiState> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            val features = withContext(Dispatchers.IO) { KernelFeature.list() }
            _state.update { it.copy(features = features) }
        }
    }

    fun setEnabled(
        id: Int,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val ok = withContext(Dispatchers.IO) { KernelFeature.set(id, enabled) }
            _state.update { it.copy(busy = false) }
            if (ok) {
                val features = withContext(Dispatchers.IO) { KernelFeature.list() }
                _state.update { it.copy(features = features) }
            }
        }
    }
}
