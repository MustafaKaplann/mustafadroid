package com.mustafadroid.app.engine

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.controls.Control
import android.service.controls.ControlsProviderService
import android.service.controls.DeviceTypes
import android.service.controls.actions.ControlAction
import android.service.controls.templates.StatelessTemplate
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.mustafadroid.app.R
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.util.concurrent.Flow
import java.util.function.Consumer

/** Ekranı okuma, kendi ekranlarımız ve menüler. Eylem burada karşılandıysa true. */
class ScreenActions(private val context: Context, private val device: DeviceActions) {
    private val layers get() = Engine.layers

    suspend fun perform(a: Item, fill: (String) -> String, setVar: (String, String) -> Unit): Boolean {
        fun result(value: String) { if (a["var"].isNotBlank()) setVar(a["var"].trim(), value) }
        fun number(key: String, range: LongRange) = with(device) { a.number(key, range) }
        fun over() = device.need(Access.OVERLAY)
        when (a.type) {
            "pixel_color" -> {
                val b = device.screen().screenshot()
                val c = b.getPixel((b.width * number("x", 0L..100L) / 100).toInt().coerceAtMost(b.width - 1), (b.height * number("y", 0L..100L) / 100).toInt().coerceAtMost(b.height - 1))
                result("#%06X".format(c and 0xFFFFFF))
            }
            "find_image" -> withContext(Dispatchers.Default) {
                val image = context.contentResolver.openInputStream(a["image"].toUri()).use { BitmapFactory.decodeStream(it) } ?: error("resim açılamadı")
                val shot = device.screen().screenshot()
                val at = ImageFind.find(shot.pixels(), shot.width, shot.height, image.pixels(), image.width, image.height, number("tolerance", 0L..60L).toInt())
                result(at?.let { "${it.first * 100 / shot.width},${it.second * 100 / shot.height}" }.orEmpty())
            }
            "pick_point" -> { over(); result(layers.pick(number("seconds", 1L..300L)) ?: error("dokunulmadı")) }
            "view_text" -> result(device.screen().textOf(a["id"].trim()))
            "ui_layout" -> result(device.screen().layout())
            "launch_press" -> {
                val s = device.screen()
                device.open(context.packageManager.getLaunchIntentForPackage(a["package"]) ?: error("uygulama bulunamadı"))
                delay(1000)
                withTimeoutOrNull(number("seconds", 1L..120L) * 1000) { while (!s.readScreen().contains(a["text"], ignoreCase = true)) delay(500); true } ?: error("yazı belirmedi: ${a["text"]}")
                s.clickText(a["text"])
            }
            "force_stop" -> forceStop(a["package"])
            "keep_awake" -> { over(); layers.awake(a["state"] == "on", number("minutes", 1L..1440L)) }
            "rotate_force" -> { over(); layers.rotate(a["mode"]) }
            "qr_make" -> result(withContext(Dispatchers.IO) { savePicture(context, qr(a["text"])) })

            "scene_show" -> { over(); layers.showScene(a, fill) }
            "scene_hide" -> layers.hideScenes(a["name"])
            "dialogs_clear" -> Prompts.clear()
            "drawer" -> { over(); layers.drawer(a["state"] == "on") }
            "overlay_bar" -> { over(); layers.bar(number("level", 0L..100L), a["color"], a["side"], number("seconds", 0L..86_400L)) }
            "animation" -> { over(); layers.animation(a["image"], number("size", 5L..100L), a["side"], number("seconds", 0L..86_400L)) }
            "overlay_remove" -> layers.hide(a["what"])
            "floating_config" -> { over(); Engine.overlays.configure(a["text"], a["state"] == "on", number("size", 50L..300L), number("alpha", 20L..100L)) }
            "bubble" -> bubble(a["title"], a["text"])
            "dim" -> { over(); layers.dim(number("level", 0L..100L)) }
            "block_touch" -> { over(); layers.block(number("seconds", 0L..600L)) }
            "chart" -> {
                val list = runCatching { Lists.entries(a["values"]).map { it.second } }.getOrDefault(emptyList()).let { if (it.size > 1) it else a["values"].split(',') }
                val values = list.mapNotNull { it.trim().toDoubleOrNull() }.ifEmpty { error("grafik için sayı yok") }
                result(withContext(Dispatchers.IO) { savePicture(context, chart(values, a["type"] == "bar", a["title"])) })
            }
            "tile_set" -> {
                Engine.store.set("tile_state", if (a["state"] == "on") "on" else "")
                Engine.store.set("tile_text", a["text"])
                android.service.quicksettings.TileService.requestListeningState(context, android.content.ComponentName(context, MacroTile::class.java))
            }
            "widget_set" -> { Engine.store.set("widget_text", a["text"]); MacroWidget.refresh(context) }
            "authenticate" -> {
                over()
                if (!context.getSystemService(KeyguardManager::class.java).isDeviceSecure) error("telefonda ekran kilidi yok")
                val ok = Prompts.show(context, "auth", "mustafadroid", a["text"]) == "evet"
                if (a["var"].isNotBlank()) result(if (ok) "evet" else "hayır") else if (!ok) throw StopMacro("kimlik doğrulanmadı")
            }
            "file_pick" -> { over(); result(Prompts.show(context, "file", "", "").ifEmpty { throw StopMacro("dosya seçilmedi") }) }
            else -> return false
        }
        return true
    }

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private suspend fun forceStop(pkg: String) {
        if (pkg == context.packageName) error("mustafadroid kendini durduramaz")
        val s = device.screen()
        device.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
        delay(1200)
        val names = listOf("Durmaya zorla", "Zorla durdur", "Force stop")
        val found = withTimeoutOrNull(6000) { var n: String? = null; while (n == null) { val t = s.readScreen(); n = names.firstOrNull { t.contains(it, ignoreCase = true) }; if (n == null) delay(400) }; n } ?: error("\"Durmaya zorla\" düğmesi bulunamadı")
        s.clickText(found)
        // Uygulama zaten kapalıysa düğme sönüktür, onay penceresi gelmez.
        runCatching { s.clickId("android:id/button1", 2500) }
        s.press("back")
    }

