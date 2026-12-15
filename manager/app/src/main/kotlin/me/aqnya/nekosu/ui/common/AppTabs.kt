package me.aqnya.nekosu.ui.common

import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.NekoStatus

enum class RootTabKey {
    Home,
    SuperUser,
    Module,
    Settings,
}

internal data class RootTab(
    val key: RootTabKey,
    val labelRes: Int,
    val icon: String,
    val badge: String? = null,
)

internal fun rootTabsFor(
    phase: NekoStatus.Phase,
    grantedCount: Int? = null,
    moduleUpdateCount: Int? = null,
    showBadges: Boolean = true,
): List<RootTab> {
    val installed = phase == NekoStatus.Phase.Active || phase == NekoStatus.Phase.Detached
    return buildList {
        add(RootTab(RootTabKey.Home, R.string.tab_home, "home"))
        if (installed) {
            add(RootTab(RootTabKey.SuperUser, R.string.superuser, "shield-checkmark", tabBadgeText(grantedCount, showBadges)))
            add(RootTab(RootTabKey.Module, R.string.module, "extension-puzzle", tabBadgeText(moduleUpdateCount, showBadges)))
        }
        add(RootTab(RootTabKey.Settings, R.string.settings, "settings"))
    }
}

internal const val MAX_TAB_BADGE = 99

internal fun tabBadgeText(
    count: Int?,
    show: Boolean = true,
): String? {
    if (!show) return null
    val value = count?.takeIf { it > 0 } ?: return null
    return if (value > MAX_TAB_BADGE) "$MAX_TAB_BADGE+" else value.toString()
}
