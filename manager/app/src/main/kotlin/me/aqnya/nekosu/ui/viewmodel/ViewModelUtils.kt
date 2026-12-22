package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Creates a screen ViewModel with an application [Context] without leaking the Activity.
 * ViewModels live in the UI layer and are the only place where screens touch the data layer.
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline build: (Context) -> VM,
): VM {
    val context = LocalContext.current.applicationContext
    return viewModel<VM>(
        key = key,
        factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = build(context) as T
            },
    )
}
