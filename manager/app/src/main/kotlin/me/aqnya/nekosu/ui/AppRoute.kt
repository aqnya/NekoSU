package me.aqnya.nekosu.ui

enum class AppRoute(
    val key: String,
) {
    Main("main"),
    AppProfile("su/profile"),
    ModuleRepo("module/repo"),
    ModuleRepoDetail("module/repo/detail"),
    ModuleInstall("module/install"),
    ModuleAction("module/action"),
    Install("install"),
    Theme("settings/theme"),
    About("settings/about"),
    OpenSource("settings/about/open-source"),
    ;

    /** Builds a route key with optional path-style arguments appended, e.g. `su/profile/10001`. */
    fun route(vararg args: String): String = if (args.isEmpty()) key else (listOf(key) + args).joinToString("/")

    /** The argument part of a route created with [route], or null when it has none. */
    fun argument(route: String): String? =
        if (route.startsWith("$key/")) route.substring(key.length + 1).takeIf { it.isNotEmpty() } else null

    companion object {
        fun fromKey(key: String): AppRoute? =
            entries
                .filter { key == it.key || key.startsWith("${it.key}/") }
                .maxByOrNull { it.key.length }
    }
}
