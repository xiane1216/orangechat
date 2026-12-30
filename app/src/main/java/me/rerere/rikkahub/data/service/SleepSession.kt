/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.rerere.rikkahub.ui.activity.SleepActivity
import java.io.File

/**
 * 「一起睡觉」状态.
 * - 接受邀请后进入睡觉: 记下开始时间和会话, 极端锁定式拦截 (AppLockGuard 读 isActive),
 *   亮屏时直接弹出睡觉页 (SleepActivity 带 showWhenLocked, 不用先解锁).
 * - 结束睡觉: 清状态, 由 ChatService.notifySleepEnded 写记录卡 + 同步手环 + 让他回一句.
 * 壁纸 / 压暗 也存在这里 (设置 → 显示 → 睡觉锁屏).
 */
object SleepSession {
    private const val TAG = "SleepSession"
    private const val PREFS = "sleep_session"
    private const val KEY_ACTIVE = "active"
    private const val KEY_START = "start_ms"
    private const val KEY_CONV = "conversation_id"
    private const val KEY_DIM = "wallpaper_dim"
    private const val WALLPAPER_FILE = "sleep_wallpaper.jpg"

    private lateinit var appContext: Context
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _wallpaperVersion = MutableStateFlow(0L)
    val wallpaperVersion: StateFlow<Long> = _wallpaperVersion.asStateFlow()

    @Volatile private var screenReceiver: BroadcastReceiver? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun init(context: Context) {
        appContext = context.applicationContext
        _active.value = prefs(appContext).getBoolean(KEY_ACTIVE, false)
        if (_active.value) registerScreenReceiver()
    }

    fun isActive(context: Context): Boolean = prefs(context).getBoolean(KEY_ACTIVE, false)
    fun startMs(context: Context): Long = prefs(context).getLong(KEY_START, 0L)
    fun conversationId(context: Context): String? = prefs(context).getString(KEY_CONV, null)

    fun start(context: Context, conversationId: String) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
        prefs(context).edit()
            .putBoolean(KEY_ACTIVE, true)
            .putLong(KEY_START, System.currentTimeMillis())
            .putString(KEY_CONV, conversationId)
            .apply()
        _active.value = true
        AppLockGuard.refresh()
        registerScreenReceiver()
        showSleepPage(context)
    }

    /** 结束睡觉, 返回 (会话 id, 开始时间); 本来没在睡则返回 null */
    fun end(context: Context): Pair<String, Long>? {
        val p = prefs(context)
        if (!p.getBoolean(KEY_ACTIVE, false)) return null
        val conv = p.getString(KEY_CONV, null)
        val start = p.getLong(KEY_START, 0L)
        p.edit().putBoolean(KEY_ACTIVE, false).apply()
        _active.value = false
        AppLockGuard.refresh()
        unregisterScreenReceiver()
        return if (conv != null) conv to start else null
    }

    fun showSleepPage(context: Context, blockedPackage: String? = null) {
        runCatching {
            val intent = Intent(context, SleepActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                if (blockedPackage != null) putExtra(SleepActivity.EXTRA_BLOCKED, blockedPackage)
            }
            context.startActivity(intent)
        }.onFailure { Log.e(TAG, "showSleepPage failed", it) }
    }

    // 亮屏 → 直接盖上睡觉页 (不用解锁)
    private fun registerScreenReceiver() {
        if (!::appContext.isInitialized || screenReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_ON && isActive(c)) showSleepPage(c)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext, r, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiver = r
        }.onFailure { Log.e(TAG, "register screen receiver failed", it) }
    }

    private fun unregisterScreenReceiver() {
        val r = screenReceiver ?: return
        runCatching { appContext.unregisterReceiver(r) }
        screenReceiver = null
    }

    // ---- 壁纸 ----
    fun wallpaperFile(context: Context): File = File(context.filesDir, WALLPAPER_FILE)
    fun hasCustomWallpaper(context: Context): Boolean = wallpaperFile(context).exists()

    fun setWallpaper(context: Context, uri: android.net.Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            wallpaperFile(context).outputStream().use { input.copyTo(it) }
        } ?: return false
        _wallpaperVersion.value = System.currentTimeMillis()
        true
    }.getOrDefault(false)

    fun clearWallpaper(context: Context) {
        runCatching { wallpaperFile(context).delete() }
        _wallpaperVersion.value = System.currentTimeMillis()
    }

    fun isDim(context: Context): Boolean = prefs(context).getBoolean(KEY_DIM, true)
    fun setDim(context: Context, dim: Boolean) {
        prefs(context).edit().putBoolean(KEY_DIM, dim).apply()
        _wallpaperVersion.value = System.currentTimeMillis()
    }
}
