package com.mustafadroid.app.engine

import android.app.Activity
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.net.toUri
import com.mustafadroid.app.core.*
import kotlinx.coroutines.*
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.UUID

/** Dosya, web ve sistem ayarı eylemleri. Eylem burada karşılandıysa true. */
class SystemActions(private val context: Context, private val device: DeviceActions) {
    private val resolver = context.contentResolver

    suspend fun perform(a: Item, event: Event, setVar: (String, String) -> Unit): Boolean {
        fun result(value: String) { if (a["var"].isNotBlank()) setVar(a["var"].trim(), value) }
        fun number(key: String, range: LongRange) = with(device) { a.number(key, range) }
        val on = a["state"] == "on"
        when (a.type) {
            "file_manage" -> { device.need(Access.ALL_FILES); result(withContext(Dispatchers.IO) { manage(a["op"], a["path"], a["to"]) }) }
            "file_open" -> {
                val u = a["uri"].trim()
                val uri = if (u.startsWith("content://")) u.toUri() else device.files.uri(u)
                device.open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, resolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
            "http_upload" -> result(upload(a["url"].trim(), a["uri"].trim(), a["field"].trim()))
            "udp" -> withContext(Dispatchers.IO) {
                val data = a["text"].encodeToByteArray()
                if (data.size > 1400) error("UDP mesajı en çok 1400 bayt olabilir")
                DatagramSocket().use { it.broadcast = true; it.send(DatagramPacket(data, data.size, InetAddress.getByName(a["host"].trim()), number("port", 1L..65_535L).toInt())) }
            }
            "http_reply" -> HttpServer.reply(event.data["http_id"] ?: error("bu makroyu bir HTTP isteği başlatmadı"), number("code", 200L..599L).toInt(), a["text"])
            "reachable" -> result(if (reachable(a["host"].trim())) "evet" else "hayır")

            "clipboard_read" -> { device.need(Access.OVERLAY); result(Engine.layers.clipboard()) }
            "quick_switch" -> if (!direct(a["what"], on)) device.screen().quickSwitch(quickNames[a["what"]] ?: error("anahtar bilinmiyor"), a["state"])
            "input_key" -> HelperClient.run("input keyevent ${(a["code"].trim().ifEmpty { a["key"] }).toIntOrNull()?.takeIf { it in 1..400 } ?: error("tuş kodu geçersiz")}")
            "density" -> number("dpi", 0L..900L).let { d ->
                // Çok küçük değer ekranı kullanılmaz yapar.
                if (d in 1..199) error("yoğunluk en az 200 olmalı")
                HelperClient.run(if (d == 0L) "wm density reset" else "wm density $d")
            }
            "language" -> HelperClient.run("@locale ${a["tag"].trim()}")
            "app_disable" -> { val p = other(a["package"]); HelperClient.run(if (on) "pm enable $p" else "pm disable-user --user 0 $p") }
            "app_clear" -> HelperClient.run("pm clear ${other(a["package"])}", 60)
            "app_notifications" -> HelperClient.run("cmd appops set ${Helper.pkg(a["package"])} POST_NOTIFICATION ${if (on) "allow" else "ignore"}")
            "reboot" -> {
                // Açılışta çalışan bir makro telefonu sonsuz döngüye sokmasın.
                if (android.os.SystemClock.elapsedRealtime() < 5 * 60_000) error("telefon yeni açıldı; ilk 5 dakikada çalışmaz")
                HelperClient.run(if (a["mode"] == "off") "svc power shutdown" else "svc power reboot")
            }
            "tethering" -> {
                val s = device.screen()
                device.open(Intent(Intent.ACTION_MAIN).setComponent(ComponentName("com.android.settings", "com.android.settings.TetherSettings")))
                delay(1500)
                s.flip(if (a["what"] == "usb") listOf("USB üzerinden internet", "USB ile internet", "USB tethering", "USB bağlantısı") else listOf("Bluetooth üzerinden internet", "Bluetooth ile internet", "Bluetooth tethering", "Bluetooth bağlantısı"), a["state"])
                s.press("back")
            }
            "secure_switch" -> secureSwitch(a["what"], on)
            "immersive" -> {
                if (Build.VERSION.SDK_INT >= 30) error("Android 11 ve sonrasında bu ayar yok")
                write("global", "policy_control", if (a["mode"] == "off") null else "immersive.${a["mode"]}=*")
            }
            "setting_write" -> write(a["table"], a["key"].trim(), a["value"].ifEmpty { null })
            "font_scale" -> { device.need(Access.WRITE_SETTINGS); Settings.System.putFloat(resolver, Settings.System.FONT_SCALE, number("level", 70L..200L) / 100f) }
            "a11y_set" -> {
                val id = component(a["id"])
                val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                val rest = Settings.Secure.getString(resolver, key).orEmpty().split(':').filter { it.isNotEmpty() && ComponentName.unflattenFromString(it) != id }
                write("secure", key, (if (on) rest + id.flattenToString() else rest).joinToString(":"))
                if (on) write("secure", Settings.Secure.ACCESSIBILITY_ENABLED, "1")
            }
            "keyboard_set" -> if (a["id"].isBlank()) withContext(Dispatchers.Main) { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker() } else {
                val im = context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.firstOrNull { it.id == a["id"].trim() || it.packageName == a["id"].trim() } ?: error("bu klavye telefonda açık değil")
                write("secure", Settings.Secure.DEFAULT_INPUT_METHOD, im.id)
            }
            "assistant_set" -> { val id = component(a["id"]).flattenToString(); write("secure", "assistant", id); write("secure", "voice_interaction_service", id) }
            "daydream_start" -> device.open(Intent(Intent.ACTION_MAIN).setClassName("com.android.systemui", "com.android.systemui.Somnambulator"))
            "demo_mode" -> {
                device.need(Access.DUMP)
                write("global", "sysui_demo_allowed", "1")
                fun send(command: String, vararg extras: Pair<String, String>) = context.sendBroadcast(Intent("com.android.systemui.demo").putExtra("command", command).apply { extras.forEach { putExtra(it.first, it.second) } })
                if (!on) send("exit") else {
                    send("enter"); send("clock", "hhmm" to "1000"); send("battery", "level" to "100", "plugged" to "false"); send("notifications", "visible" to "false")
                    send("network", "wifi" to "show", "level" to "4"); send("network", "mobile" to "show", "datatype" to "lte", "level" to "4")
                }
            }
            "shell" -> result(shell(a["command"], number("seconds", 1L..300L), a["as"]))
            else -> return false
        }
        return true
    }

    /** Yardımcı çalışıyorsa ekrana dokunmadan. */
    private suspend fun direct(what: String, on: Boolean): Boolean {
        val v = if (on) "enable" else "disable"
        val command = when (what) { "wifi" -> "svc wifi $v"; "data" -> "svc data $v"; "nfc" -> "svc nfc $v"; "airplane" -> "cmd connectivity airplane-mode $v"; else -> return false }
        if (!HelperClient.check()) return false
        HelperClient.run(command)
        return true
    }

    /** Kapatılınca telefonu kullanılmaz yapacak uygulamalar korunur. */
    private fun other(p: String): String {
        val pkg = Helper.pkg(p)
        val home = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val keyboard = Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().substringBefore('/')
        if (pkg in setOf(context.packageName, home, keyboard, "com.android.systemui", "com.android.settings", "com.android.phone", "com.google.android.gms")) error("bu uygulama korunuyor")
        return pkg
    }

    private fun component(id: String) = ComponentName.unflattenFromString(id.trim()) ?: error("\"paket/sınıf\" biçiminde yazılmalı")

    private fun write(table: String, key: String, value: String?) {
        device.need(Access.SECURE)
        val ok = try {
            when (table) { "global" -> Settings.Global.putString(resolver, key, value); "system" -> Settings.System.putString(resolver, key, value); else -> Settings.Secure.putString(resolver, key, value) }
        } catch (e: IllegalArgumentException) { error("Android bu ayarı yazdırmıyor") }
        if (!ok) error("ayar yazılamadı")
    }

    @android.annotation.SuppressLint("WrongConstant") // 0: ana ekrana dönmeden çık.
    private suspend fun secureSwitch(what: String, on: Boolean) {
        val v = if (on) "1" else "0"
        when (what) {
            "invert" -> write("secure", "accessibility_display_inversion_enabled", v)
            "battery_saver" -> write("global", "low_power", v)
            "location" -> write("secure", "location_mode", if (on) "3" else "0")
            "heads_up" -> write("global", "heads_up_notifications_enabled", v)
            "ambient" -> write("secure", "doze_enabled", v)
            "always_on" -> write("secure", "doze_always_on", v)
            "daydream" -> write("secure", "screensaver_enabled", v)
            else -> {
                write("secure", "ui_night_mode", if (on) "2" else "1")
                // Yeni değer ancak arayüz kipi değişince okunuyor.
                val ui = context.getSystemService(UiModeManager::class.java)
                ui.enableCarMode(0); delay(300); ui.disableCarMode(0)
            }
        }
    }

    private fun manage(op: String, path: String, to: String): String {
        @Suppress("DEPRECATION") val root = Environment.getExternalStorageDirectory().canonicalFile
        fun at(p: String): File {
            val f = File(if (p.trim().startsWith(root.path)) p.trim() else "${root.path}/${p.trim().trimStart('/')}").canonicalFile
            // ".." ile depo dışına çıkılamaz.
            if (f != root && !f.path.startsWith(root.path + "/")) error("yol telefon deposunun dışında")
            return f
        }
        val f = at(path)
        if (op != "list" && op != "exists" && f == root) error("deponun kendisi değiştirilemez")
        fun target() = at(to.ifBlank { error("hedef yol boş") }).let { if (it.isDirectory) File(it, f.name) else it }.also { if (it.exists()) error("hedef zaten var"); it.parentFile?.mkdirs() }
        when (op) {
            "exists" -> return if (f.exists()) "evet" else "hayır"
            "mkdir" -> if (!f.isDirectory && !f.mkdirs()) error("klasör oluşturulamadı")
            "list" -> return Lists.of((f.listFiles() ?: error("klasör okunamadı")).sortedBy { it.name.lowercase() }.take(2000).map { mapOf("ad" to it.name, "tur" to if (it.isDirectory) "klasör" else "dosya", "boyut" to "${it.length()}", "yol" to it.path) })
            "delete" -> { if (!f.exists()) error("dosya bulunamadı"); if (!f.delete()) error(if (f.isDirectory) "klasör dolu, silinmedi" else "silinemedi") }
            "copy" -> { if (!f.isFile) error("dosya bulunamadı"); return target().also { f.copyTo(it) }.path }
            else -> { if (!f.exists()) error("dosya bulunamadı"); return target().also { if (!f.renameTo(it)) error("taşınamadı") }.path }
        }
        return ""
    }

    private suspend fun upload(url: String, uri: String, field: String): String = withContext(Dispatchers.IO) {
        UrlPolicy.error(url)?.let { error(it) }
        val u = uri.toUri()
        val name = nameOf(context, u).replace(Regex("[\"\\r\\n]"), "_")
        val mark = "mustafadroid-${UUID.randomUUID()}"
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = 60_000
            c.instanceFollowRedirects = false
            c.setChunkedStreamingMode(64 * 1024)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$mark")
            (resolver.openInputStream(u) ?: error("dosya açılamadı")).use { input ->
                c.outputStream.use { o ->
                    o.write("--$mark\r\nContent-Disposition: form-data; name=\"${field.replace(Regex("[\"\\r\\n]"), "_")}\"; filename=\"$name\"\r\nContent-Type: ${resolver.getType(u) ?: "application/octet-stream"}\r\n\r\n".encodeToByteArray())
                    input.copyTo(o)
                    o.write("\r\n--$mark--\r\n".encodeToByteArray())
                }
            }
            if (c.responseCode !in 200..299) error("sunucu ${c.responseCode} döndürdü")
            c.inputStream.use { it.readNBytesCompat(256 * 1024).decodeToString() }
        } finally { c.disconnect() }
    }

    private suspend fun reachable(host: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (host.startsWith("http", ignoreCase = true)) {
                if (UrlPolicy.error(host) != null) error("adres uygun değil")
                val c = URL(host).openConnection() as HttpURLConnection
                try { c.requestMethod = "HEAD"; c.connectTimeout = 8000; c.readTimeout = 8000; c.responseCode in 100..599 } finally { c.disconnect() }
            } else InetAddress.getByName(host).isReachable(5000)
        }.getOrDefault(false)
    }

    private suspend fun shell(command: String, seconds: Long, by: String): String = if (by == "helper") HelperClient.run(command, seconds.toInt()) else coroutineScope {
        val root = by == "root"
        val p = try { ProcessBuilder(if (root) "su" else "sh", "-c", command).redirectErrorStream(true).start() } catch (e: java.io.IOException) { error(if (root) "telefonda root yok" else "komut başlatılamadı") }
        try {
            val out = async(Dispatchers.IO) { runCatching { p.inputStream.readNBytesCompat(64 * 1024).decodeToString().trim() }.getOrDefault("") }
            val text = withTimeoutOrNull(seconds * 1000) { out.await() } ?: run { p.destroyForcibly(); error("komut süresinde bitmedi") }
            val code = withContext(Dispatchers.IO) { if (p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) p.exitValue() else 0 }
            if (code != 0) error("komut $code koduyla bitti: ${text.take(200)}")
            text
        } finally { p.destroyForcibly() }
    }
}

