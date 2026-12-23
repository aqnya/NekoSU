package me.aqnya.nekosu

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import me.aqnya.nekosu.data.AppInitializer
import me.aqnya.nekosu.data.LanguageSettings
import me.aqnya.nekosu.ui.NekoSUApp
import me.aqnya.nekosu.ui.theme.NekoSUTheme

class MainActivity : ComponentActivity() {
    @Volatile
    private var consumeVolumeKeys = false

    fun setConsumeVolumeKeys(consume: Boolean) {
        consumeVolumeKeys = consume
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (consumeVolumeKeys && isVolumeKey(event.keyCode)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        AppInitializer.preloadBlocking(applicationContext)
        AppInitializer.startBackground(applicationContext)

        setContent {
            NekoSUTheme {
                NekoSUApp()
            }
        }
    }
}
