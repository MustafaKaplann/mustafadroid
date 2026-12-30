package com.mustafadroid.app.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

private val timeRegex = Regex("""(\d{1,2}):(\d{2})""")

fun parseTime(s: String): LocalTime? {
    val (h, m) = timeRegex.matchEntire(s.trim())?.destructured ?: return null
    return if (h.toInt() < 24 && m.toInt() < 60) LocalTime.of(h.toInt(), m.toInt()) else null
}

fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim(), DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)) }.getOrNull()

/** [fact], cihazın o anki durumunu ada göre verir (ör. "wifi" → "on"); bilinmiyorsa null. Yalnız gerekince sorulur. */
class DeviceState(
    val now: LocalDateTime,
    val battery: Int,
    val charging: Boolean,
    val screenOn: Boolean,
    val vars: Map<String, String> = emptyMap(),
    /** Makroyu başlatan olay. */
    val event: Event = Event(""),
    /** Sihirli metni doldurur. */
    val fill: (String) -> String = { it },
    val fact: (String) -> String? = { null },
)

object Rules {
    /** Zaman tetikleyicisi bu dakikada çalışmalı mı? */
    fun dueAt(trigger: Item, at: LocalDateTime): Boolean = when (trigger.type) {
        "time" -> parseTime(trigger["time"]) == at.toLocalTime().truncatedTo(ChronoUnit.MINUTES) && dayMatches(trigger["days"], at)
        "interval" -> trigger["minutes"].toIntOrNull()?.takeIf { it > 0 }?.let { (at.hour * 60 + at.minute) % it == 0 } ?: false
        "monthly", "date", "sun" -> (-1L..1L).any { moment(trigger, at.toLocalDate().plusDays(it)) == at.truncatedTo(ChronoUnit.MINUTES) }
        else -> false
    }

    /** Günde en çok bir kez çalışan tetikleyicinin o günkü anı. */
    private fun moment(t: Item, day: LocalDate): LocalDateTime? = when (t.type) {
        "monthly" -> parseTime(t["time"])?.let { time ->
            // 31 seçilmişse kısa aylarda son gün çalışır.
            t["day"].toIntOrNull()?.takeIf { day.dayOfMonth == minOf(it, day.lengthOfMonth()) }?.let { day.atTime(time) }
        }
        "date" -> parseTime(t["time"])?.let { time -> parseDate(t["date"])?.takeIf { it == day }?.atTime(time) }
        "sun" -> Place.parse(t["place"])?.let { place ->
            val offset = (t["minutes"].toLongOrNull() ?: 0) * if (t["side"] == "before") -1 else 1
            Sun.time(day, place, rising = t["event"] != "set")?.plusMinutes(offset)?.truncatedTo(ChronoUnit.MINUTES)
        }
        else -> null
    }

    /** [now] anından sonraki ilk çalışma zamanı. */
    fun nextTime(triggers: List<Item>, now: LocalDateTime): LocalDateTime? = triggers.mapNotNull { t ->
        when (t.type) {
            "time" -> parseTime(t["time"])?.let { time ->
                (0L..7L).map { now.toLocalDate().plusDays(it).atTime(time) }.firstOrNull { it > now && dayMatches(t["days"], it) }
            }
            "interval" -> t["minutes"].toIntOrNull()?.takeIf { it > 0 }?.let { n ->
                val minute = (now.hour * 60 + now.minute) / n * n + n
                val midnight = now.toLocalDate().atStartOfDay()
                if (minute >= 1440) midnight.plusDays(1) else midnight.plusMinutes(minute.toLong())
            }
            "monthly", "sun" -> (-1L..62L).firstNotNullOfOrNull { d -> moment(t, now.toLocalDate().plusDays(d))?.takeIf { it > now } }
            "date" -> parseDate(t["date"])?.let { moment(t, it) }?.takeIf { it > now }
            else -> null
        }
    }.minOrNull()

