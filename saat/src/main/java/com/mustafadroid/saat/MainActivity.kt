package com.mustafadroid.saat

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.mustafadroid.ortak.WatchLink
import kotlin.concurrent.thread

/** Telefondaki makroların saat düğmeleri. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var buttons: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val side = resources.displayMetrics.widthPixels / 8 // Yuvarlak ekranın kenarları kesik.
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(side, side, side, side * 2) }
        status = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f }
        buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(button("Yenile") { load() }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root); requestFocus() })
        val wanted = buildList { if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }
        if (Phone.allowed(this)) begin() else { status.text = "Telefonla konuşmak için izin ver"; requestPermissions(wanted.toTypedArray(), 1) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (Phone.allowed(this)) begin() else status.text = "Yakındaki cihazlar izni olmadan çalışmaz. Saatin ayarlarından aç."
    }

    private fun begin() { LinkService.start(this); load() }
    private fun button(text: String, click: (Button) -> Unit) = Button(this).apply { this.text = text; isAllCaps = false; setOnClickListener { click(this) } }

    /** Yanıt geldiğinde ekran kapanmış olabilir. */
    private fun ask(m: WatchLink.Message, done: (Result<WatchLink.Message>) -> Unit) {
        val c = applicationContext
        thread(isDaemon = true) { val r = runCatching { Phone.ask(c, m).also { if (it.what != "ok") error(it.text) } }; runOnUiThread { if (!isDestroyed) done(r) } }
    }

    private fun load() {
        if (!Phone.allowed(this)) return
        status.text = "Telefona soruluyor…"
        ask(WatchLink.Message("list")) { r ->
            buttons.removeAllViews()
            status.text = r.exceptionOrNull()?.message ?: "Makrolar"
            r.getOrNull()?.list.orEmpty().forEach { name ->
                buttons.addView(button(name) { b -> b.isEnabled = false; ask(WatchLink.Message("press", name)) { p -> b.isEnabled = true; status.text = if (p.isSuccess) "$name: gönderildi" else p.exceptionOrNull()?.message } }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
        }
    }
}
