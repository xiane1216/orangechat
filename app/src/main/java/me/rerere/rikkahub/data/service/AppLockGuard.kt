/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.util.Log
import me.rerere.rikkahub.service.RikkaAccessibilityService
import me.rerere.rikkahub.ui.activity.AppLockUnlockActivity
import me.rerere.rikkahub.workflow.trigger.AppForegroundDispatcher

object AppLockGuard {
    private const val TAG = "AppLockGuard"
    private const val REENTRY_GUARD_MS = 1_000L

    private lateinit var appContext: Context
    private val unlockedPackages = java.util.concurrent.CopyOnWriteArraySet<String>()

    @Volatile private var listening = false
    @Volatile private var lastInterceptAt: Long = 0L

    private val listener: (String?) -> Unit = { pkg -> onForegroundChange(pkg) }

    fun init(context: Context) {
        appContext = context.applicationContext
        refresh()
    }

    fun refresh() {
        if (!::appContext.isInitialized) return
        val shouldListen = AppLockStore.getLockedPackages(appContext).isNotEmpty() ||
            AppLockStore.isExtremeMode(appContext) ||
            SleepSession.isActive(appContext)
        if (shouldListen && !listening) {
            AppForegroundDispatcher.addListener(listener)
            listening = true
        } else if (!shouldListen && listening) {
            AppForegroundDispatcher.removeListener(listener)
            listening = false
        }
    }

    fun grantGraceUnlock(packageName: String) {
        unlockedPackages.add(packageName)
    }

    fun reArmLock(packageName: String) {
        unlockedPackages.remove(packageName)
    }

    fun goHome() {
        if (!::appContext.isInitialized) return
        runCatching {
            RikkaAccessibilityService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }.onFailure { Log.w(TAG, "GLOBAL_ACTION_HOME failed", it) }
    }

    private fun onForegroundChange(pkg: String?) {
        if (pkg.isNullOrBlank()) return
        if (!::appContext.isInitialized) return
        if (pkg == appContext.packageName) return
        // 输入法/桌面/系统界面永不拦截: 极端模式下拦键盘会让用户连字都打不了,
        // 拦桌面则会在锁屏页关闭回桌面后无限再弹
        if (isSystemExempt(pkg)) return

        // 一起睡觉中: 除本 App 和系统放行名单外一律拦回睡觉页
        if (SleepSession.isActive(appContext)) {
            val t = System.currentTimeMillis()
            if (t - lastInterceptAt < REENTRY_GUARD_MS) return
            lastInterceptAt = t
            Log.i(TAG, "Sleeping, intercept: $pkg")
            SleepSession.showSleepPage(appContext, blockedPackage = pkg)
            return
        }

        val locked = AppLockStore.getLockedPackages(appContext)
        // 极端模式: 除本 App 外所有应用一律拦截
        val extreme = AppLockStore.isExtremeMode(appContext)
        if (!extreme && pkg !in locked) return
        if (pkg in unlockedPackages) return

        val now = System.currentTimeMillis()
        if (now - lastInterceptAt < REENTRY_GUARD_MS) return
        lastInterceptAt = now

        Log.i(TAG, "Intercepting locked app: $pkg")
        runCatching {
            val intent = Intent(appContext, AppLockUnlockActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(AppLockUnlockActivity.EXTRA_TARGET_PACKAGE, pkg)
            }
            appContext.startActivity(intent)
        }.onFailure { Log.e(TAG, "Failed to start unlock activity", it) }
    }

    // 系统级放行名单: 系统核心进程 + 桌面 + 当前默认输入法 + 系统分区预置组件.
    // vivo 等厂商的锁屏指纹 UI、音量面板、权限/设置弹窗都来自系统分区的包,
    // 包名随 ROM 版本各不相同, 统一用 FLAG_SYSTEM 判定, 不逐一枚举.
    private fun isSystemExempt(pkg: String): Boolean {
        if (pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg in fallbackSystemUiPackages) return true
        if (pkg in homePackages) return true
        if (pkg.endsWith(".launcher") || pkg.endsWith(".Launcher")) return true
        val ime = runCatching {
            android.provider.Settings.Secure.getString(
                appContext.contentResolver,
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,
            )?.substringBefore('/')
        }.getOrNull()
        if (ime != null && pkg == ime) return true
        // 系统分区预置的应用/组件一律放行 (含被厂商升级覆盖过的系统应用)
        return isSystemPartitionPackage(pkg)
    }

    // PackageManager 查询失败时的常见系统 UI 包名兜底 (AOSP 锁屏/设置 + vivo 锁屏指纹/音量/桌面/i管家)
    private val fallbackSystemUiPackages = setOf(
        "com.android.keyguard",
        "com.android.settings",
        "com.bbk.settings",
        "com.vivo.systemui",
        "com.bbk.launcher2",
        "com.iqoo.secure",
        "com.iflytek.inputmethod", // 讯飞输入法: 打字永远不拦
    )

    // 系统分区判定结果按包名缓存, 避免无障碍事件线程上反复走 binder 查询
    private val systemPackageCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    private fun isSystemPartitionPackage(pkg: String): Boolean =
        systemPackageCache.computeIfAbsent(pkg) { p ->
            runCatching {
                val info = appContext.packageManager.getApplicationInfo(p, 0)
                info.flags and (
                    android.content.pm.ApplicationInfo.FLAG_SYSTEM or
                        android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                    ) != 0
            }.getOrDefault(false)
        }

    // 设备的桌面包集合 (HOME intent 解析, 进程内缓存; 桌面包基本不变)
    private val homePackages: Set<String> by lazy {
        val set = mutableSetOf<String>()
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            appContext.packageManager.queryIntentActivities(intent, 0)
                .forEach { set.add(it.activityInfo.packageName) }
        }.onFailure { Log.w(TAG, "resolve home packages failed", it) }
        set
    }
}