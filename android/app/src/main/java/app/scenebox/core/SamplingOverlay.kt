package app.scenebox.core

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * 采样时的屏幕小窗：半透明胶囊，实时显示 fps / 温度 / 进度。
 *
 * 特性：
 *  - FLAG_NOT_TOUCHABLE：不挡触摸，不影响游戏操作
 *  - 采样结束或离开页面立刻移除
 *  - 没有悬浮窗权限时静默跳过（不影响采样本身）
 */
object SamplingOverlay {

    private var view: TextView? = null
    private var windowManager: WindowManager? = null

    fun available(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun show(context: Context): Boolean {
        if (!available(context)) return false
        if (view != null) return true
        val density = context.resources.displayMetrics.density

        val text = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 22 * density
                setColor(Color.parseColor("#B310161B"))
                setStroke((1 * density).toInt(), Color.parseColor("#667CE38B"))
            }
            this.text = "采样准备中…"
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (110 * density).toInt()
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return runCatching {
            wm.addView(text, params)
            windowManager = wm
            view = text
            true
        }.getOrDefault(false)
    }

    fun update(text: String) {
        val v = view ?: return
        v.post { v.text = text }
    }

    fun hide() {
        val v = view ?: return
        runCatching { windowManager?.removeView(v) }
        view = null
        windowManager = null
    }
}
