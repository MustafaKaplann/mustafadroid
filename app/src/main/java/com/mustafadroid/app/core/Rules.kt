package com.mustafadroid.app.core

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private val timeRegex = Regex("""(\d{1,2}):(\d{2})""")

fun parseTime(s: String): LocalTime? {
    val (h, m) = timeRegex.matchEntire(s.trim())?.destructured ?: return null
    return if (h.toInt() < 24 && m.toInt() < 60) LocalTime.of(h.toInt(), m.toInt()) else null
}

/** [fact], cihazın o anki durumunu ada göre verir (ör. "wifi" → "on"); bilinmiyorsa null. Yalnız gerekince sorulur. */
class DeviceState(
    val now: LocalDateTime,
    val battery: Int,
    val charging: Boolean,
    val screenOn: Boolean,
    val vars: Map<String, String> = emptyMap(),
    val fact: (String) -> String? = { null },
)

object Rules {
    /** Zaman tetikleyicisi bu dakikada çalışmalı mı? */
    fun dueAt(trigger: Item, at: LocalDateTime): Boolean = when (trigger.type) {
        "time" -> parseTime(trigger["time"]) == at.toLocalTime().truncatedTo(ChronoUnit.MINUTES) && dayMatches(trigger["days"], at)
        "interval" -> trigger["minutes"].toIntOrNull()?.takeIf { it > 0 }?.let { (at.hour * 60 + at.minute) % it == 0 } ?: false
        else -> false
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
            else -> null
        }
    }.minOrNull()

    fun matches(t: Item, e: Event): Boolean {
        if (!t.enabled || t.type != e.type) return false
        fun d(k: String) = e.data[k].orEmpty()
        return when (t.type) {
            "battery" -> {
                val limit = t["level"].toIntOrNull() ?: return false
                val prev = d("previous").toIntOrNull() ?: return false
                val level = d("level").toIntOrNull() ?: return false
                if (t["op"] == "below") prev >= limit && level < limit else prev <= limit && level > limit
            }
            "boot", "shake", "tile" -> true
            "power", "screen", "headset", "wifi", "internet", "airplane", "battery_saver", "gps", "dark", "orientation",
            "ringer", "dnd", "music", "flip", "proximity", "package", "call" -> t["state"] == d("state")
            "bluetooth" -> t["state"] == d("state") && d("bt_name").contains(t["name"].trim(), ignoreCase = true)
            "variable" -> t["name"].trim() == d("var_name")
            "app_opened", "app_closed" -> t["package"] == d("app_package")
            "notification" -> (t["package"].isBlank() || t["package"] == d("app_package")) &&
                (t["contains"].isBlank() || "${d("not_title")}\n${d("not_text")}".contains(t["contains"], ignoreCase = true))
            else -> false
        }
    }

    fun allows(m: Macro, s: DeviceState): Boolean {
        val active = m.constraints.filter { it.enabled }
        return if (m.anyConstraint && active.isNotEmpty()) active.any { allows(it, s) } else active.all { allows(it, s) }
    }

    fun allows(c: Item, s: DeviceState): Boolean {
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
            "wifi", "internet", "airplane", "gps", "headphones", "battery_saver", "locked", "dark", "orientation", "ringer", "dnd", "music", "in_call" ->
                s.fact(c.type) == c["state"]
            else -> false // Bilinmeyen kısıt makroyu serbest bırakmamalı
        }
    }

    private fun dayMatches(days: String, at: LocalDateTime) = ('0' + at.dayOfWeek.value) in days
}

/** Numarada yalnız rakam ve ayraç olabilir; * ve # içeren operatör kodları arka planda çalıştırılamaz. */
object PhoneNumber {
    private val allowed = Regex("""\+?[0-9 ()\-]{3,24}""")
    fun clean(number: String): String? = number.trim().takeIf { allowed.matches(it) }?.filter { it.isDigit() || it == '+' }
}

/** Kısa sürede çok kez başlayan makroyu yakalar; birbirini tetikleyen makrolar telefonu kilitlemesin. */
class LoopGuard(private val limit: Int = 20, private val windowMs: Long = 10_000) {
    private val starts = HashMap<String, ArrayDeque<Long>>()
    @Synchronized fun allow(id: String, now: Long): Boolean {
        val q = starts.getOrPut(id) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.first() > windowMs) q.removeFirst()
        if (q.size >= limit) { q.clear(); return false }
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
