package me.aqnya.nekosu.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.aqnya.nekosu.data.installer.NcoreBoot

/**
 * Composition-root startup work owned by the data layer. The activity only triggers it; it does
 * not need to know which repositories must be warmed up.
 */
object AppInitializer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun preloadBlocking(context: Context) {
        val app = context.applicationContext
        DeviceInfoRepository.preload(app)
        NekoStatusRepository.preload(app)
        SuProfileStore.preload(app)
    }

    fun startBackground(context: Context) {
        val app = context.applicationContext
        scope.launch {
            InstalledAppsRepository.preload(app)
            NcoreBoot.install(app)
            ProfileTrimmer.trim(app)
        }
    }
}
