package com.mustafadroid.app.core

import kotlinx.serialization.json.*
import java.time.LocalDateTime
import java.time.LocalTime

/** Adım sayısı ve hızdan ne yapıldığını tahmin eder. Karar ancak art arda iki kez aynı çıkarsa değişir. */
class ActivityGuess {
    private var candidate = ""
    var current = ""
        private set

    /** Durum değiştiyse yeni durumu döndürür. [speed] m/sn; bilinmiyorsa null. */
    fun update(stepsPerMinute: Int, speed: Double?): String? {
        val now = classify(stepsPerMinute, speed)
        val stable = now == candidate
        candidate = now
        if (!stable || now == current) return null
        val first = current.isEmpty()
        current = now
        return if (first) null else now
    }

    companion object {
        fun classify(steps: Int, speed: Double?): String = when {
            speed != null && speed >= 6 -> "vehicle"
            steps >= 135 -> "running"
            steps >= 30 -> "walking"
            speed != null && speed >= 3 -> "vehicle"
            else -> "still"
        }
    }
}

/** Saat aralığı gece yarısını aşabilir. */
fun inWindow(from: String, to: String, t: LocalTime): Boolean {
    val a = parseTime(from) ?: return false
    val b = parseTime(to) ?: return false
    return if (a <= b) t >= a && t < b else t >= a || t < b
}

/** Ekran [off] anında kapandıysa ne zaman uyudu sayılacağı: süre dolmalı ve saat aralığa girmeli. */
fun sleepMoment(off: LocalDateTime, t: Item): LocalDateTime? {
    val full = off.plusMinutes(t["minutes"].toLongOrNull() ?: return null)
    if (inWindow(t["from"], t["to"], full.toLocalTime())) return full
    val start = full.toLocalDate().atTime(parseTime(t["from"]) ?: return null)
    return if (start < full) start.plusDays(1) else start
}

/** open-meteo.com yanıtı. */
data class Weather(val degrees: Double, val humidity: Int, val wind: Double, val rain: Double, val code: Int) {
    val state get() = when (code) {
        0, 1 -> "clear"
        2, 3 -> "cloudy"
        45, 48 -> "fog"
        in 71..77, 85, 86 -> "snow"
        in 95..99 -> "storm"
        in 51..67, in 80..82 -> "rain"
        else -> "cloudy"
    }

    fun holds(t: Item): Boolean = when (t["what"]) {
        "above" -> t["level"].toDoubleOrNull()?.let { degrees > it } ?: false
        "below" -> t["level"].toDoubleOrNull()?.let { degrees < it } ?: false
        // Fırtına da yağış sayılır.
        "rain" -> state == "rain" || state == "storm"
        else -> state == t["what"]
    }

    fun data() = mapOf("weather_degrees" to "%.0f".format(java.util.Locale.ROOT, degrees), "weather_state" to names.getValue(state), "weather_humidity" to "$humidity", "weather_wind" to "%.0f".format(java.util.Locale.ROOT, wind))
    fun json() = Lists.of(listOf(mapOf("derece" to data().getValue("weather_degrees"), "durum" to names.getValue(state), "nem" to "$humidity", "ruzgar" to data().getValue("weather_wind"), "yagis" to "$rain"))).removeSurrounding("[", "]")

    companion object {
        val names = mapOf("clear" to "açık", "cloudy" to "bulutlu", "fog" to "sisli", "rain" to "yağmurlu", "snow" to "karlı", "storm" to "fırtınalı")

        /** Konum yaklaşık bir kilometreye yuvarlanarak gönderilir. */
        fun url(p: Place) = "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,wind_speed_10m".format(java.util.Locale.ROOT, p.lat, p.lon)

        fun parse(text: String): Weather {
            val c = runCatching { Json.parseToJsonElement(text).jsonObject.getValue("current").jsonObject }.getOrElse { error("hava durumu yanıtı anlaşılamadı") }
            fun n(k: String) = c[k]?.jsonPrimitive?.doubleOrNull ?: 0.0
            return Weather(c["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: error("hava durumu yanıtı anlaşılamadı"), n("relative_humidity_2m").toInt(), n("wind_speed_10m"), n("precipitation"), n("weather_code").toInt())
        }
    }
}
