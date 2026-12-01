package com.nekosu.manager.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nekosu.manager.data.NcoreImage
import com.nekosu.manager.data.NekoStatus
import com.nekosu.manager.ui.theme.NekoSUTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 二级页面导航测试：标签页 → 点应用行 → 根导航侧推进入配置页 → 系统返回 → 回到列表。
 *
 * 这里验证的是导航栈、返回分发，以及「二级页里没有底部标签栏」这条约定：
 * 截图 `nav-secondary.png` 用来人工核对，标签栏此时跟着下层页一起被新页盖住。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "zh-rCN-w411dp-h914dp-xxhdpi")
class NavFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val outDir = File("build/screens").apply { mkdirs() }
    // Robolectric 里 su/内核通道都不可用，真实探测必然是 Absent。这里注入已安装的
    // 状态，让测试覆盖的是「装好之后四个标签都在」，而不是依赖宿主有没有 root。
    private val activeStatus =
        MutableStateFlow(
            NekoStatus(kernelVersion = "1.0.8", ncore = NcoreImage.Present, checked = true),
        )

    @Before
    fun seedPackages() {
        val pm = context.packageManager
        listOf(
            Triple("微信", "com.tencent.mm", 10_123),
            Triple("Termux", "com.termux", 10_345),
        ).forEachIndexed { index, (label, pkg, uid) ->
            val info =
                PackageInfo().apply {
                    packageName = pkg
                    firstInstallTime = 1_700_000_000_000L + index
                    applicationInfo =
                        ApplicationInfo().apply {
                            packageName = pkg
                            nonLocalizedLabel = label
                            this.uid = uid
                            flags = 0
                        }
                }
            shadowOf(pm).installPackage(info)
        }
    }

    private fun settle() {
        repeat(12) {
            compose.waitForIdle()
            Thread.sleep(50)
        }
        compose.waitForIdle()
    }

    private fun snap(name: String) {
        val view = compose.activity.window.decorView
        if (view.width <= 0 || view.height <= 0) return
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(outDir, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun openProfileThenBackReturnsToList() {
        compose.setContent { NekoSUTheme { MochiRoot(statusFlow = activeStatus) } }
        settle()

        // 切到「超级用户」标签：标签格子的语义就是它的名字
        compose.onNodeWithContentDescription("超级用户").performClick()
        settle()

        val rows = compose.onAllNodesWithText("Termux")
        assertTrue("列表里应出现 Termux", rows.fetchSemanticsNodes().isNotEmpty())
        // 根页（标签页）里的标签栏仍然在，和二级页形成对照
        snap("nav-tabs")
        rows[0].performClick()
        settle()

        // 侧推完成后进入配置页（标签骨架那页仍在栈底，但屏幕上以配置页为准）
        assertTrue(
            "点击后应进入应用配置页",
            compose.onAllNodesWithText("允许超级用户").fetchSemanticsNodes().isNotEmpty(),
        )
        snap("nav-secondary")

        // 系统返回（侧滑/返回键最终都走 OnBackPressedDispatcher）
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()

        assertTrue(
            "返回后应回到超级用户列表，而不是退出应用",
            compose.onAllNodesWithText("允许超级用户").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Termux").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun absentStatusOnlyKeepsHomeAndSettingsTabs() {
        val absent = MutableStateFlow(NekoStatus(checked = true))
        compose.setContent { NekoSUTheme { MochiRoot(statusFlow = absent) } }
        settle()

        assertTrue(
            "未安装时不显示授权页标签",
            compose.onAllNodesWithContentDescription("超级用户").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "未安装时不显示模块页标签",
            compose.onAllNodesWithContentDescription("模块").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "首页标签仍在",
            compose.onAllNodesWithContentDescription("首页").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "设置标签仍在",
            compose.onAllNodesWithContentDescription("设置").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "首页也不该留跳往这两页的统计入口",
            compose.onAllNodesWithText("超级用户").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("模块").fetchSemanticsNodes().isEmpty(),
        )
        snap("nav-absent-tabs")
    }

    @Test
    fun installingKeepsSettingsTabSelected() {
        val flow = MutableStateFlow(NekoStatus(checked = true))
        compose.setContent { NekoSUTheme { MochiRoot(statusFlow = flow) } }
        settle()

        compose.onNodeWithContentDescription("设置").performClick()
        settle()
        assertTrue(
            "未安装时点设置应进入设置页",
            compose.onAllNodesWithText("主题").fetchSemanticsNodes().isNotEmpty(),
        )

        // 授权 su 后状态从 Absent 变 Active，标签从 2 个变 4 个；当前页不能被换掉。
        flow.value = NekoStatus(kernelVersion = "1.0.8", ncore = NcoreImage.Present, checked = true)
        settle()
        assertTrue(
            "装好后仍应停在设置页",
            compose.onAllNodesWithText("主题").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "装好后模块标签应出现",
            compose.onAllNodesWithContentDescription("模块").fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
