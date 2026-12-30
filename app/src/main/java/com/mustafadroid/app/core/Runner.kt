package com.mustafadroid.app.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** {battery}, {not_title} veya {v=ad} gibi ifadeleri tek geçişte doldurur; gelen değer yeniden yorumlanmaz. */
object MagicText {
    /** Düzenleyicide önerilen değerler. */
    val known = listOf(
        "battery" to "Pil seviyesi", "charging" to "Şarjda mı (evet/hayır)", "time" to "Saat", "date" to "Tarih",
        "weekday" to "Haftanın günü", "hour" to "Saat, yalnız sayı", "minute" to "Dakika", "day" to "Ayın günü", "month" to "Ay, sayı", "year" to "Yıl",
        "macro_name" to "Makronun adı", "device" to "Telefon modeli", "storage_free" to "Boş depolama (GB)", "ringer" to "Zil modu",
        "volume" to "Medya sesi (%)", "wifi" to "Wi-Fi bağlı mı (evet/hayır)",
        "not_title" to "Bildirim başlığı", "not_text" to "Bildirim metni", "app_name" to "Olayın uygulaması", "app_package" to "Olayın uygulama kimliği",
        "ssid" to "Bağlı Wi-Fi'nin adı", "battery_temp" to "Pil sıcaklığı (°C)",
        "sms_from" to "SMS'i gönderen", "sms_text" to "SMS metni", "shared_text" to "Paylaşılan metin",
        "bt_name" to "Bluetooth cihazının adı", "var_value" to "Değişen değişkenin yeni değeri",
    )

    private val token = Regex("""\{(v=)?([^{}]+)\}""")
    fun isUsedIn(text: String) = token.containsMatchIn(text)
    fun fill(text: String, values: Map<String, String>, vars: Map<String, String>, url: Boolean = false): String = token.replace(text) { m ->
        val key = m.groupValues[2].trim()
        val value = if (m.groupValues[1].isNotEmpty()) vars[key].orEmpty() else values[key]
        when {
            value == null -> m.value
            // Adresin içine giren değer (ör. bildirim metni) sunucuyu veya parametreleri değiştirememeli.
            url && m.range.first > 0 -> java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
            else -> value
        }
    }
}

/**
 * Eğer ve tekrar bloklarının eşleşmesi.
 * [jump]: eğer/değilse eğer → sonraki dal, tekrar ↔ tekrar sonu, çık/geç → tekrar sonu. [end]: her dal → eğer sonu.
 */
class Blocks private constructor(val jump: Map<Int, Int>, val end: Map<Int, Int>, val error: String?) {
    companion object {
        private val loops = setOf("loop", "while")

        fun parse(actions: List<Item>): Blocks {
            val jump = HashMap<Int, Int>()
            val end = HashMap<Int, Int>()
            val stack = ArrayDeque<MutableList<Int>>() // Her blok, dallarının sıra numaralarını tutar.
            val exits = ArrayList<Pair<Int, Int>>()
            fun fail(m: String) = Blocks(emptyMap(), emptyMap(), m)
            actions.forEachIndexed { i, a ->
                val top = stack.lastOrNull()
                val branch = top?.let { actions[it.last()].type }
                when (a.type) {
                    "if", "loop", "while" -> stack.addLast(mutableListOf(i))
                    "elseif", "else" -> {
                        if (branch != "if" && branch != "elseif") return fail("\"${if (a.type == "else") "Değilse" else "Değilse eğer"}\" bir \"Eğer\" içinde olmalı")
                        jump[top.last()] = i
                        top += i
                    }
                    "endif" -> {
                        if (branch == null || branch in loops) return fail("\"Eğer sonu\" fazladan")
                        jump[top.last()] = i
                        top.forEach { end[it] = i }
                        stack.removeLast()
                    }
                    "endloop" -> {
                        if (branch !in loops) return fail("\"Tekrar sonu\" fazladan")
                        val start = stack.removeLast().first()
                        jump[start] = i
                        jump[i] = start
                    }
                    "break", "continue" -> {
                        val loop = stack.lastOrNull { actions[it.first()].type in loops }
                            ?: return fail("\"${Catalog.find(Kind.ACTION, a.type)?.title}\" bir tekrarın içinde olmalı")
                        exits += i to loop.first()
                    }
                }
            }
            if (stack.isNotEmpty()) return fail(if (actions[stack.last().first()].type in loops) "\"Tekrar sonu\" eksik" else "\"Eğer sonu\" eksik")
            exits.forEach { (i, start) -> jump[i] = jump.getValue(start) }
            return Blocks(jump, end, null)
        }
    }
}

