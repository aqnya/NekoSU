package me.aqnya.nekosu

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import me.aqnya.nekosu.data.AppInitializer
import me.aqnya.nekosu.data.LanguageSettings
import me.aqnya.nekosu.ui.NekoSUApp
import me.aqnya.nekosu.ui.theme.NekoSUTheme

class MainActivity : ComponentActivity() {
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