    private fun bubble(title: String, text: String) {
        if (Build.VERSION.SDK_INT < 30) return device.notify(title, text)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bubbles", "Balonlar", NotificationManager.IMPORTANCE_HIGH).apply { setAllowBubbles(true) })
        val id = "bubble-${title.hashCode()}"
        val icon = Icon.createWithResource(context, R.mipmap.ic_launcher)
        val open = Intent(context, BubbleActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("title", title).putExtra("text", text)
        val person = Person.Builder().setName(title).setIcon(icon).setImportant(true).build()
        // Android balonu yalnız kalıcı bir sohbet kısayoluna bağlı bildirimde gösteriyor.
        context.getSystemService(ShortcutManager::class.java).pushDynamicShortcut(ShortcutInfo.Builder(context, id).setShortLabel(title.ifBlank { "Balon" }).setIcon(icon).setLongLived(true).setPerson(person).setIntent(open).build())
        val pi = PendingIntent.getActivity(context, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val n = Notification.Builder(context, "bubbles").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setShortcutId(id).setContentIntent(pi)
            .setStyle(Notification.MessagingStyle(person).addMessage(text, System.currentTimeMillis(), person))
            .setBubbleMetadata(Notification.BubbleMetadata.Builder(pi, icon).setDesiredHeight(320).build()).build()
        nm.notify(id, 3, n)
    }

    private fun qr(text: String): Bitmap {
        val cells = QrCode.encode(text)
        val n = cells.size + 8
        val k = maxOf(4, 800 / n)
        val b = Bitmap.createBitmap(n * k, n * k, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(Color.WHITE) }
        val p = Paint().apply { color = Color.BLACK }
        for (y in cells.indices) for (x in cells.indices) if (cells[y][x]) c.drawRect((x + 4f) * k, (y + 4f) * k, (x + 5f) * k, (y + 5f) * k, p)
        return b
    }

    private fun chart(v: List<Double>, bars: Boolean, title: String): Bitmap {
        val b = Bitmap.createBitmap(1080, 640, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(Color.WHITE) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF675C7C.toInt(); textSize = 32f }
        if (title.isNotBlank()) c.drawText(title, 40f, 56f, text.apply { textSize = 40f }).also { text.textSize = 32f }
        // Sütunlar sıfırdan başlamalı; yoksa farklar olduğundan büyük görünür.
        val low = if (bars) minOf(0.0, v.min()) else v.min()
        val high = (if (bars) maxOf(0.0, v.max()) else v.max()).let { if (it == low) low + 1 else it }
        val left = 150f; val right = 1040f; val top = 100f; val bottom = 580f
        fun y(d: Double) = (bottom - (d - low) / (high - low) * (bottom - top)).toFloat()
        fun short(d: Double) = java.math.BigDecimal(d).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        val grid = Paint().apply { color = 0xFFDED9EB.toInt(); strokeWidth = 2f }
        for (i in 0..4) { val d = low + (high - low) * i / 4; c.drawLine(left, y(d), right, y(d), grid); c.drawText(short(d), 16f, y(d) + 10, text) }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F5FD6.toInt(); strokeWidth = 6f; strokeCap = Paint.Cap.ROUND }
        val step = (right - left) / if (bars) v.size else maxOf(1, v.size - 1)
        if (bars) v.forEachIndexed { i, d -> c.drawRect(left + step * (i + 0.15f), minOf(y(d), y(0.0)), left + step * (i + 0.85f), maxOf(y(d), y(0.0)), ink) }
        else { v.zipWithNext().forEachIndexed { i, (p, q) -> c.drawLine(left + step * i, y(p), left + step * (i + 1), y(q), ink) }; if (v.size <= 40) v.forEachIndexed { i, d -> c.drawCircle(left + step * i, y(d), 8f, ink) } }
        return b
    }
}

/** Balon açılınca içinde görünen ekran. */
class BubbleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        setContentView(TextView(this).apply { text = "${intent.getStringExtra("title").orEmpty()}\n\n${intent.getStringExtra("text").orEmpty()}"; textSize = 18f; setPadding(pad, pad * 2, pad, pad) })
    }
}

