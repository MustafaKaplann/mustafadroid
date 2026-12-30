package com.mustafadroid.app.core

import kotlinx.serialization.json.*

/** Liste ve sözlükler değişkende JSON olarak durur; sıra numaraları 1'den başlar. */
object Lists {
    private fun parse(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    private fun JsonElement.text() = (this as? JsonPrimitive)?.content ?: toString()
    /** Liste veya sözlük yazılmışsa yapısı korunur, kalan her şey metindir. */
    private fun element(value: String): JsonElement =
        if (value.trimStart().firstOrNull() in listOf('{', '[')) parse(value) ?: JsonPrimitive(value) else JsonPrimitive(value)

    private fun list(text: String): List<JsonElement> = if (text.isBlank()) emptyList() else (parse(text) as? JsonArray) ?: error("değişken bir liste değil")
    private fun dict(text: String): Map<String, JsonElement> = if (text.isBlank()) emptyMap() else (parse(text) as? JsonObject) ?: error("değişken bir sözlük değil")

    /** Sonuç: değişen liste ([changed]) veya okunan değer ([value]). */
    class Result(val changed: String? = null, val value: String? = null)

    fun list(op: String, text: String, value: String, index: String): Result {
        val l = if (op == "split") emptyList() else list(text)
        fun at(): Int = (index.trim().toIntOrNull() ?: error("sıra numarası gerekli")).also { if (it !in 1..l.size) error("listede $it. sıra yok") } - 1
        fun set(r: List<JsonElement>) = Result(changed = JsonArray(r).toString())
        val order = Comparator<JsonElement> { a, b ->
            val x = a.text().toDoubleOrNull(); val y = b.text().toDoubleOrNull()
            if (x != null && y != null) x.compareTo(y) else a.text().compareTo(b.text(), ignoreCase = true)
        }
        return when (op) {
            "add" -> set(if (index.isBlank()) l + element(value) else l.toMutableList().apply { add((index.trim().toIntOrNull() ?: error("sıra numarası gerekli")).coerceIn(1, size + 1) - 1, element(value)) })
            "set" -> at().let { i -> set(l.mapIndexed { n, e -> if (n == i) element(value) else e }) }
            "remove" -> at().let { i -> set(l.filterIndexed { n, _ -> n != i }) }
            "remove_value" -> set(l.filterNot { it.text() == value })
            "clear" -> set(emptyList())
            "sort" -> set(l.sortedWith(order))
            "sort_down" -> set(l.sortedWith(order.reversed()))
            "reverse" -> set(l.reversed())
            "shuffle" -> set(l.shuffled())
            "unique" -> set(l.distinctBy { it.text() })
            "split" -> set(text.split(value.ifEmpty { "\n" }).map { JsonPrimitive(it.trim()) })
            "get" -> Result(value = l[at()].text())
            "count" -> Result(value = "${l.size}")
            "find" -> Result(value = "${l.indexOfFirst { it.text().equals(value, ignoreCase = true) } + 1}")
            "join" -> Result(value = l.joinToString(value) { it.text() })
            else -> error("bilinmeyen liste işlemi")
        }
    }

    fun dict(op: String, text: String, key: String, value: String): Result {
        val d = dict(text)
        fun set(r: Map<String, JsonElement>) = Result(changed = JsonObject(r).toString())
        fun list(r: Collection<String>) = Result(value = JsonArray(r.map { element(it) }).toString())
        return when (op) {
            "set" -> set(d + (key to element(value)))
            "remove" -> set(d - key)
            "clear" -> set(emptyMap())
            "get" -> Result(value = d[key]?.text().orEmpty())
            "has" -> Result(value = if (key in d) "evet" else "hayır")
            "keys" -> Result(value = JsonArray(d.keys.map(::JsonPrimitive)).toString())
            "values" -> list(d.values.map { it.text() })
            "count" -> Result(value = "${d.size}")
            else -> error("bilinmeyen sözlük işlemi")
        }
    }

    /** Her biri için dönülecek (sıra veya anahtar, değer) çiftleri. JSON değilse satır satır. */
    fun entries(text: String): List<Pair<String, String>> = if (text.isBlank()) emptyList() else when (val e = parse(text)) {
        is JsonArray -> e.mapIndexed { i, v -> "${i + 1}" to v.text() }
        is JsonObject -> e.map { (k, v) -> k to v.text() }
        else -> text.lines().filter { it.isNotBlank() }.mapIndexed { i, v -> "${i + 1}" to v }
    }

    fun of(rows: List<Map<String, String>>): String = JsonArray(rows.map { r -> JsonObject(r.mapValues { JsonPrimitive(it.value) }) }).toString()
}