    fun matches(t: Item, e: Event): Boolean {
        if (!t.enabled || t.type != e.type) return false
        fun d(k: String) = e.data[k].orEmpty()
        return when (t.type) {
            "battery", "battery_temp", "light", "sensor", "data_used" -> {
                if (t["sensor"] != d("sensor") || t["period"] != d("period")) return false
                val limit = t["level"].toDoubleOrNull() ?: return false
                val prev = d("previous").toDoubleOrNull() ?: return false
                val level = d("level").toDoubleOrNull() ?: return false
                if (t["op"] == "below") prev >= limit && level < limit else prev <= limit && level > limit
            }
            "boot", "shake", "tile", "widget", "app_started", "recents", "ip", "assistant" -> true
            "power", "screen", "headset", "internet", "usb", "dream", "hotspot", "vpn", "nfc", "airplane", "battery_saver", "gps", "dark", "orientation",
            "ringer", "dnd", "music", "flip", "proximity", "package", "camera", "torch", "mic", "activity", "network_type", "signal", "sim", "roaming", "data", "usb_tether",
            "auto_rotate", "sync", "keyboard", "drawer", "overlay_text", "helper", "dock", "android_auto", "work_profile", "watch", "spotify" -> t["state"] == d("state")
            "call" -> t["state"] == d("state") && (t["from"].isBlank() || sameSender(t["from"], d("call_number")) || d("call_name").contains(t["from"].trim(), ignoreCase = true))
            // Yalnız o tetikleyici için hesaplanan olaylar.
            "sleep", "weather" -> t.id == d("item_id")
            "sms_sent" -> sameSender(t["to"], d("sms_to")) && d("sms_text").contains(t["contains"], ignoreCase = true)
            "sms_data" -> t["port"].isBlank() || t["port"].trim() == d("sms_port")
            "email", "track" -> "${d("not_title")}\n${d("not_text")}\n${d("track_title")}\n${d("track_artist")}".contains(t["contains"].trim(), ignoreCase = true)
            "notification_button" -> t["text"] == d("text")
            "watch_button" -> t["text"].isNotBlank() && t["text"].trim() == d("text").trim()
            "activity_opened" -> t["package"] == d("app_package") && d("class").contains(t["class"].trim(), ignoreCase = true)
            "photo" -> t["kind"] == d("kind") && (t["kind"] != "screenshot" || t["contains"].isBlank() || d("screen").contains(t["contains"], ignoreCase = true))
            "media_button" -> t["count"] == d("count")
            "cell" -> t["state"] == d("state") && t["cells"] == d("cells")
            "beacon", "a11y_service" -> t["state"] == d("state") && t["name"] == d("name")
            "system_setting" -> t["table"] == d("table") && t["key"].trim() == d("key") && (t["value"].isBlank() || t["value"].trim() == d("setting_value"))
            // Ağ adı verilmediyse bir Wi-Fi'den diğerine geçiş "koptu / bağlandı" sayılmaz.
            "wifi" -> t["state"] == d("state") && if (t["ssid"].isBlank()) d("switch") != "yes" else t["ssid"].trim().equals(d("ssid"), ignoreCase = true)
            "location" -> t["state"] == d("state") && t["place"] == d("place") && t["radius"] == d("radius")
            "sms" -> sameSender(t["from"], d("sms_from")) && d("sms_text").contains(t["contains"], ignoreCase = true)
            "intent" -> t["action"].trim() == d("intent_action")
            "nfc_tag" -> t["tag"].isBlank() || t["tag"].trim().equals(d("tag"), ignoreCase = true)
            "volume_key" -> t["key"] == d("key")
            "power_toggle" -> t["count"].trim() == d("count")
            "screen_text", "floating", "drawer_item", "power_menu", "icon_shortcut" -> t["text"] == d("text")
            "ui_click", "toast" -> (t["package"].isBlank() || t["package"] == d("app_package")) && "${d("clicked_text")}${d("toast_text")}".contains(t["contains"].trim(), ignoreCase = true)
            "volume_long" -> t["key"] == d("key")
            "swipe" -> t["edge"] == d("edge") && t["part"] == d("part") && (t["lock"] == "on") == (d("lock") == "on")
            "scene" -> t["name"].trim() == d("name") && t["what"] == d("what") && (t["what"] != "button" || t["text"].isBlank() || t["text"].trim() == d("button").trim())
            "file_changed" -> t["folder"] == d("folder") && (t["what"] == "any" || t["what"] == d("what")) && d("file_name").contains(t["contains"].trim(), ignoreCase = true)
            "file_opened", "share_file" -> d("file_name").contains(t["contains"].trim(), ignoreCase = true)
            "link_opened" -> t["code"].isNotBlank() && t["code"].trim() == d("code")
            // Yol ve anahtar sunucuda denetlenir; yalnız eşleşen tetikleyicilerin kimliği gelir.
            "http_request", "mcp" -> t.id in d("item_ids").split(',')
            "webhook" -> t["topic"].trim() == d("webhook_topic") && t["server"].trim().trimEnd('/') == d("webhook_server") && "${d("webhook_title")}\n${d("webhook_text")}".contains(t["contains"].trim(), ignoreCase = true)
            "plugin" -> t["plugin"] == d("plugin") && t["state"] == d("state")
            "fingerprint" -> t["dir"] == d("dir")
            "clipboard" -> d("clip_text").contains(t["contains"].trim(), ignoreCase = true)
            "voice_command" -> d("voice_text").contains(t["contains"].trim(), ignoreCase = true)
            "logcat" -> t["contains"] == d("contains")
            "overlay_click" -> t["what"] == d("what") && t["how"] == d("how")
            "share_text" -> d("shared_text").contains(t["contains"], ignoreCase = true)
            "macro_finished" -> t["macro"] == d("macro_id")
            "trigger_group" -> t.id == d("group_id")
            "stopwatch" -> t["name"].trim() == d("name") && t["level"].trim() == d("level")
            "mode" -> t["state"] == d("state") && t["name"].trim().equals(d("mode"), ignoreCase = true)
            "macro_error" -> t["macro"].isBlank() || t["macro"] == d("macro_id")
            "macro_state" -> t["macro"] == d("macro_id") && t["state"] == d("state")
            "notification_removed" -> t["package"].isBlank() || t["package"] == d("app_package")
            "bluetooth" -> t["state"] == d("state") && d("bt_name").contains(t["name"].trim(), ignoreCase = true)
            "variable" -> t["name"].trim() == d("var_name")
            "app_opened", "app_closed" -> t["package"] == d("app_package")
            "notification" -> (t["package"].isBlank() || t["package"] == d("app_package")) &&
                (t["contains"].isBlank() || "${d("not_title")}\n${d("not_text")}".contains(t["contains"], ignoreCase = true))
            else -> false
        }
    }

