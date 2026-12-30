package com.mustafadroid.app.engine

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import androidx.core.net.toUri
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** Diğer uygulamaların üstüne konan katmanlar: kendi ekranlarımız, çekmece, çubuk, animasyon, karartma ve kenar şeritleri. */
@Suppress("DEPRECATION") // Katman pencerelerinde klavye payı için başka yol yok.
class Layers(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = context.getSystemService(WindowManager::class.java)
    private val views = ConcurrentHashMap<String, View>()
    /** Kilit ekranının üstündeki şeritler erişilebilirlik servisinin penceresidir; her katman eklendiği yerden kaldırılır. */
    private val homes = ConcurrentHashMap<String, WindowManager>()
    private val timers = HashMap<String, Runnable>()
    private val closing = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
    private val screen get() = context.resources.displayMetrics
    private var lockHome: UiService? = null
    fun has(key: String) = views.containsKey(key)

    private fun params(w: Int, h: Int, flags: Int, where: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply { gravity = where }

    /** Ana iş parçacığında çağrılır. Süre dolunca katman kendiliğinden kalkar. */
    private fun put(key: String, v: View, p: WindowManager.LayoutParams, seconds: Long = 0, home: WindowManager = wm) {
        drop(key)
        home.addView(v, p)
        homes[key] = home
        views[key] = v
        if (seconds > 0) { val r = Runnable { drop(key) }; timers[key] = r; main.postDelayed(r, seconds * 1000) }
    }

    private fun drop(key: String) {
        timers.remove(key)?.let(main::removeCallbacks)
        val v = views.remove(key) ?: return
        (homes.remove(key) ?: wm).let { runCatching { it.removeView(v) } }
        closing.remove(key)?.complete(Unit)
        if (key.startsWith(SCENE)) Engine.fire(Event("scene", mapOf("name" to key.removePrefix(SCENE), "what" to "off")))
        if (key == "drawer") Engine.fire(Event("drawer", mapOf("state" to "off")))
    }

    suspend fun hide(key: String) = withContext(Dispatchers.Main) { drop(key) }

    private fun card(radius: Int = 16) = GradientDrawable().apply { setColor(0xFF2A1F3D.toInt()); cornerRadius = dp(radius).toFloat() }
    private fun label(text: String, size: Float) = TextView(context).apply { this.text = text; textSize = size; setTextColor(Color.WHITE) }

    // --- Kendi ekranlarımız ---
    suspend fun showScene(a: Item, fill: (String) -> String) {
        val key = SCENE + a["name"].trim()
        val closed = CompletableDeferred<Unit>()
        // Resimler ana iş parçacığını bekletmeden açılır.
        val items = Nested.decode(a["items"]).filter { it.enabled }.map { i -> i.copy(params = i.params.mapValues { fill(it.value) }) }
        val images = withContext(Dispatchers.IO) { items.filter { it.type == "image" }.associate { i -> i.id to runCatching { drawable(i["uri"].ifBlank { i["image"] }) }.getOrNull() } }
        withContext(Dispatchers.Main) {
            val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20)) }
            if (a["title"].isNotBlank()) box.addView(label(a["title"], 20f))
            items.forEach { box.addView(element(key, it, images[it.id]), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }) }
            val full = a["mode"] == "full"
            // Geri tuşu ekranı kapatır; düğmesi olmayan bir ekran telefonu kilitlemesin.
            val root = object : FrameLayout(context) {
                override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                    if (e.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
                    if (e.action == KeyEvent.ACTION_UP) drop(key)
                    return true
                }
            }
            root.background = card(if (full) 0 else 20)
            root.addView(ScrollView(context).apply { addView(box) })
            if (full) root.addView(label("✕", 22f).apply { setPadding(dp(16), dp(12), dp(16), dp(12)); contentDescription = "Kapat"; setOnClickListener { drop(key) } },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
            val p = params(if (full) WindowManager.LayoutParams.MATCH_PARENT else (screen.widthPixels * 0.88f).toInt(), if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
                if (full) 0 else WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, Gravity.CENTER)
            p.dimAmount = 0.4f
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            put(key, root, p)
            closing[key] = closed
        }
        Engine.fire(Event("scene", mapOf("name" to a["name"].trim(), "what" to "on")))
        if (a["wait"] == "yes") closed.await()
    }

    suspend fun hideScenes(name: String) = withContext(Dispatchers.Main) { views.keys.filter { it.startsWith(SCENE) && (name.isBlank() || it == SCENE + name.trim()) }.forEach(::drop) }
    fun sceneShown(name: String) = has(SCENE + name.trim())

    private fun element(key: String, i: Item, image: Drawable?): View {
        fun save(value: String) = Engine.setVar(i["var"].trim(), value)
        val now = Engine.store.vars.value[i["var"].trim()].orEmpty()
        return when (i.type) {
            "button" -> Button(context).apply {
                text = i["text"]; isAllCaps = false; setTextColor(0xFF2A1F3D.toInt()); textSize = 16f
                background = RippleDrawable(ColorStateList.valueOf(0x332A1F3D), GradientDrawable().apply { setColor(0xFFFFC42E.toInt()); cornerRadius = dp(16).toFloat() }, null)
                setOnClickListener {
                    Engine.fire(Event("scene", mapOf("name" to key.removePrefix(SCENE), "what" to "button", "button" to i["text"])))
                    if (i["close"] == "yes") drop(key)
                }
            }
            "input" -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(i["label"], 14f))
                addView(EditText(context).apply {
                    setText(now); setTextColor(Color.WHITE)
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                        override fun afterTextChanged(s: Editable?) = save(s?.toString().orEmpty())
                    })
                })
            }
            "switch" -> Switch(context).apply {
                text = i["label"]; setTextColor(Color.WHITE); isChecked = now == "evet"
                if (now.isEmpty()) save("hayır")
                setOnCheckedChangeListener { _, on -> save(if (on) "evet" else "hayır") }
            }
            "slider" -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val top = i["max"].toDoubleOrNull()?.toInt()?.coerceAtLeast(1) ?: 100
                val title = label("${i["label"]}: ${now.ifEmpty { "0" }}", 14f)
                if (now.isEmpty()) save("0")
                addView(title)
                addView(SeekBar(context).apply {
                    max = top; progress = now.toDoubleOrNull()?.toInt() ?: 0
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(s: SeekBar?, value: Int, user: Boolean) { title.text = "${i["label"]}: $value" }
                        override fun onStartTrackingTouch(s: SeekBar?) = Unit
                        override fun onStopTrackingTouch(s: SeekBar) = save("${s.progress}")
                    })
                })
            }
            "progress" -> ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = i["value"].toDoubleOrNull()?.toInt()?.coerceIn(0, 100) ?: 0 }
            "image" -> ImageView(context).apply { adjustViewBounds = true; maxHeight = screen.heightPixels / 2; if (image != null) { setImageDrawable(image); play(image) } }
            else -> label(i["text"], when (i["size"]) { "small" -> 13f; "large" -> 26f; else -> 17f })
        }
    }

    private fun drawable(uri: String): Drawable {
        if (uri.isBlank()) error("resim seçilmemiş")
        val u = uri.trim().toUri()
        if (Build.VERSION.SDK_INT < 28) return context.contentResolver.openInputStream(u).use { Drawable.createFromStream(it, null) } ?: error("resim açılamadı")
        return ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.contentResolver, u)) { d, info, _ ->
            // Büyük fotoğraf belleği doldurmasın.
            val big = maxOf(info.size.width, info.size.height)
            if (big > 1600) d.setTargetSampleSize((big + 1599) / 1600)
        }
    }
    private fun play(d: Drawable) { if (Build.VERSION.SDK_INT >= 28 && d is AnimatedImageDrawable) d.start() }

    // --- Çubuk ve animasyon ---
    private fun touchable(what: String) = Engine.items("overlay_click").any { it["what"] == what }
    private fun flags(what: String) = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or if (touchable(what)) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    private fun clicks(v: View, what: String) {
        if (!touchable(what)) return
        v.setOnClickListener { Engine.fire(Event("overlay_click", mapOf("what" to what, "how" to "tap"))) }
        v.setOnLongClickListener { Engine.fire(Event("overlay_click", mapOf("what" to what, "how" to "long"))); true }
    }

    suspend fun bar(level: Long, color: String, side: String, seconds: Long) = withContext(Dispatchers.Main) {
        val v = View(context).apply { setBackgroundColor(when (color) { "green" -> 0xFF35B871; "red" -> 0xFFE5484D; "yellow" -> 0xFFF5C542; "white" -> 0xFFFFFFFF; else -> 0xFF3E8EF7 }.toInt()) }
        clicks(v, "bar")
        put("bar", v, params((screen.widthPixels * level / 100).toInt().coerceAtLeast(1), dp(6), flags("bar") or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            (if (side == "bottom") Gravity.BOTTOM else Gravity.TOP) or Gravity.START).apply { if (!touchable("bar")) alpha = 0.8f }, seconds)
    }

    suspend fun animation(uri: String, size: Long, side: String, seconds: Long) {
        val d = withContext(Dispatchers.IO) { drawable(uri) }
        withContext(Dispatchers.Main) {
            val v = ImageView(context).apply { setImageDrawable(d); adjustViewBounds = true }
            clicks(v, "animation")
            play(d)
            val w = (screen.widthPixels * size / 100).toInt()
            put("animation", v, params(w, w * d.intrinsicHeight / d.intrinsicWidth.coerceAtLeast(1), flags("animation"),
                when (side) { "top" -> Gravity.TOP; "bottom" -> Gravity.BOTTOM; else -> Gravity.CENTER } or Gravity.CENTER_HORIZONTAL).apply { if (!touchable("animation")) alpha = 0.8f }, seconds)
        }
    }

    // --- Karartma, dokunma engeli, ekranı açık tutma, yön ---
    private val passive = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    private val whole = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

    suspend fun dim(level: Long) = withContext(Dispatchers.Main) {
        if (level <= 0) drop("dim")
        else { drop("edge"); put("dim", View(context).apply { setBackgroundColor(Color.BLACK) }, params(-1, -1, passive or whole, Gravity.CENTER).apply { alpha = minOf(level, 80L) / 100f }) }
    }

    // --- Kenar ve kamera ışığı ---
    /** Yanıp sönerek parlayan çizgi; [draw] çizgiyi yerleştirir. */
    private inner class Glow(color: Int, width: Int, private val draw: (Canvas, Paint, Glow) -> Unit) : View(context) {
        private val lines = listOf(3f to 50, 2f to 90, 1f to 255).map { (k, a) -> Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(width) * k; this.color = color; alpha = a } }
        private val pulse = ObjectAnimator.ofFloat(this, ALPHA, 0.35f, 1f).apply { duration = 900; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE }
        override fun onDraw(canvas: Canvas) = lines.forEach { draw(canvas, it, this) }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); pulse.start() }
        override fun onDetachedFromWindow() { pulse.cancel(); super.onDetachedFromWindow() }
    }
    private fun WindowManager.LayoutParams.overCutout() = apply { if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }

    suspend fun edge(color: Int, width: Int, seconds: Long) = withContext(Dispatchers.Main) {
        // İki katman üst üste binince Android alttaki uygulamaya dokunmayı kesiyor.
        if (has("dim")) error("ekran karartması açıkken kenar ışığı yakılamaz")
        val r = dp(28).toFloat()
        put("edge", Glow(color, width) { c, p, v -> c.drawRoundRect(0f, 0f, v.width.toFloat(), v.height.toFloat(), r, r, p) }, params(-1, -1, passive or whole, Gravity.CENTER).overCutout().apply { alpha = 0.8f }, seconds)
    }

    suspend fun ring(color: Int, width: Int, seconds: Long) = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < 29) error("Android 10 gerekiyor")
        val hole = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).cutout?.boundingRects?.firstOrNull { !it.isEmpty } ?: error("bu telefonda kamera deliği bulunamadı")
        // Sistem deliği ekranın kenarına kadar uzatarak bildirir; halka kısa kenara göre çizilir.
        val size = minOf(hole.width(), hole.height()); val pad = dp(width) * 2
        val cy = if (hole.height() > hole.width()) hole.bottom - size / 2 else hole.centerY()
        val p = params(size + pad * 2, size + pad * 2, passive or whole, Gravity.TOP or Gravity.START).overCutout().apply { x = hole.centerX() - size / 2 - pad; y = cy - size / 2 - pad; alpha = 0.8f }
        put("ring", Glow(color, width) { c, paint, v -> c.drawCircle(v.width / 2f, v.height / 2f, size / 2f + dp(width) / 2f, paint) }, p, seconds)
    }

    @SuppressLint("ClickableViewAccessibility") // Dokunuşu yutmak işin kendisi.
    suspend fun block(seconds: Long) = withContext(Dispatchers.Main) {
        if (seconds <= 0) return@withContext drop("block")
        val taps = Streak(700)
        val v = View(context)
        v.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN && taps.hit(SystemClock.elapsedRealtime()) >= 5) main.post { drop("block") }; true }
        put("block", v, params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or whole, Gravity.CENTER), seconds)
    }

    suspend fun awake(on: Boolean, minutes: Long) = withContext(Dispatchers.Main) {
        if (!on) drop("awake") else put("awake", View(context), params(1, 1, passive or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, Gravity.TOP or Gravity.START), minutes * 60)
    }

    suspend fun rotate(mode: String) = withContext(Dispatchers.Main) {
        if (mode == "off") drop("rotate") else put("rotate", View(context), params(1, 1, passive, Gravity.TOP or Gravity.START).apply {
            screenOrientation = when (mode) { "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; "reverse" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE; else -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        })
    }

    /** Bir sonraki dokunuşun yüzde olarak yeri; süre dolarsa null. */
    @SuppressLint("ClickableViewAccessibility")
    suspend fun pick(seconds: Long): String? {
        val got = CompletableDeferred<String>()
        try {
            withContext(Dispatchers.Main) {
                val v = FrameLayout(context).apply { setBackgroundColor(0x553E8EF7); addView(label("Bir yere dokun", 18f), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
                v.setOnTouchListener { _, e ->
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) got.complete("${(e.rawX * 100 / screen.widthPixels).toInt().coerceIn(0, 100)},${(e.rawY * 100 / screen.heightPixels).toInt().coerceIn(0, 100)}")
                    true
                }
                put("pick", v, params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or whole, Gravity.CENTER), seconds)
            }
            return withTimeoutOrNull(seconds * 1000) { got.await() }
        } finally { withContext(NonCancellable) { hide("pick") } }
    }

    /** Android panoyu yalnız öndeki pencereye gösterir; bu yüzden bir anlığına görünmez bir pencere öne gelir. */
    suspend fun clipboard(): String {
        val ready = CompletableDeferred<Unit>()
        try {
            withContext(Dispatchers.Main) {
                val v = object : View(context) { override fun onWindowFocusChanged(on: Boolean) { if (on) ready.complete(Unit) } }
                put("clip", v, params(1, 1, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, Gravity.TOP or Gravity.START), 3)
            }
            withTimeoutOrNull(1500) { ready.await() } ?: error("pano okunamadı")
            return withContext(Dispatchers.Main) {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java).primaryClip
                // Şifre yöneticileri kopyaladıkları metni gizli diye işaretler.
                if (clip == null || clip.itemCount == 0 || clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) ""
                else clip.getItemAt(0).coerceToText(context).toString().take(100_000).also { Engine.clip = it }
            }
        } finally { withContext(NonCancellable) { hide("clip") } }
    }

    // --- Kenar şeritleri ve çekmece ---
    /** Etkin makrolara göre şeritleri kurar. */
    fun update() = main.post {
        val allowed = Accesses.granted(context, Access.OVERLAY)
        val swipes = Engine.items("swipe")
        // Kilit şeridi yalnız kilitliyken durur; kilit açıkken ekranın kenarını kapatmaz.
        val locked = !context.getSystemService(PowerManager::class.java).isInteractive || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val service = UiService.live
        if (service !== lockHome) { views.keys.filter { it.endsWith(":lock") }.forEach(::drop); lockHome = service }
        val want = swipes.mapNotNull { s ->
            val key = "strip:${s["edge"]}:${s["part"]}"
            if (s["lock"] == "on") "$key:lock".takeIf { locked && service != null } else key.takeIf { allowed }
        }.toSet()
        views.keys.filter { it.startsWith("strip:") && it !in want }.forEach(::drop)
        want.filterNot(::has).forEach { key ->
            val (_, edge, part) = key.split(':')
            val lock = key.endsWith(":lock")
            strip(key, edge, part, false, if (lock) service else null) { Engine.fire(Event("swipe", mapOf("edge" to edge, "part" to part, "lock" to if (lock) "on" else "off"))) }
        }
        if (allowed && Engine.uses("drawer_item")) { if (!has("handle")) strip("handle", "right", "center", true) { openDrawer() } } else drop("handle")
    }

    @SuppressLint("ClickableViewAccessibility") // Yalnız kaydırma hareketi dinleniyor.
    private fun strip(key: String, edge: String, part: String, visible: Boolean, service: UiService? = null, onSwipe: () -> Unit) {
        val v = View(context)
        if (visible) v.background = GradientDrawable().apply { setColor(0x883E8EF7.toInt()); cornerRadius = dp(4).toFloat() }
        var start = 0f
        var fired = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { start = e.rawX; fired = false }
                MotionEvent.ACTION_MOVE -> if (!fired && abs(e.rawX - start) > dp(40)) { fired = true; onSwipe() }
            }
            true
        }
        val h = if (visible) dp(96) else screen.heightPixels / 4
        runCatching {
            put(key, v, params(dp(if (visible) 8 else if (service != null) 28 else 14), h, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, (if (edge == "right") Gravity.END else Gravity.START) or when (part) { "top" -> Gravity.TOP; "bottom" -> Gravity.BOTTOM; else -> Gravity.CENTER_VERTICAL })
                .apply { if (part != "center") y = dp(64); if (service != null) type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY },
                home = service?.getSystemService(WindowManager::class.java) ?: wm)
        }.onFailure { Engine.store.addLog("Hata, kenar şeridi: ${it.message}") }
    }

    private fun openDrawer() {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(24)); addView(label("Makrolar", 18f)) }
        val labels = Engine.items("drawer_item").map { it["text"] }.filter { it.isNotBlank() }.distinct()
        if (labels.isEmpty()) box.addView(label("\"Çekmecedeki düğme\" tetikleyicili makro yok.", 14f))
        labels.forEach { t ->
            box.addView(Button(context).apply { text = t; isAllCaps = false; setOnClickListener { drop("drawer"); Engine.fire(Event("drawer_item", mapOf("text" to t))) } })
        }
        val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) drop("drawer"); return true }; return super.dispatchKeyEvent(e) }
            @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) drop("drawer"); return true }
        }
        root.background = card()
        root.addView(ScrollView(context).apply { addView(box) })
        put("drawer", root, params((screen.widthPixels * 0.6f).toInt(), WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, Gravity.END))
        Engine.fire(Event("drawer", mapOf("state" to "on")))
    }
    suspend fun drawer(on: Boolean) = withContext(Dispatchers.Main) { if (on) openDrawer() else drop("drawer") }

    private companion object { const val SCENE = "scene:" }
}
