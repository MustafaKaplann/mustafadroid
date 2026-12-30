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
    @Volatile var textShown = false; private set
    private val hide = Runnable { note?.let { remove(it); note = null; textShown = false; Engine.fire(Event("overlay_text", mapOf("state" to "off"))) } }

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
        note?.let(::remove); note = null
        val v = view(text, 16f, 12)
        val click = Engine.items("overlay_click").any { it["what"] == "text" }
        if (click) {
            v.setOnClickListener { Engine.fire(Event("overlay_click", mapOf("what" to "text", "how" to "tap"))) }
            v.setOnLongClickListener { Engine.fire(Event("overlay_click", mapOf("what" to "text", "how" to "long"))); true }
        }
        // Dokunma tetikleyicisi yoksa yazı dokunuşları engellemez, alttaki uygulamaya geçirir.
        val p = params(if (click) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply {
            gravity = when (side) { "center" -> Gravity.CENTER; "bottom" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL }
            if (side != "center") y = dp(64)
            if (!click) alpha = 0.8f // Android 12, daha opak yazının altına dokunmayı engelliyor.
        }
        runCatching { wm.addView(v, p) }.onSuccess { note = v; if (!textShown) { textShown = true; Engine.fire(Event("overlay_text", mapOf("state" to "on"))) } }.onFailure { Engine.store.addLog("Hata, ekran yazısı: ${it.message}") }
        if (seconds > 0) main.postDelayed(hide, seconds * 1000)
    }

    fun hideText() = main.post { main.removeCallbacks(hide); hide.run() }

    private class Look(val visible: Boolean, val size: Long, val alpha: Long)
    private val looks = HashMap<String, Look>()
    private val visible = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun shown(label: String) = label in visible

    /** Ayar, uygulama yeniden başlayana kadar geçerlidir. */
    fun configure(label: String, visible: Boolean, size: Long, alpha: Long) {
        if (Engine.items("floating").none { it["text"] == label }) error("bu yazıda bir yüzen düğme yok")
        main.post { looks[label] = Look(visible, size, alpha); buttons[label]?.let { dress(label, it) } }
    }
    private fun dress(label: String, v: View) {
        val k = looks[label] ?: Look(true, 100, 100)
        (v as TextView).textSize = 18f * k.size / 100
        v.alpha = k.alpha / 100f
        v.visibility = if (k.visible) View.VISIBLE else View.GONE
        if (k.visible) visible += label else visible -= label
    }

    fun setButtons(labels: Set<String>) = main.post {
        val wanted = if (Accesses.granted(context, Access.OVERLAY)) labels else emptySet()
        (buttons.keys - wanted).toList().forEach { buttons.remove(it)?.let(::remove); visible -= it }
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
        runCatching { wm.addView(v, p) }.onSuccess { buttons[label] = v; dress(label, v) }.onFailure { Engine.store.addLog("Hata, yüzen düğme: ${it.message}") }
    }
}
