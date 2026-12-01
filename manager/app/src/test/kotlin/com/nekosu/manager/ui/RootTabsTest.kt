package com.nekosu.manager.ui

import com.nekosu.manager.data.NcoreImage
import com.nekosu.manager.data.NekoStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 底部标签的可见性与角标：功能页依赖真实安装状态，角标数字来自真实数量。 */
class RootTabsTest {
    private val activePhase = NekoStatus(kernelVersion = "1.0.8", ncore = NcoreImage.Present, checked = true).phase

    private fun List<RootTab>.badgeOf(key: RootTabKey): String? = first { it.key == key }.badge

    @Test
    fun `内核通道可用时四个标签都在`() {
        val status = NekoStatus(kernelVersion = "1.0.8", ncore = NcoreImage.Present, checked = true)
        assertEquals(
            listOf(RootTabKey.Home, RootTabKey.SuperUser, RootTabKey.Module, RootTabKey.Settings),
            rootTabsFor(status.phase).map { it.key },
        )
    }

    @Test
    fun `ncore 在但通道未连通仍算已安装`() {
        val status = NekoStatus(kernelVersion = null, ncore = NcoreImage.Present, checked = true)
        assertEquals(
            listOf(RootTabKey.Home, RootTabKey.SuperUser, RootTabKey.Module, RootTabKey.Settings),
            rootTabsFor(status.phase).map { it.key },
        )
    }

    @Test
    fun `未安装只剩首页与设置`() {
        val status = NekoStatus(kernelVersion = null, ncore = NcoreImage.Missing, checked = true)
        assertEquals(
            listOf(RootTabKey.Home, RootTabKey.Settings),
            rootTabsFor(status.phase).map { it.key },
        )
    }

    @Test
    fun `探测失败也按未安装处理`() {
        val status = NekoStatus(kernelVersion = null, ncore = NcoreImage.Unknown, checked = true)
        assertEquals(
            listOf(RootTabKey.Home, RootTabKey.Settings),
            rootTabsFor(status.phase).map { it.key },
        )
    }

    @Test
    fun `还没探测完不显示功能页`() {
        assertEquals(
            listOf(RootTabKey.Home, RootTabKey.Settings),
            rootTabsFor(NekoStatus().phase).map { it.key },
        )
    }

    @Test
    fun `角标显示已授权应用数与可更新模块数`() {
        val tabs = rootTabsFor(activePhase, grantedCount = 3, moduleUpdateCount = 2)
        assertEquals("3", tabs.badgeOf(RootTabKey.SuperUser))
        assertEquals("2", tabs.badgeOf(RootTabKey.Module))
        // 首页与设置没有数量可显示，必须是 null，否则会画出空角标
        assertNull(tabs.badgeOf(RootTabKey.Home))
        assertNull(tabs.badgeOf(RootTabKey.Settings))
    }

    @Test
    fun `没有可用更新时模块标签不画角标`() {
        // 装了多少模块都不该出现在角标里；没有更新就是没有
        val tabs = rootTabsFor(activePhase, grantedCount = 3, moduleUpdateCount = 0)
        assertEquals("3", tabs.badgeOf(RootTabKey.SuperUser))
        assertNull(tabs.badgeOf(RootTabKey.Module))

        val unknown = rootTabsFor(activePhase, grantedCount = 0, moduleUpdateCount = null)
        assertNull(unknown.badgeOf(RootTabKey.SuperUser))
        assertNull(unknown.badgeOf(RootTabKey.Module))
    }

    @Test
    fun `设置关闭后不显示角标`() {
        val tabs = rootTabsFor(activePhase, grantedCount = 3, moduleUpdateCount = 2, showBadges = false)
        assertNull(tabs.badgeOf(RootTabKey.SuperUser))
        assertNull(tabs.badgeOf(RootTabKey.Module))
    }

    @Test
    fun `角标数量过大时折成上限`() {
        val tabs = rootTabsFor(activePhase, grantedCount = 120, moduleUpdateCount = MAX_TAB_BADGE)
        assertEquals("$MAX_TAB_BADGE+", tabs.badgeOf(RootTabKey.SuperUser))
        assertEquals(MAX_TAB_BADGE.toString(), tabs.badgeOf(RootTabKey.Module))
    }
}
