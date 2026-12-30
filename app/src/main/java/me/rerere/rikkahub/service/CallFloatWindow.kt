package me.rerere.rikkahub.service

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.ui.pages.voice.voiceCallAvatarFile
import kotlin.math.abs

/**
 * 通话悬浮小窗 (系统级, 像微信): App 退到后台时挂在屏幕上, 回到 App 自动收起.
 * 需要"悬浮窗"权限 (SYSTEM_ALERT_WINDOW); 没开权限时什么也不做, 不报错.
 * 用原生 View 画, 不走 Compose, 避免在 WindowManager 里挂 Compose 的生命周期麻烦.
 * 外观对齐 App 内小窗: 宽 68dp, 头像 40dp, 下面一行计时, 深色磨砂圆角.
 */
class CallFloatWindow(
    private val context: Context,
    private val conversationIdProvider: () -> String?,
    private val callStartTimeProvider: () -> Long,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var timerView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    // 记住上次拖到的位置, 下次再出现还在那儿
    private var lastX: Int? = null
    private var lastY: Int? = null

    private val tick = object : Runnable {
        override fun run() {
            timerView?.text = formatDuration()
            handler.postDelayed(this, 1000)
        }
    }

    fun canShow(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun show() {
        handler.post { showInternal() }
    }

    fun hide() {
        handler.post { hideInternal() }
    }

    private fun showInternal() {
        if (root != null) return
        if (!canShow()) {
            Log.d(TAG, "没有悬浮窗权限, 不显示系统小窗")
            return
        }
        val avatarPx = dp(40)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(9), dp(8), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#E62B2A2E"))
                setStroke(1, Color.parseColor("#22FFFFFF"))
            }
            elevation = dp(6).toFloat()
        }

        val avatar = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
            val file = context.voiceCallAvatarFile
            val bmp = if (file.exists()) runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }.getOrNull() else null
            if (bmp != null) {
                setImageBitmap(bmp)
            } else {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#55605C66"))
                }
            }
        }
        container.addView(avatar, LinearLayout.LayoutParams(avatarPx, avatarPx))

        val timer = TextView(context).apply {
            setTextColor(Color.parseColor("#DDEDEBEF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            letterSpacing = 0.04f
            gravity = Gravity.CENTER
            text = formatDuration()
        }
        container.addView(
            timer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) }
        )

        val widthPx = dp(68)
        val p = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lastX ?: (screenWidth() - widthPx - dp(10))
            y = lastY ?: (screenHeight() / 4)
        }

        setupTouch(container, p, widthPx)

        try {
            windowManager.addView(container, p)
        } catch (e: Exception) {
            Log.e(TAG, "添加系统小窗失败", e)
            return
        }
        root = container
        timerView = timer
        params = p
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun hideInternal() {
        handler.removeCallbacks(tick)
        val v = root ?: return
        runCatching { windowManager.removeView(v) }
        root = null
        timerView = null
        params = null
    }

    private fun setupTouch(view: View, p: WindowManager.LayoutParams, widthPx: Int) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false
        val threshold = dp(6)
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x; startY = p.y
                    touchX = e.rawX; touchY = e.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX
                    val dy = e.rawY - touchY
                    if (abs(dx) > threshold || abs(dy) > threshold) dragging = true
                    if (dragging) {
                        p.x = startX + dx.toInt()
                        p.y = (startY + dy.toInt()).coerceIn(0, screenHeight() - dp(80))
                        runCatching { windowManager.updateViewLayout(view, p) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        openCallPage()
                    } else {
                        snapToEdge(view, p, widthPx)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToEdge(view: View, p: WindowManager.LayoutParams, widthPx: Int) {
        val target = if (p.x + widthPx / 2 < screenWidth() / 2) dp(10)
        else screenWidth() - widthPx - dp(10)
        android.animation.ValueAnimator.ofInt(p.x, target).apply {
            duration = 220
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                p.x = it.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, p) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    lastX = p.x
                    lastY = p.y
                }
            })
            start()
        }
    }

    private fun openCallPage() {
        runCatching {
            val intent = Intent(context, RouteActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                conversationIdProvider()?.let { putExtra("openVoiceCallConversationId", it) }
            }
            context.startActivity(intent)
        }.onFailure { Log.e(TAG, "从小窗回到通话页失败", it) }
    }

    private fun formatDuration(): String {
        val start = callStartTimeProvider()
        if (start <= 0L) return "通话中"
        val s = ((System.currentTimeMillis() - start) / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics
    ).toInt()

    private fun screenWidth(): Int = context.resources.displayMetrics.widthPixels
    private fun screenHeight(): Int = context.resources.displayMetrics.heightPixels

    companion object {
        private const val TAG = "CallFloatWindow"
    }
}
