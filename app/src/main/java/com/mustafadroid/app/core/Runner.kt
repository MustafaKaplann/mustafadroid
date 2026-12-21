package com.mustafadroid.app.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** {battery}, {not_title} veya {v=ad} gibi ifadeleri tek geçişte doldurur; gelen değer yeniden yorumlanmaz. */
object MagicText {
    private val token = Regex("""\{(v=)?([^{}]+)\}""")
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

/** Eğer/tekrar bloklarının eşleşmesi. [jump]: eğer → değilse/son, değilse → son, tekrar ↔ tekrar sonu. */
class Blocks private constructor(val jump: Map<Int, Int>, val error: String?) {
    companion object {
        fun parse(actions: List<Item>): Blocks {
            val jump = HashMap<Int, Int>()
            val stack = ArrayDeque<Int>()
            fun fail(m: String) = Blocks(emptyMap(), m)
            actions.forEachIndexed { i, a ->
                val top = stack.lastOrNull()?.let { actions[it].type }
                when (a.type) {
                    "if", "loop" -> stack.addLast(i)
                    "else" -> { if (top != "if") return fail("\"Değilse\" bir \"Eğer\" içinde olmalı"); jump[stack.removeLast()] = i; stack.addLast(i) }
                    "endif" -> { if (top != "if" && top != "else") return fail("\"Eğer sonu\" fazladan"); jump[stack.removeLast()] = i }
                    "endloop" -> { if (top != "loop") return fail("\"Tekrar sonu\" fazladan"); val s = stack.removeLast(); jump[s] = i; jump[i] = s }
                }
            }
            return if (stack.isEmpty()) Blocks(jump, null)
            else fail(if (actions[stack.last()].type == "loop") "\"Tekrar sonu\" eksik" else "\"Eğer sonu\" eksik")
        }
    }
}

interface Host {
    /** Cihazla ilgili eylemi yapar; parametrelerin sihirli metni önceden doldurulmuştur. */
    suspend fun perform(action: Item)
    fun values(): Map<String, String>
    fun getVars(): Map<String, String>
    fun setVar(name: String, value: String)
    fun log(message: String)
}

object Runner {
    private const val MAX_STEPS = 10_000

    suspend fun run(all: List<Item>, event: Event, host: Host) {
        val actions = all.filter { it.enabled }
        val blocks = Blocks.parse(actions)
        blocks.error?.let { host.log("Durduruldu: $it"); return }
        val remaining = HashMap<Int, Int>()
        var pc = 0
        var steps = 0
        while (pc < actions.size) {
            if (++steps > MAX_STEPS) { host.log("Durduruldu: çok fazla adım"); return }
            val raw = actions[pc]
            val values = host.values() + event.data
            val a = raw.copy(params = raw.params.mapValues { MagicText.fill(it.value, values, host.getVars(), url = it.key == "url") })
            when (a.type) {
                "if" -> if (!compare(a["left"], a["op"], a["right"])) pc = blocks.jump.getValue(pc)
                "else" -> pc = blocks.jump.getValue(pc)
                "endif" -> Unit
                "loop" -> remaining[pc] = a["count"].toIntOrNull() ?: 0
                "endloop" -> {
                    val start = blocks.jump.getValue(pc)
                    val left = (remaining[start] ?: 0) - 1
                    remaining[start] = left
                    if (left > 0) pc = start
                }
                "wait" -> delay((a["seconds"].toLongOrNull() ?: 0) * 1000)
                "set_var" -> host.setVar(a["name"].trim(), a["value"])
                "log" -> host.log(a["text"])
                else -> try {
                    host.perform(a)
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
