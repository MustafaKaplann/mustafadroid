package com.mustafadroid.app.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.*

data class Place(val lat: Double, val lon: Double) {
    override fun toString() = "%.5f,%.5f".format(java.util.Locale.ROOT, lat, lon)

    fun distanceTo(o: Place): Double {
        val dLat = Math.toRadians(o.lat - lat)
        val dLon = Math.toRadians(o.lon - lon)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat)) * cos(Math.toRadians(o.lat)) * sin(dLon / 2).pow(2)
        return 2 * 6_371_000 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    companion object {
        /** "41.0082,28.9784" biçimi. */
        fun parse(s: String): Place? {
            val p = s.split(',').map { it.trim().toDoubleOrNull() ?: return null }
            return if (p.size == 2 && p[0] in -90.0..90.0 && p[1] in -180.0..180.0) Place(p[0], p[1]) else null
        }
    }
}

/** Sınırda gidip gelen konum ölçümü art arda "girdi/çıktı" üretmesin: çıkış için biraz uzaklaşmak gerekir. Kararsızsa null. */
fun zoneState(distance: Double, radius: Double): String? = when {
    distance <= radius -> "on"
    distance > radius * 1.1 + 50 -> "off"
    else -> null
}

/** Gün doğumu ve batımı (yaklaşık bir iki dakika hassasiyet). Güneşin hiç doğmadığı veya batmadığı günde null. */
object Sun {
    fun time(date: LocalDate, place: Place, rising: Boolean, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
        val rad = PI / 180
        val n = date.toEpochDay() - LocalDate.of(2000, 1, 1).toEpochDay()
        val noon = n + 0.0009 - place.lon / 360 // J2000'den beri gün, yerel güneş öğlesi
        val m = (357.5291 + 0.98560028 * noon).mod(360.0)
        val c = 1.9148 * sin(m * rad) + 0.02 * sin(2 * m * rad) + 0.0003 * sin(3 * m * rad)
        val lambda = (m + c + 180 + 102.9372).mod(360.0)
        val transit = noon + 0.0053 * sin(m * rad) - 0.0069 * sin(2 * lambda * rad)
        val dec = asin(sin(lambda * rad) * sin(23.4397 * rad))
        val cosHour = (sin(-0.833 * rad) - sin(place.lat * rad) * sin(dec)) / (cos(place.lat * rad) * cos(dec))
        if (cosHour !in -1.0..1.0) return null
        val half = acos(cosHour) / rad / 360
        val day = if (rising) transit - half else transit + half
        val base = LocalDateTime.of(2000, 1, 1, 12, 0)
        return base.plusSeconds((day * 86_400).roundToLong()).atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDateTime()
    }

    fun isDay(at: LocalDateTime, place: Place, zone: ZoneId = ZoneId.systemDefault()): Boolean? {
        val rise = time(at.toLocalDate(), place, true, zone) ?: return null
        val set = time(at.toLocalDate(), place, false, zone) ?: return null
        return at >= rise && at < set
    }
}

/** Aralarında [gapMs]'den az süre olan vuruşları sayar. */
class Streak(private val gapMs: Long) {
    private var last = Long.MIN_VALUE / 2
    private var count = 0
    @Synchronized fun hit(now: Long): Int {
        count = if (now - last <= gapMs) count + 1 else 1
        last = now
        return count
    }
}
