package com.nekosu.manager.data

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** 应用内可选的界面语言；[System] 跟随系统（含 Android 13+ 的应用语言设置）。 */
enum class AppLanguage(
    /** BCP 47 语言标签；[System] 不用 */
    val tag: String?,
) {
    System(null),
    Chinese("zh-CN"),
    English("en"),
    ;

    companion object {
        fun from(raw: String?): AppLanguage = entries.firstOrNull { it.name == raw } ?: System
    }
}

/**
 * 语言设置与本地化 Context。
 *
 * 没有引入 AppCompat 的 per-app locales：工程是纯 Compose + ComponentActivity，
 * 为一个开关换基类、换主题不划算。这里在 Activity 的 `attachBaseContext` 里按偏好给
 * Context 套一层 [Configuration]；设置页只负责落盘并提示重启，下一次启动时
 * `stringResource` 和 `context.getString` 才会换成新语言。
 *
 * [AppLanguage.System] 不套配置，直接跟随系统；进程启动时的 [systemLocale] 也留给
 * 切回「跟随系统」时复原 [Locale.getDefault] 用（否则日期、排序等会一直停在上一门语言）。
 */
class LanguageSettings private constructor(
    private val prefs: SharedPreferences,
) {
    var language by mutableStateOf(AppLanguage.from(prefs.getString(KEY_LANGUAGE, null)))
        private set

    fun update(value: AppLanguage) {
        if (language == value) return
        language = value
        prefs.edit().putString(KEY_LANGUAGE, value.name).apply()
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY_LANGUAGE = "app_language"

        /** 进程启动时的系统默认 locale；显式语言切换会改掉 [Locale.getDefault]，切回系统时用它复原。 */
        private val systemLocale: Locale = Locale.getDefault()

        @Volatile
        private var instance: LanguageSettings? = null

        fun get(context: Context): LanguageSettings =
            instance ?: synchronized(this) {
                instance ?: LanguageSettings(
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                ).also { instance = it }
            }

        /** 单测里 Robolectric 每条用例换一个 Application，静态缓存要重置。 */
        internal fun resetForTests() {
            instance = null
        }

        internal fun stored(context: Context): AppLanguage =
            AppLanguage.from(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_LANGUAGE, null),
            )

        /**
         * 按偏好给 [context] 套上本地化配置；[AppLanguage.System] 原样返回。
         *
         * `attachBaseContext` 阶段还没有 Activity / Compose，只能走这个静态入口；
         * 用 applicationContext 包出来的 Context 也可以安全地交给导出日志这类长任务。
         */
        fun localize(context: Context): Context {
            val tag = stored(context).tag
            if (tag == null) {
                Locale.setDefault(systemLocale)
                return context
            }
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config =
                Configuration(context.resources.configuration).apply {
                    setLocale(locale)
                    setLocales(LocaleList(locale))
                }
            return context.createConfigurationContext(config)
        }
    }
}
