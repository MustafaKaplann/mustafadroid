package com.mustafadroid.app.core

import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/** Değişken ve metin eylemlerinin cihazdan bağımsız kısmı. Hatalı girdide açıklamalı istisna atar. */
object Compute {
    private val turkish = Locale.forLanguageTag("tr")

    /** + - * / % ve parantez. Virgül ondalık ayıracı sayılır. */
    fun calc(expression: String): String {
        if (expression.length > 500) error("işlem çok uzun")
        return Parser(expression.replace(',', '.')).parse().stripTrailingZeros().toPlainString()
    }

    fun text(op: String, text: String, find: String, with: String): String = when (op) {
        "upper" -> text.uppercase(turkish)
        "lower" -> text.lowercase(turkish)
        "trim" -> text.trim()
        "length" -> text.length.toString()
        "replace" -> if (find.isEmpty()) text else text.replace(find, with)
        "extract" -> try {
            // Parantezli grup varsa onu, yoksa bulunan metnin tamamını verir.
            Regex(find).find(text)?.let { m -> m.groupValues.getOrNull(1) ?: m.value }.orEmpty()
        } catch (_: java.util.regex.PatternSyntaxException) {
            error("düzenli ifade hatalı")
        } catch (_: StackOverflowError) {
            error("düzenli ifade bu metin için çok karmaşık")
        }
        else -> error("bilinmeyen metin işlemi")
    }

    fun random(min: Long, max: Long): String = (minOf(min, max)..maxOf(min, max)).random().toString()

    private val step = Regex("""([^.\[\]]+)|\[(\d+)]""")

    /** a.b[0].c biçimindeki yolu izler. */
    fun json(text: String, path: String): String {
        var e: JsonElement = try { Json.parseToJsonElement(text) } catch (_: Exception) { error("metin geçerli JSON değil") }
        for (m in step.findAll(path.trim())) {
            val index = m.groupValues[2]
            e = (if (index.isNotEmpty()) (e as? JsonArray)?.getOrNull(index.toIntOrNull() ?: -1) else (e as? JsonObject)?.get(m.groupValues[1]))
                ?: error("yol bulunamadı: ${m.value}")
        }
        return (e as? JsonPrimitive)?.content ?: e.toString()
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun parse(): BigDecimal = sum().also { skip(); if (i < s.length) error("işlemde beklenmeyen karakter: ${s[i]}") }

        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun take(c: Char): Boolean { skip(); return (i < s.length && s[i] == c).also { if (it) i++ } }

        private fun sum(): BigDecimal {
            var v = product()
            while (true) v = if (take('+')) v.add(product(), PRECISION) else if (take('-')) v.subtract(product(), PRECISION) else return v
        }
        private fun product(): BigDecimal {
            var v = unary()
            while (true) v = when {
                take('*') -> v.multiply(unary(), PRECISION)
                take('/') -> v.divide(divisor(), PRECISION)
                take('%') -> v.remainder(divisor(), PRECISION)
                else -> return v
            }
        }
        private fun divisor() = unary().also { if (it.signum() == 0) error("sıfıra bölünemez") }
        private fun unary(): BigDecimal = if (take('-')) unary().negate() else value()
        private fun value(): BigDecimal {
            if (take('(')) return sum().also { if (!take(')')) error("parantez kapanmamış") }
            val start = i
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) i++
            return s.substring(start, i).toBigDecimalOrNull() ?: error("işlemde sayı bekleniyordu")
        }
        private companion object { val PRECISION: MathContext = MathContext.DECIMAL64 }
    }
}
