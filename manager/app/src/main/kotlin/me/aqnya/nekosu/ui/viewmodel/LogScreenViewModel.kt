package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.LogExport

sealed interface LogSaveResult {
    data class Success(
        val path: String,
    ) : LogSaveResult

    data class Failure(
        val message: String?,
    ) : LogSaveResult
}

class LogScreenViewModel : ViewModel() {
    private val _results = MutableSharedFlow<LogSaveResult>(extraBufferCapacity = 1)
    val results: SharedFlow<LogSaveResult> = _results

    private var saving = false

    fun save(
        context: Context,
        text: String,
        fileNamePrefix: String,
        mimeType: String,
    ) {
        if (saving || text.isBlank()) return
        saving = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result =
                runCatching { LogExport.saveText(appContext, text, fileNamePrefix, mimeType) }
                    .fold(
                        onSuccess = { LogSaveResult.Success(it) },
                        onFailure = { LogSaveResult.Failure(it.message) },
                    )
            saving = false
            _results.tryEmit(result)
        }
    }
}