interface Host {
    /** Cihazla ilgili eylemi yapar; parametrelerin sihirli metni önceden doldurulmuştur. */
    suspend fun perform(action: Item)
    fun values(): Map<String, String>
    fun getVars(): Map<String, String>
    fun setVar(name: String, value: String)
    fun removeVar(name: String)
    fun log(message: String)
}

object Runner {
    private const val MAX_STEPS = 10_000

    suspend fun run(all: List<Item>, event: Event, host: Host) {
        val actions = all.filter { it.enabled }
        val blocks = Blocks.parse(actions)
        blocks.error?.let { host.log("Durduruldu: $it"); return }
        val remaining = HashMap<Int, Int>()

        fun filled(i: Int): Item {
            val raw = actions[i]
            if (raw.params.values.none { '{' in it }) return raw
            val values = host.values() + event.data
            return raw.copy(params = raw.params.mapValues { MagicText.fill(it.value, values, host.getVars(), url = it.key == "url") })
        }
        fun holds(a: Item) = compare(a["left"], a["op"], a["right"])

        var pc = 0
        var steps = 0
        while (pc < actions.size) {
            if (++steps > MAX_STEPS) { host.log("Durduruldu: çok fazla adım"); return }
            val a = filled(pc)
            when (a.type) {
                "if" -> if (!holds(a)) {
                    var next = blocks.jump.getValue(pc)
                    while (actions[next].type == "elseif" && !holds(filled(next))) next = blocks.jump.getValue(next)
                    pc = next
                }
                // Buraya ancak önceki dal bitince gelinir.
                "elseif", "else" -> pc = blocks.end.getValue(pc)
                "endif" -> Unit
                "loop" -> {
                    val count = a["count"].trim().toIntOrNull() ?: 0
                    if (count > 0) remaining[pc] = count else pc = blocks.jump.getValue(pc)
                }
                "while" -> if (!holds(a)) pc = blocks.jump.getValue(pc)
                "endloop" -> {
                    val start = blocks.jump.getValue(pc)
                    if (actions[start].type == "while") { pc = start; continue }
                    val left = (remaining[start] ?: 0) - 1
                    remaining[start] = left
                    if (left > 0) pc = start
                }
                "break" -> pc = blocks.jump.getValue(pc)
                "continue" -> { pc = blocks.jump.getValue(pc); continue }
                "stop" -> return
                "wait" -> delay((a["seconds"].trim().toLongOrNull() ?: 0).coerceIn(0, 3600) * 1000)
                "log" -> host.log(a["text"])
                else -> try {
                    if (!compute(a, host)) host.perform(a)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val title = Catalog.find(Kind.ACTION, a.type)?.title ?: a.type
                    host.log("Hata, $title: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            pc++
        }
    }

    /** Cihaza ihtiyaç duymayan eylemler. Eylem burada karşılandıysa true. */
    private fun compute(a: Item, host: Host): Boolean {
        fun store(value: String) = host.setVar(a["var"].trim(), value)
        fun long(key: String) = a[key].trim().toLongOrNull() ?: error("sayı değil: ${a[key]}")
        when (a.type) {
            "set_var" -> host.setVar(a["name"].trim(), a["value"])
            "del_var" -> host.removeVar(a["name"].trim())
            "calc" -> store(Compute.calc(a["expr"]))
            "random" -> store(Compute.random(long("min"), long("max")))
            "text" -> store(Compute.text(a["op"], a["text"], a["find"], a["with"]))
            "json" -> store(Compute.json(a["text"], a["path"]))
            else -> return false
        }
        return true
    }

    fun compare(left: String, op: String, right: String): Boolean {
        val l = left.trim().toDoubleOrNull()
        val r = right.trim().toDoubleOrNull()
        val order = if (l != null && r != null) l.compareTo(r) else left.compareTo(right, ignoreCase = true)
        return when (op) {
            "=" -> order == 0
            "!=" -> order != 0
            ">" -> order > 0
            "<" -> order < 0
            "contains" -> left.contains(right, ignoreCase = true)
            else -> false
        }
    }
}