/** Asistan tuşu. Yalnız kullanan makro varken etkindir. */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); Engine.fire(Event("assistant")); finish() }
}

/** Android 11 ve sonrasındaki "Cihazlar" bölümüne düğme koyar. Yalnız sistem bağlanabilir. */
@RequiresApi(30)
class MacroControls : ControlsProviderService() {
    private fun labels() = Engine.items("power_menu").map { it["text"] }.filter { it.isNotBlank() }.distinct()
    private fun intent() = PendingIntent.getActivity(this, 5, Intent(this, com.mustafadroid.app.ui.HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun publish(list: List<Control>) = Flow.Publisher<Control> { s ->
        s.onSubscribe(object : Flow.Subscription {
            private var next = 0
            override fun request(n: Long) { repeat(minOf(n, list.size.toLong()).toInt()) { if (next < list.size) s.onNext(list[next++]) } }
            override fun cancel() { next = list.size }
        })
    }

    override fun createPublisherForAllAvailable(): Flow.Publisher<Control> = Flow.Publisher { s ->
        val list = labels().map { Control.StatelessBuilder(it, intent()).setTitle(it).setSubtitle("mustafadroid").setDeviceType(DeviceTypes.TYPE_GENERIC_ON_OFF).build() }
        s.onSubscribe(object : Flow.Subscription {
            private var done = false
            override fun request(n: Long) { if (!done) { done = true; list.forEach(s::onNext); s.onComplete() } }
            override fun cancel() { done = true }
        })
    }

    override fun createPublisherFor(ids: MutableList<String>): Flow.Publisher<Control> = publish(ids.map {
        Control.StatefulBuilder(it, intent()).setTitle(it).setSubtitle("mustafadroid").setDeviceType(DeviceTypes.TYPE_GENERIC_ON_OFF)
            .setStatus(if (it in labels()) Control.STATUS_OK else Control.STATUS_NOT_FOUND).setControlTemplate(StatelessTemplate(it)).build()
    })

    override fun performControlAction(id: String, action: ControlAction, done: Consumer<Int>) {
        done.accept(ControlAction.RESPONSE_OK)
        Engine.fire(Event("power_menu", mapOf("text" to id)))
    }
}
