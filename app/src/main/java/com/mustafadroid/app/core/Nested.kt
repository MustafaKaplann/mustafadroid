package com.mustafadroid.app.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/** Başka bir parçanın içinde duran parçalar (grup, bekleme, şart). Alan değeri, parçaların JSON listesidir. */
object Nested {
    /** Bu alanlara sihirli metin dışarıdan doldurulmaz: gelen değer listenin yapısını bozabilir. İçteki parça kendi metnini kendisi doldurur. */
    val keys = setOf("items", "when")
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(Item.serializer())
    private val cache = ConcurrentHashMap<String, List<Item>>()

    fun encode(items: List<Item>): String = if (items.isEmpty()) "" else json.encodeToString(ser, items)
    fun decode(text: String): List<Item> {
        if (text.isBlank()) return emptyList()
        if (cache.size > 200) cache.clear()
        return cache.getOrPut(text) { runCatching { json.decodeFromString(ser, text) }.getOrDefault(emptyList()) }
    }
}

/** Tetikleyici ve varsa grubun içindekiler. */
fun Item.withChildren(): List<Item> = if (!enabled) emptyList() else if (type == "trigger_group") Nested.decode(this["items"]).filter { it.enabled } else listOf(this)

/** Bütün tetikleyicileri belli bir süre içinde gerçekleşen grubu yakalar. */
class GroupTracker {
    private val hits = HashMap<String, HashMap<String, Long>>()

    /** [child] az önce gerçekleşti. Grup tamamlandıysa true döner ve sayım sıfırlanır. */
    @Synchronized fun hit(group: Item, child: Item, now: Long): Boolean {
        val children = Nested.decode(group["items"]).filter { it.enabled }
        val window = (group["seconds"].toLongOrNull() ?: return false) * 1000
        val seen = hits.getOrPut(group.id) { HashMap() }
        seen[child.id] = now
        val times = children.map { c -> seen[c.id]?.takeIf { now - it <= window } ?: return false }
        if (group["ordered"] == "yes" && times.zipWithNext().any { (a, b) -> a > b }) return false
        hits -= group.id
        return true
    }
}

/** Kronometre. Telefon yeniden başlasa da saymayı sürdürür. [since] 0 ise duruyor. */
data class Stopwatch(val total: Long = 0, val since: Long = 0) {
    val running get() = since > 0
    fun elapsed(now: Long) = total + if (running) (now - since).coerceAtLeast(0) else 0
    fun start(now: Long) = if (running) this else copy(since = now)
    fun stop(now: Long) = Stopwatch(elapsed(now))
    /** Bu saniyeye ulaşacağı an; duruyorsa veya geçtiyse null. */
    fun reaches(seconds: Long, now: Long): Long? = if (running && elapsed(now) < seconds * 1000) since + seconds * 1000 - total else null
    override fun toString() = "$total|$since"

    companion object {
        fun parse(s: String?): Stopwatch = s.orEmpty().split('|').mapNotNull { it.toLongOrNull() }.let { if (it.size == 2) Stopwatch(it[0], it[1]) else Stopwatch() }
    }
}

data class CalendarEvent(
    val title: String, val start: java.time.LocalDateTime, val end: java.time.LocalDateTime,
    val calendar: String = "", val location: String = "", val description: String = "", val allDay: Boolean = false,
) {
    fun matches(i: Item) = title.contains(i["contains"].trim(), ignoreCase = true) && calendar.contains(i["calendar"].trim(), ignoreCase = true)

    /** Takvim tetikleyicisinin bu olay için çalışacağı an. */
    fun moment(t: Item): java.time.LocalDateTime? = if (!matches(t)) null else
        (if (t["state"] == "off") end else start).minusMinutes(t["minutes"].toLongOrNull() ?: 0).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)

    fun data() = mapOf("cal_title" to title, "cal_location" to location, "cal_text" to description,
        "cal_start" to start.format(format), "cal_end" to end.format(format))

    companion object { val format: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm") }
}
