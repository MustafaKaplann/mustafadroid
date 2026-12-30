package com.mustafadroid.app.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.FingerprintGestureController
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.core.Lists
import com.mustafadroid.app.core.switchState
import kotlinx.coroutines.*
import java.util.Locale

/**
 * Ekranı okuma ve ekrana dokunma. Ekran içeriği yalnız bunu kullanan makro çalışırken okunur;
 * olay dinleme de yalnız ilgili tetikleyici varken açılır. Okunan metin günlüğe yazılmaz.
 */
class UiService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Job? = null
    private val visible = HashSet<String>()

    override fun onServiceConnected() {
        live = this
        Engine.layers.update()
        scope.launch { Engine.store.macros.collect { listenAsNeeded() } }
        scope.launch { Engine.store.paused.collect { listenAsNeeded() } }
        scope.launch { Engine.changes.collect { listenAsNeeded() } }
    }

    override fun onDestroy() {
        if (live === this) { live = null; Engine.layers.update() }
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun listenAsNeeded() = withContext(Dispatchers.Main) {
        val info = serviceInfo ?: return@withContext
        var types = 0
        if (Engine.uses("screen_text")) types = types or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        if (Engine.uses("screen_text", "recents")) types = types or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (Engine.uses("ui_click", "clipboard")) types = types or AccessibilityEvent.TYPE_VIEW_CLICKED
        if (Engine.uses("toast", "clipboard")) types = types or AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
        if (Engine.uses("keyboard")) { types = types or AccessibilityEvent.TYPE_WINDOWS_CHANGED; if (keyboard == null) keyboard = keyboardVisible() } else keyboard = null
        info.eventTypes = types
        val base = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        info.flags = if (Engine.uses("volume_key", "volume_long")) base or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS else base
        val finger = Engine.uses("fingerprint")
        if (finger) info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FINGERPRINT_GESTURES
        serviceInfo = info
        if (finger != swipes) {
            swipes = finger
            if (finger) { fingerprintGestureController.registerFingerprintGestureCallback(fingers, null); delay(3000); if (swipes && !fingerprintGestureController.isGestureDetectionAvailable) Engine.store.addLog("Parmak izi okuyucusu kaydırmayı bildirmiyor; telefon desteklemiyor olabilir") }
            else fingerprintGestureController.unregisterFingerprintGestureCallback(fingers)
        }
    }

    private var swipes = false
    private val fingers = object : FingerprintGestureController.FingerprintGestureCallback() {
        override fun onGestureDetected(gesture: Int) {
            val dir = when (gesture) {
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_UP -> "up"; FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_DOWN -> "down"
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_LEFT -> "left"; FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_RIGHT -> "right"; else -> return
            }
            Engine.fire(Event("fingerprint", mapOf("dir" to dir)))
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val app = event?.packageName?.toString().orEmpty()
        fun words() = event?.text.orEmpty().joinToString(" ").ifBlank { event?.contentDescription?.toString().orEmpty() }.trim()
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (Engine.uses("clipboard") && words().trim().lowercase(Locale.forLanguageTag("tr")) in copyWords) Engine.copied()
                if (!event.isPassword) Engine.fire(Event("ui_click", mapOf("app_package" to app, "app_name" to Engine.appName(app), "clicked_text" to words())))
                return
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                // Bildirimler de bu türle gelir; onlar için ayrı tetikleyici var.
                if (event.className?.contains("Toast") == true && app != packageName && Engine.uses("clipboard") && copyToast.containsMatchIn(words())) Engine.copied()
                if (event.className?.contains("Toast") == true && app != packageName) Engine.fire(Event("toast", mapOf("app_package" to app, "app_name" to Engine.appName(app), "toast_text" to words())))
                return
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val now = keyboardVisible()
                if (keyboard != null && keyboard != now) Engine.fire(Event("keyboard", mapOf("state" to if (now) "on" else "off")))
                keyboard = now
                return
            }
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && Engine.uses("recents") && event.className?.contains("recents", ignoreCase = true) == true) Engine.fire(Event("recents"))
        if (!Engine.uses("screen_text")) return
        // Ekran sürekli değişirken her olayda değil, en çok yarım saniyede bir okunur.
        if (pending?.isActive == true) return
        pending = scope.launch { delay(500); checkTexts() }
    }

    private fun checkTexts() {
        val wanted = Engine.items("screen_text").map { it["text"] }.filter { it.isNotBlank() }.toSet()
        val screen = readScreen()
        val now = wanted.filter { screen.contains(it, ignoreCase = true) }.toSet()
        val fresh = synchronized(visible) { (now - visible).also { visible.clear(); visible += now } }
        fresh.forEach { Engine.fire(Event("screen_text", mapOf("text" to it))) }
    }

    private var keyboard: Boolean? = null
    private var swallowed = 0
    private var longJob: Job? = null
    @Volatile private var longDone = false
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> "up"; KeyEvent.KEYCODE_VOLUME_DOWN -> "down"; else -> return false }
        val block = Engine.items("volume_key").any { it["key"] == key && it["block"] == "yes" }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val long = Engine.items("volume_long").any { it["key"] == key }
            swallowed = if (block || long) event.keyCode else 0
            if (event.repeatCount == 0) {
                if (long) { longDone = false; longJob = scope.launch { delay(600); longDone = true; Engine.fire(Event("volume_long", mapOf("key" to key))) } }
                Engine.fire(Event("volume_key", mapOf("key" to key)))
            }
            return block || long
        }
        longJob?.let {
            it.cancel(); longJob = null
            // Tuş uzun basış için tutulmuştu; kısa basıldıysa sesi biz değiştiririz.
            if (!longDone && !block) getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(if (key == "up") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
        }
        // Basılışı yutulan tuşun bırakılışı da yutulmalı.
        return event.keyCode == swallowed
    }

    override fun onInterrupt() = Unit

    fun keyboardVisible() = windows.orEmpty().any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    /** Şifre kutuları atlanır. */
    private fun walk(visit: (AccessibilityNodeInfo) -> Boolean) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        rootInActiveWindow?.let(queue::addLast)
        var seen = 0
        while (queue.isNotEmpty() && seen++ < 3000) {
            val n = queue.removeFirst()
            if (n.isVisibleToUser && !n.isPassword && visit(n)) return
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::addLast)
        }
    }

    private fun label(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription)?.toString().orEmpty()

    fun readScreen(): String {
        val out = LinkedHashSet<String>()
        walk { n -> label(n).trim().takeIf { it.isNotEmpty() }?.let(out::add); false }
        return out.joinToString("\n").take(20_000)
    }

    suspend fun clickText(text: String) {
        val wanted = text.trim().ifEmpty { error("aranacak yazı boş") }
        var exact: AccessibilityNodeInfo? = null
        var partial: AccessibilityNodeInfo? = null
        walk { n ->
            val l = label(n).trim()
            if (l.equals(wanted, ignoreCase = true)) exact = n else if (partial == null && l.contains(wanted, ignoreCase = true)) partial = n
            exact != null
        }
        val found = exact ?: partial ?: error("ekranda bulunamadı: $wanted")
        var target: AccessibilityNodeInfo? = found
        while (target != null && !target.isClickable) target = target.parent
        if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
        val r = Rect().also(found::getBoundsInScreen)
        gesture(Path().apply { moveTo(r.exactCenterX().coerceAtLeast(0f), r.exactCenterY().coerceAtLeast(0f)) }, 60)
    }

    fun textOf(id: String): String = label(rootInActiveWindow?.findAccessibilityNodeInfosByViewId(id)?.firstOrNull { it.isVisibleToUser && !it.isPassword } ?: error("öğe bulunamadı: $id"))

    fun layout(): String {
        val (w, h) = size()
        val rows = ArrayList<Map<String, String>>()
        walk { n ->
            val r = Rect().also(n::getBoundsInScreen)
            if (n.viewIdResourceName != null || label(n).isNotBlank()) rows += mapOf("kimlik" to n.viewIdResourceName.orEmpty(), "metin" to label(n), "tur" to n.className?.toString().orEmpty().substringAfterLast('.'),
                "x" to "${(r.exactCenterX() * 100 / w).toInt()}", "y" to "${(r.exactCenterY() * 100 / h).toInt()}")
            rows.size >= 400
        }
        return Lists.of(rows)
    }

    suspend fun screenshot(): Bitmap {
        if (Build.VERSION.SDK_INT < 30) error("Android 11 gerekiyor")
        repeat(3) {
            val done = CompletableDeferred<Bitmap?>()
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) { done.complete(r.hardwareBuffer.use { Bitmap.wrapHardwareBuffer(it, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) }) }
                override fun onFailure(code: Int) { done.complete(null) }
            })
            withTimeoutOrNull(5000) { done.await() }?.let { return it }
            delay(1100) // Sistem saniyede birden çok görüntü vermiyor.
        }
        error("ekran görüntüsü alınamadı; erişilebilirlik iznini kapatıp yeniden açman gerekebilir")
    }

    /** Düğme ekrana gelene kadar bekler. */
    suspend fun clickId(id: String, wait: Long) {
        val ok = withTimeoutOrNull(wait) {
            while (true) {
                delay(500)
                val n = rootInActiveWindow?.findAccessibilityNodeInfosByViewId(id)?.firstOrNull { it.isVisibleToUser && it.isEnabled } ?: continue
                if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) break
            }
            true
        }
        if (ok == null) error("gönder düğmesi bulunamadı")
    }

    fun typeText(text: String) {
        val box = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: error("seçili bir yazı kutusu yok")
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) error("kutuya yazılamadı")
    }

    private fun size() = resources.displayMetrics.let { it.widthPixels.toFloat() to it.heightPixels.toFloat() }

    suspend fun tap(xPercent: Long, yPercent: Long, long: Boolean) {
        val (w, h) = size()
        gesture(Path().apply { moveTo((w * xPercent / 100).coerceIn(1f, w - 1), (h * yPercent / 100).coerceIn(1f, h - 1)) }, if (long) 800 else 60)
    }

    suspend fun swipe(dir: String) {
        val (w, h) = size()
        val (from, to) = when (dir) {
            "down" -> (w / 2 to h * .3f) to (w / 2 to h * .75f)
            "left" -> (w * .85f to h / 2) to (w * .15f to h / 2)
            "right" -> (w * .15f to h / 2) to (w * .85f to h / 2)
            else -> (w / 2 to h * .75f) to (w / 2 to h * .3f)
        }
        gesture(Path().apply { moveTo(from.first, from.second); lineTo(to.first, to.second) }, 300)
    }

    private suspend fun gesture(path: Path, ms: Long) {
        val done = CompletableDeferred<Boolean>()
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { done.complete(true) }
            override fun onCancelled(d: GestureDescription?) { done.complete(false) }
        }, null)
        if (!ok || withTimeoutOrNull(ms + 3000) { done.await() } != true) error("dokunma tamamlanamadı")
    }

    fun press(key: String) {
        val action = when (key) {
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power" -> GLOBAL_ACTION_POWER_DIALOG
            "lock" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else error("Android 9 gerekiyor")
            "screenshot" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_TAKE_SCREENSHOT else error("Android 9 gerekiyor")
            else -> GLOBAL_ACTION_BACK
        }
        if (!performGlobalAction(action)) error("sistem tuşu çalışmadı")
    }

    private fun words(n: AccessibilityNodeInfo) = listOfNotNull(n.text, n.contentDescription, if (Build.VERSION.SDK_INT >= 30) n.stateDescription else null).joinToString(", ")

    @Suppress("DEPRECATION") private val AccessibilityNodeInfo.on get() = isChecked // Yerine geleni yalnız Android 16 tanıyor.

    /** Hızlı ayar panelindeki kutucuğu istenen duruma getirir. */
    suspend fun quickSwitch(names: List<String>, state: String) {
        press("quick")
        try {
            delay(1200)
            for (page in 0..2) {
                var tile: AccessibilityNodeInfo? = null
                walk { n -> if (n.isClickable && names.any { words(n).startsWith(it, ignoreCase = true) }) tile = n; tile != null }
                val t = tile
                if (t == null) { if (page < 2) { swipe("left"); delay(700) }; continue }
                val now = (if (t.isCheckable) (if (t.on) "on" else "off") else null) ?: switchState(words(t)) ?: error("kutucuğun açık mı kapalı mı olduğu anlaşılamadı")
                if (now != state) { if (!t.performAction(AccessibilityNodeInfo.ACTION_CLICK)) error("kutucuğa dokunulamadı"); delay(700) }
                return
            }
            error("hızlı ayarlarda bulunamadı: ${names.first()}")
        } finally { if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) else repeat(2) { performGlobalAction(GLOBAL_ACTION_BACK); SystemClock.sleep(250) } }
    }

    /** Ayar ekranında adı verilen satırın anahtarını istenen duruma getirir. */
    suspend fun flip(names: List<String>, state: String) {
        var row: AccessibilityNodeInfo? = null
        walk { n -> if (names.any { label(n).contains(it, ignoreCase = true) }) row = n; row != null }
        fun toggle(n: AccessibilityNodeInfo): AccessibilityNodeInfo? = if (n.isCheckable) n else (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::toggle) }
        var at = row ?: error("ayar bulunamadı: ${names.first()}")
        var found = toggle(at)
        // Anahtar yazının kardeşidir; listenin tamamına çıkılırsa başka satırın anahtarı bulunabilir.
        repeat(3) { if (found == null) at.parent?.takeIf { it.collectionInfo == null }?.let { at = it; found = toggle(it) } }
        val s = found ?: error("anahtar bulunamadı: ${names.first()}")
        if (s.on == (state == "on")) return
        var target: AccessibilityNodeInfo? = s
        while (target != null && !target.isClickable) target = target.parent
        if (!s.isEnabled || target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) error("anahtar şu an değiştirilemiyor")
        delay(800)
    }

    companion object {
        private val copyWords = setOf("kopyala", "copy", "kes", "cut", "bağlantıyı kopyala", "metni kopyala", "copy link", "copy text", "mesajı kopyala")
        private val copyToast = Regex("kopyaland|copied", RegexOption.IGNORE_CASE)
        @Volatile var live: UiService? = null
            private set
    }
}
