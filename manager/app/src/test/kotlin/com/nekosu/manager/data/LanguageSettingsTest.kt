package com.nekosu.manager.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nekosu.manager.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 语言设置：默认跟随系统，选项落盘，切换后的 Context 真的换成对应 locale。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "zh-rCN")
class LanguageSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs: SharedPreferences
        get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    @Before
    fun resetSettings() {
        prefs.edit().remove("app_language").apply()
        // 静态缓存会跨用例留着上一条用例的 Context，先丢掉再测
        LanguageSettings.resetForTests()
    }

    @After
    fun restoreSystemLanguage() {
        prefs.edit().remove("app_language").apply()
        LanguageSettings.resetForTests()
        // 本地化会改 Locale.getDefault，测试结束顺手复原，避免影响同一进程里的其它用例
        LanguageSettings.localize(context)
    }

    @Test
    fun `language defaults to system`() {
        assertEquals(AppLanguage.System, LanguageSettings.get(context).language)
    }

    @Test
    fun `language choice is persisted`() {
        val settings = LanguageSettings.get(context)
        settings.update(AppLanguage.English)
        assertEquals(AppLanguage.English, settings.language)
        assertEquals("English", prefs.getString("app_language", null))

        LanguageSettings.resetForTests()
        val reloaded = LanguageSettings.get(context)
        assertEquals(AppLanguage.English, reloaded.language)

        reloaded.update(AppLanguage.Chinese)
        assertEquals("Chinese", prefs.getString("app_language", null))
        assertEquals(AppLanguage.Chinese, reloaded.language)
    }

    @Test
    fun `localized context resolves English strings`() {
        // 基础 Context 是中文（测试 qualifier），切到 English 后同一份 R.string 走 values-en
        assertEquals("设置", context.getString(R.string.settings))
        LanguageSettings.get(context).update(AppLanguage.English)
        assertEquals("Settings", LanguageSettings.localize(context).getString(R.string.settings))
    }

    @Test
    fun `localize applies the chosen language`() {
        LanguageSettings.get(context).update(AppLanguage.English)
        val english = LanguageSettings.localize(context)
        assertEquals("en", english.resources.configuration.locales[0].language)

        LanguageSettings.get(context).update(AppLanguage.Chinese)
        val chinese = LanguageSettings.localize(context)
        assertEquals("zh", chinese.resources.configuration.locales[0].language)
        assertEquals("CN", chinese.resources.configuration.locales[0].country)
    }
}