    fun allows(m: Macro, s: DeviceState): Boolean {
        val active = m.constraints.filter { it.enabled && it.type != "note" }
        return if (m.anyConstraint && active.isNotEmpty()) active.any { allows(it, s, m.id) } else active.all { allows(it, s, m.id) }
    }

    fun allows(c: Item, s: DeviceState, macroId: String = ""): Boolean {
        if (!c.enabled) return true
        return when (c.type) {
            "time_range" -> {
                val from = parseTime(c["from"]) ?: return false
                val to = parseTime(c["to"]) ?: return false
                val t = s.now.toLocalTime()
                if (from <= to) t >= from && t < to else t >= from || t < to
            }
            "days" -> dayMatches(c["days"], s.now)
            "charging" -> (c["state"] == "on") == s.charging
            "screen_state" -> (c["state"] == "on") == s.screenOn
            "battery_level" -> c["level"].toIntOrNull()?.let { if (c["op"] == "above") s.battery > it else s.battery < it } ?: false
            "day_of_month" -> {
                val from = c["from"].toIntOrNull() ?: return false
                val to = c["to"].toIntOrNull() ?: return false
                val d = s.now.dayOfMonth
                if (from <= to) d in from..to else d >= from || d <= to
            }
            "month" -> c["month"].toIntOrNull() == s.now.monthValue
            "variable" -> Runner.compare(s.vars[c["name"].trim()].orEmpty(), c["op"], c["value"])
            "foreground_app" -> s.fact("foreground_app")?.let { (it == c["package"]) == (c["state"] != "off") } ?: false
            "wifi" -> if (c["ssid"].isBlank()) s.fact("wifi") == c["state"] else {
                val on = s.fact("wifi") == "on"
                val name = if (on) s.fact("ssid") else null
                val here = name.equals(c["ssid"].trim(), ignoreCase = true)
                if (c["state"] == "off") !on || (name != null && !here) else here
            }
            "bluetooth_device" -> s.fact("bluetooth_device:${c["name"].trim()}") == c["state"]
            "sun" -> Place.parse(c["place"])?.let { Sun.isDay(s.now, it) }?.let { it == (c["state"] != "night") } ?: false
            "location" -> {
                val here = s.fact("location")?.let(Place::parse) ?: return false
                val target = Place.parse(c["place"]) ?: return false
                val radius = c["radius"].toDoubleOrNull() ?: return false
                (here.distanceTo(target) <= radius) == (c["state"] != "off")
            }
            "battery_temp" -> level(c, s.fact("battery_temp"))
            "volume" -> level(c, s.fact("volume:${c["stream"]}"))
            "uptime" -> level(c, s.fact("uptime"))
            "cooldown" -> {
                val limit = c["minutes"].toLongOrNull() ?: return false
                s.fact("since_run:$macroId")?.toLongOrNull()?.let { it >= limit } ?: true // Hiç çalışmadıysa engel yok
            }
            "note" -> true
            "group" -> {
                val list = Nested.decode(c["items"]).filter { it.enabled && it.type != "note" }
                if (list.isEmpty()) false else when (c["mode"]) {
                    "all" -> list.all { allows(it, s, macroId) }
                    "none" -> list.none { allows(it, s, macroId) }
                    else -> list.any { allows(it, s, macroId) }
                }
            }
            "compare" -> Runner.compare(s.fill(c["left"]), c["op"], s.fill(c["right"]))
            // Her satır şu an süren bir olay: takvim adı, sekme, başlık.
            "calendar" -> s.fact("calendar")?.lines()?.any {
                it.isNotEmpty() && it.substringBefore('\t').contains(c["calendar"].trim(), ignoreCase = true) && it.substringAfter('\t').contains(c["contains"].trim(), ignoreCase = true)
            }?.let { it == (c["state"] != "off") } ?: false
            "stopwatch" -> level(c, s.fact("stopwatch:${c["name"].trim()}"))
            "mode" -> s.fact("mode")?.let { it.equals(c["name"].trim(), ignoreCase = true) == (c["state"] != "off") } ?: false
            "category_enabled" -> s.fact("category_enabled:${c["name"].trim()}") == c["state"]
            "trigger_enabled" -> s.fact("trigger_enabled:${c["macro"]}:${c["trigger"]}") == c["state"]
            "app_enabled" -> s.fact("app_enabled") == c["state"]
            "by_trigger" -> s.event.data["trigger_type"] == c["trigger"]
            "invoked" -> c["how"] == s.event.type.takeIf { it in setOf("manual", "shortcut", "button", "macro", "test") }.let { it ?: "trigger" }
            "macro_enabled", "macro_running" -> s.fact("${c.type}:${c["macro"]}") == c["state"]
            "screen_text" -> s.fact("screen_text")?.let { it.contains(c["text"], ignoreCase = true) == (c["state"] != "off") } ?: false
            // Her satır bir bildirim: paket, sekme, metin.
            "notification_present" -> s.fact("notifications")?.lines()?.any {
                (c["package"].isBlank() || it.substringBefore('\t') == c["package"]) && it.substringAfter('\t').contains(c["contains"], ignoreCase = true)
            }?.let { it == (c["state"] != "off") } ?: false
            "sensor" -> level(c, s.fact("sensor:${c["sensor"]}"))
            "brightness" -> level(c, s.fact("brightness"))
            "data_used" -> level(c, s.fact("data_used:${c["period"]}"))
            "clipboard" -> s.fact("clipboard")?.contains(c["contains"].trim(), ignoreCase = true) ?: false
            "scene" -> s.fact("scene:${c["name"].trim()}") == c["state"]
            "floating" -> s.fact("floating:${c["text"]}") == c["state"]
            "app_installed" -> s.fact("app_installed:${c["package"]}") == c["state"]
            "a11y_service" -> s.fact("a11y_service:${c["name"]}") == c["state"]
            "cell" -> s.fact("cell:${c["cells"]}") == c["state"]
            "system_setting" -> s.fact("setting:${c["table"]}:${c["key"].trim()}")?.let { Runner.compare(it, c["op"], c["value"]) } ?: false
            "ip" -> s.fact("ip")?.let { it.startsWith(c["address"].trim()) == (c["state"] != "off") } ?: false
            "android_auto", "dock", "work_profile", "watch", "edge_light", "camera_ring", "ringing", "speakerphone", "launcher", "camera", "mic", "torch", "speaking", "proximity", "flip", "usb", "network_type", "signal", "roaming", "roaming_allowed", "data", "usb_tether",
            "hotspot", "location_mode", "drawer", "overlay_text", "tile", "ambient", "adb", "helper", "mobile", "vpn", "nfc", "keyboard", "auto_rotate", "sync",
            "internet", "airplane", "gps", "headphones", "battery_saver", "locked", "dark", "orientation", "ringer", "dnd", "music", "in_call" ->
                s.fact(c.type) == c["state"]
            else -> false // Bilinmeyen kısıt makroyu serbest bırakmamalı
        }
    }