/** En çok [max] bayt okur. */
internal fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) { val n = read(buf, 0, minOf(buf.size, max - out.size())); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}

internal fun nameOf(c: Context, u: Uri): String =
    (if (u.scheme == "content") runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() else null) ?: u.lastPathSegment ?: "dosya"

/** Paylaşılan ve açılan dosyalar. Verilen okuma izni ekran kapanınca biter; bu yüzden dosya uygulamanın geçici klasörüne kopyalanır. */
abstract class FileEntrance(private val type: String) : Activity() {
    protected abstract fun source(): Uri?
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = source()
        // Yalnız başka uygulamanın verdiği içerik; kendi özel dosyalarımız dışarıdan okutulamaz.
        if (uri == null || uri.scheme != "content" || uri.authority.orEmpty().startsWith(packageName)) return finish()
        Thread {
            runCatching {
                val dir = File(cacheDir, "gelen").apply { mkdirs() }
                dir.listFiles().orEmpty().filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }.forEach { it.delete() }
                val name = nameOf(this, uri).replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trimStart('.').takeLast(100).ifEmpty { "dosya" }
                val f = File(dir, "${System.currentTimeMillis()}-$name")
                contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var total = 0L
                    while (true) { val n = i.read(buf); if (n < 0) break; total += n; if (total > 100_000_000L) { f.delete(); error("dosya 100 MB'tan büyük") }; o.write(buf, 0, n) }
                } }
                Engine.fire(Event(type, mapOf("file_name" to name, "file_uri" to androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f).toString())))
            }.onFailure { Engine.store.addLog("Hata, dosya alınamadı: ${it.message}") }
            runOnUiThread { finish() }
        }.start()
    }
}
class OpenFileActivity : FileEntrance("file_opened") { override fun source() = intent.data }
class ShareFileActivity : FileEntrance("share_file") {
    override fun source() = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
}

/** mustafadroid://calistir/kod?a=b */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.data?.takeIf { it.scheme == "mustafadroid" && it.host == "calistir" }?.let { u ->
            val code = u.lastPathSegment.orEmpty()
            // Kodu bilmeyen bir sayfa hiçbir makroyu başlatamaz.
            if (code.isNotEmpty()) Engine.fire(Event("link_opened", u.queryParameterNames.associateWith { u.getQueryParameter(it).orEmpty() } + ("code" to code)))
        }
        finish()
    }
}
