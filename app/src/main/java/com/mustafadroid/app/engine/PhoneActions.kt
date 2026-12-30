@file:Suppress("DEPRECATION") // Yeni karşılıklar ya geri çağrı istiyor ya da minSdk 26'da yok.

package com.mustafadroid.app.engine

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.net.toUri
import com.mustafadroid.app.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mesaj, arama, kamera, ses ve cihaz bilgisi eylemleri. Eylem burada karşılandıysa true. */
class PhoneActions(private val context: Context, private val device: DeviceActions) {
    private val resolver = context.contentResolver
    private val audio get() = context.getSystemService(AudioManager::class.java)

    suspend fun perform(a: Item, event: Event, setVar: (String, String) -> Unit): Boolean {
        fun result(value: String) { if (a["var"].isNotBlank()) setVar(a["var"].trim(), value) }
        fun number(key: String, range: LongRange) = with(device) { a.number(key, range) }
        when (a.type) {
            "sms_forward" -> {
                val from = event.data["sms_from"] ?: error("bu makroyu bir SMS başlatmadı")
                // Kendine iletme sonsuz döngü kurar.
                if (Rules.sameSender(a["number"], from)) error("mesaj, geldiği numaraya iletilemez")
                device.sendSms(a["number"], "$from: ${event.data["sms_text"].orEmpty()}")
            }
            "sms_data_send" -> device.sendData(a["number"], number("port", 1L..65_535L).toInt(), a["text"])
            "contact_app" -> chat(a["app"], a["number"], a["text"])
            "whatsapp" -> {
                val screen = device.screen()
                if (a["text"].isBlank()) error("mesaj boş")
                chat("whatsapp", a["number"], a["text"])
                screen.clickId("com.whatsapp:id/send", 10_000)
            }
            "call_log_clear" -> {
                device.need(Access.CALL_LOG)
                val n = a["number"].trim()
                if (n.isEmpty()) resolver.delete(CallLog.Calls.CONTENT_URI, null, null)
                else resolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER), null, null, null)?.use { c ->
                    val want = PhoneNumber.clean(n)?.filter { it.isDigit() } ?: error("telefon numarası geçersiz")
                    // Kısa bir numara, içinde geçtiği başka numaraları da sildirmesin.
                    fun same(d: String) = if (want.length >= 7) d.endsWith(want.takeLast(10)) else d == want
                    while (c.moveToNext()) if (same(c.getString(1).orEmpty().filter { it.isDigit() })) resolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID}=?", arrayOf("${c.getLong(0)}"))
                }
            }
            "call_log_open" -> device.open(Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE))
            "speakerphone" -> {
                audio.isSpeakerphoneOn = a["state"] == "on"
                if (audio.isSpeakerphoneOn != (a["state"] == "on")) error("telefon hoparlörü değiştirmeye izin vermedi")
            }
            "notifications_get" -> result(device.watcher().list(a["package"]))
            "notification_snooze" -> device.watcher().snoozeNotification(event.data["not_key"] ?: error("bu makroyu bir bildirim başlatmadı"), number("minutes", 1L..1440L) * 60_000)
            "notifications_restore" -> device.watcher().snoozed().forEach { (title, text) -> device.notify(title, text) }
            "apps_get" -> {
                val pm = context.packageManager
                result(Lists.of(pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .map { mapOf("ad" to it.loadLabel(pm).toString(), "paket" to it.activityInfo.packageName) }.distinct().sortedBy { it.getValue("ad").lowercase() }))
            }
            "launch_activity" -> a["class"].trim().let { c -> device.open(Intent().setComponent(ComponentName(a["package"], if (c.startsWith(".")) a["package"] + c else c))) }
            "system_app" -> try {
                device.open(when (a["app"]) {
                    "video" -> Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
                    "assistant" -> Intent(Intent.ACTION_VOICE_COMMAND)
                    "search" -> Intent(Intent.ACTION_WEB_SEARCH)
                    "contacts" -> Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
                    "dialer" -> Intent(Intent.ACTION_DIAL)
                    "calendar" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                    "alarms" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
                    else -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                })
            } catch (_: android.content.ActivityNotFoundException) { error("telefonda bu ekran yok") }
            "shortcut" -> {
                val i = Intent.parseUri(a["intent"], Intent.URI_INTENT_SCHEME)
                // Yedekten gelen bir kısayol uygulamanın kendi kapalı ekranlarını açamasın.
                if (i.selector != null || i.component?.packageName == context.packageName || i.`package` == context.packageName) error("bu kısayol çalıştırılamaz")
                i.flags = 0
                device.open(i)
            }
            "share_location" -> {
                val link = "https://maps.google.com/?q=${Engine.facts.places.current()}"
                when (a["via"]) {
                    "sms" -> device.sendSms(a["number"], link)
                    "clipboard" -> device.copy(link)
                    else -> device.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
                }
            }
            "sync_account" -> ContentResolver.requestSync(null, a["what"], Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            })

            "photo_take" -> { capture(Access.CAMERA); result(Captures.run(context, "photo", a["camera"] == "front")) }
            "video_record" -> { capture(Access.CAMERA, Access.MICROPHONE); result(Captures.run(context, "video", a["camera"] == "front", number("seconds", 1L..300L))) }
            "audio_record" -> {
                capture(Access.MICROPHONE)
                if (a["source"] == "voice") device.need(Access.ACCESSIBILITY)
                result(Captures.run(context, "audio", seconds = number("seconds", 1L..10_800L), source = a["source"], untilCallEnds = a["until"] == "call", name = a["name"]) { peak ->
                    if (peak == 0) Engine.store.addLog("Ses kaydı tamamen sessiz çıktı; Android mikrofonu bu sırada vermemiş olabilir")
                    if (a["level_var"].isNotBlank()) setVar(a["level_var"].trim(), "$peak")
                })
            }
            "sound_level" -> { capture(Access.MICROPHONE); result(Captures.run(context, "level")) }
            "photo_open_last" -> {
                device.need(Access.MEDIA)
                val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val uri = resolver.query(base, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")
                    ?.use { if (it.moveToFirst()) ContentUris.withAppendedId(base, it.getLong(0)) else null } ?: error("fotoğraf yok")
                device.open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
            "wallpaper" -> withContext(Dispatchers.IO) {
                val which = when (a["where"]) { "home" -> WallpaperManager.FLAG_SYSTEM; "lock" -> WallpaperManager.FLAG_LOCK; else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK }
                (resolver.openInputStream(a["image"].toUri()) ?: error("resim açılamadı")).use { WallpaperManager.getInstance(context).setStream(it, null, true, which) }
            }
            "ringtone_set" -> {
                device.need(Access.WRITE_SETTINGS)
                RingtoneManager.setActualDefaultRingtoneUri(context, when (a["type"]) { "notification" -> RingtoneManager.TYPE_NOTIFICATION; "alarm" -> RingtoneManager.TYPE_ALARM; else -> RingtoneManager.TYPE_RINGTONE }, a["sound"].toUri())
            }
            "mic_mute" -> audio.isMicrophoneMute = a["state"] == "on"
            "vibrate_ring" -> device.system(Settings.System.VIBRATE_WHEN_RINGING, if (a["state"] == "on") 1 else 0)
            "volume_show" -> audio.adjustStreamVolume(device.stream(a["stream"]), AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)

            "sensor_read" -> result(withContext(Dispatchers.IO) { Engine.facts.sensors.read(a["sensor"]) } ?: error("algılayıcı yok ya da değer vermedi"))
            "weather_get" -> result(device.weather(a["place"]).json())
            "data_used_get" -> { device.need(Access.USAGE); result("${Engine.facts.phone.dataUsed(a["period"]) ?: error("veri kullanımı okunamadı")}") }
            "wifi_scan" -> {
                device.need(Access.LOCATION)
                val list = try { context.applicationContext.getSystemService(WifiManager::class.java).scanResults } catch (_: SecurityException) { error("izin eksik: ${Accesses.title(Access.LOCATION)}") }
                result(Lists.of(list.filter { !it.SSID.isNullOrEmpty() }.sortedByDescending { it.level }.distinctBy { it.SSID }.map { mapOf("ad" to it.SSID, "sinyal" to "${it.level}") }))
            }
            "location_rate" -> { Engine.store.set("location_rate", "${number("seconds", 30L..3600L)}"); Engine.facts.places.retime() }
            else -> return false
        }
        return true
    }

    private fun capture(vararg accesses: Access) { accesses.forEach(device::need); device.need(Access.OVERLAY) }

    private fun chat(app: String, number: String, text: String) {
        val digits = PhoneNumber.clean(number)?.filter { it.isDigit() }?.removePrefix("00")?.takeIf { it.isNotEmpty() } ?: error("telefon numarası geçersiz")
        val body = Uri.encode(text)
        val (uri, pkg) = when (app) {
            "telegram" -> "tg://resolve?phone=$digits&text=$body" to null
            "signal" -> "https://signal.me/#p/+$digits" to "org.thoughtcrime.securesms"
            "sms" -> "smsto:+$digits" to null
            else -> "https://wa.me/$digits?text=$body" to "com.whatsapp"
        }
        try { device.open(Intent(if (app == "sms") Intent.ACTION_SENDTO else Intent.ACTION_VIEW, uri.toUri()).setPackage(pkg).apply { if (app == "sms") putExtra("sms_body", text) }) }
        catch (_: android.content.ActivityNotFoundException) { error("uygulama kurulu değil") }
    }
}
