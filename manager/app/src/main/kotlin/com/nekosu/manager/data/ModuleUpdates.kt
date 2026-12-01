package com.nekosu.manager.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 模块更新的共享状态。
 *
 * 更新检查原先只在 [com.nekosu.manager.ui.module.ModuleScreen] 里做，结果存在页面里：
 * 底部标签栏拿不到，只能猜一个数字。现在检查结果写进这里的 [updates]，模块卡片与
 * 标签栏角标读同一份 —— 页面退出、切到首页都不会丢，也不会出现「卡片说有更新、
 * 角标却是另一个数」。
 *
 * 根界面第一次确认已安装时会调用 [startOnce]：自己读一次模块列表并检查，角标不必
 * 等用户先打开模块页。模块页每次装载/下拉刷新仍走 [refresh]，用最新列表覆盖。
 */
object ModuleUpdates {
    private val _updates = MutableStateFlow<Map<String, ModuleUpdateInfo>>(emptyMap())

    /** 模块 id → 查到的新版本。空 map 表示没有可用更新（或还没查完）。 */
    val updates: StateFlow<Map<String, ModuleUpdateInfo>> = _updates

    /**
     * 检查要跑 su 与网络，挂在应用级作用域上：模块页退出时检查还能跑完，
     * 回到首页就能看到角标。
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** 启动检查是否已经发起过；读列表失败时复位，等下一次相位变化再试。 */
    @Volatile
    private var started = false

    /**
     * 用一份刚加载的模块列表重新检查（模块页装载、下拉刷新、启停/卸载后走这里）。
     * 旧任务先取消，结果只保留仍在这份列表里的模块；上一轮的数字先留着，等这一轮
     * 查完再逐条替换，标签栏角标不会在每次打开模块页时闪一下。
     */
    fun refresh(modules: List<ModuleEntry>) {
        job?.cancel()
        started = true
        val snapshot = modules.toList()
        val ids = snapshot.mapTo(HashSet()) { it.id }
        _updates.update { current -> current.filterKeys { it in ids } }
        job = scope.launch { checkAll(snapshot) }
    }

    /**
     * 根界面第一次确认已安装时调用：自己读一次模块列表再检查。
     *
     * 这样角标不必等用户先打开模块页；[started] 保证一次进程只发起一次，模块页
     * 自己调用 [refresh] 时也不会和这里同时跑两份。列表读不到（ncore/su 不可用）
     * 就复位，等安装状态再次变化时重试。
     */
    fun startOnce() {
        if (started) return
        started = true
        _updates.value = emptyMap()
        job = scope.launch {
            val modules = ModuleStore.load()
            if (modules == null) {
                // ncore 暂时不可用：复位，等安装状态再次变化时重试
                started = false
                return@launch
            }
            checkAll(modules)
        }
    }

    /**
     * 并发检查每个模块的 updateJson，只把真有大版本的写进结果。
     * 规则和模块页原来一致：没写 updateJson、也没有 update 标记的模块不发请求。
     */
    private suspend fun checkAll(modules: List<ModuleEntry>) {
        coroutineScope {
            for (module in modules) {
                if (module.remove || (!module.hasUpdate && module.updateJson.isBlank())) {
                    // 不再声明更新通道（或已标记卸载）的模块不该继续占着角标
                    _updates.update { it - module.id }
                    continue
                }
                launch {
                    val result = ModuleUpdate.check(module)
                    _updates.update { current ->
                        when (result) {
                            is ModuleUpdate.CheckResult.Available -> current + (module.id to result.info)
                            // 已是最新、没有更新地址或请求失败都算「没有可更新版本」，
                            // 免得上一轮的数字一直挂着
                            else -> current - module.id
                        }
                    }
                }
            }
        }
    }
}
