package me.aqnya.nekosu.ui

enum class AppRoute(
    val key: String,
) {
    Main("main"),
    AppProfile("su/profile"),
    ModuleRepo("module/repo"),
    ModuleRepoDetail("module/repo/detail"),
    ModuleInstall("module/install"),
    Install("install"),
    Theme("settings/theme"),
    About("settings/about"),
    OpenSource("settings/about/open-source"),
    ;

    companion object {
        fun fromKey(key: String): AppRoute? = entries.firstOrNull { it.key == key }
    }
}
