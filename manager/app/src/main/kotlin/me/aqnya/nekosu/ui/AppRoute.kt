package me.aqnya.nekosu.ui

/**
 * Theme-independent page routes.
 *
 * The theme system turns a route into the page of the currently selected theme: the same route
 * has a Mochi implementation and a Miuix implementation, and switching the theme keeps the
 * current route, so the page is swapped in place without losing the navigation stack.
 */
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