    private fun level(c: Item, value: String?): Boolean {
        val v = value?.toDoubleOrNull() ?: return false
        val limit = c["level"].toDoubleOrNull() ?: return false
        return if (c["op"] == "below") v < limit else v > limit
    }

    /** Numaralar son 10 hanesiyle karşılaştırılır: 0555..., +90555... aynı kişidir. Harfli gönderen adında arama yapılır. */
    fun sameSender(filter: String, from: String): Boolean {
        val f = filter.filter { it.isDigit() }
        return if (f.length >= 7 && filter.none { it.isLetter() }) from.filter { it.isDigit() }.endsWith(f.takeLast(10)) else from.contains(filter.trim(), ignoreCase = true)
    }

    private fun dayMatches(days: String, at: LocalDateTime) = ('0' + at.dayOfWeek.value) in days
}

/** Numarada yalnız rakam ve ayraç olabilir; * ve # içeren operatör kodları arka planda çalıştırılamaz. */
object PhoneNumber {
    private val allowed = Regex("""\+?[0-9 ()\-]{3,24}""")
    fun clean(number: String): String? = number.trim().takeIf { allowed.matches(it) }?.filter { it.isDigit() || it == '+' }
}

/**
 * Kısa sürede çok kez başlayan makroyu yakalar; birbirini tetikleyen makrolar telefonu kilitlemesin.
 * [resetOnBlock] kapalıysa sınır, eski kayıtlar süresini doldurana kadar engellemeyi sürdürür.
 */
class LoopGuard(private val limit: Int = 20, private val windowMs: Long = 10_000, private val resetOnBlock: Boolean = true) {
    private val starts = HashMap<String, ArrayDeque<Long>>()
    @Synchronized fun allow(id: String, now: Long): Boolean {
        val q = starts.getOrPut(id) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.first() > windowMs) q.removeFirst()
        if (q.size >= limit) { if (resetOnBlock) q.clear(); return false }
        q.addLast(now)
        return true
    }
}

object UrlPolicy {
    /** https her yere; şifresiz http yalnızca yerel ağa. */
    fun error(url: String): String? {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull()
        val host = uri?.host?.lowercase()?.trim('[', ']') ?: return "Geçersiz adres"
        return when (uri.scheme?.lowercase()) {
            "https" -> null
            "http" -> if (isLocal(host)) null else "Şifresiz http yalnızca yerel ağda kullanılabilir"
            else -> "Yalnızca http ve https desteklenir"
        }
    }

    private fun isLocal(host: String): Boolean {
        if (host == "localhost" || host == "::1" || host.endsWith(".local")) return true
        val p = host.split(".").map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31)
    }
}
