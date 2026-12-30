package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import kotlin.math.abs

/** Diğer uygulamaların üstünde duran yazı ve düğmeler. Bütün görünüm işleri ana iş parçacığında yapılır. */
class Overlays(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = context.getSystemService(WindowManager::class.java)
    private val buttons = HashMap<String, View>()
    private var note: View? = null
    private val hide = Runnable { note?.let(::remove); note = null }

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
    private fun remove(v: View) { runCatching { wm.removeView(v) } }

    private fun view(text: String, size: Float, radius: Int) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply { setColor(0xE61F2A44.toInt()); cornerRadius = dp(radius).toFloat() }
    }

    private fun params(flags: Int) = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or flags, PixelFormat.TRANSLUCENT)

    fun showText(text: String, seconds: Long, side: String) = main.post {
        main.removeCallbacks(hide)
        hide.run()
        val v = view(text, 16f, 12)
        // Yazı dokunuşları engellemez, alttaki uygulamaya geçirir.
        val p = params(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply {
            gravity = when (side) { "center" -> Gravity.CENTER; "bottom" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL }
            if (side != "center") y = dp(64)
            alpha = 0.8f // Android 12, daha opak yazının altına dokunmayı engelliyor.
        }
        runCatching { wm.addView(v, p) }.onSuccess { note = v }.onFailure { Engine.store.addLog("Hata, ekran yazısı: ${it.message}") }
        if (seconds > 0) main.postDelayed(hide, seconds * 1000)
    }

    fun hideText() = main.post { main.removeCallbacks(hide); hide.run() }

    fun setButtons(labels: Set<String>) = main.post {
        val wanted = if (Accesses.granted(context, Access.OVERLAY)) labels else emptySet()
        (buttons.keys - wanted).toList().forEach { buttons.remove(it)?.let(::remove) }
        (wanted - buttons.keys).forEach { addButton(it, buttons.size) }
    }

    @SuppressLint("ClickableViewAccessibility") // Sürükleme ve dokunma birlikte ele alınıyor; performClick çağrılıyor.
    private fun addButton(label: String, index: Int) {
        val v = view(label, 18f, 28)
        val p = params(0).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(160 + index * 64) }
        v.setOnClickListener { Engine.fire(Event("floating", mapOf("text" to label))) }
        var startX = 0f; var startY = 0f; var baseX = 0; var baseY = 0; var dragged = false
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = e.rawX; startY = e.rawY; baseX = p.x; baseY = p.y; dragged = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - startX) > dp(8) || abs(e.rawY - startY) > dp(8)) dragged = true
                    if (dragged) { p.x = baseX + (e.rawX - startX).toInt(); p.y = baseY + (e.rawY - startY).toInt(); runCatching { wm.updateViewLayout(view, p) } }
                }
                MotionEvent.ACTION_UP -> if (!dragged) view.performClick()
            }
            true
        }
        runCatching { wm.addView(v, p) }.onSuccess { buttons[label] = v }.onFailure { Engine.store.addLog("Hata, yüzen düğme: ${it.message}") }
    }
}
