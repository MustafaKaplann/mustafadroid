package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.provider.ContactsContract
import com.mustafadroid.app.core.*
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/** Takvim ve kişiler. Yalnız bunları kullanan makro varken okunur. */
@SuppressLint("MissingPermission") // İzin her girişte denetleniyor.
class Personal(private val context: Context) {
    private val resolver = context.contentResolver
    private fun need(a: Access) { if (!Accesses.granted(context, a)) error("izin eksik: ${Accesses.title(a)}") }

    fun events(from: LocalDateTime, to: LocalDateTime): List<CalendarEvent> {
        if (!Accesses.granted(context, Access.CALENDAR)) return emptyList()
        val zone = ZoneId.systemDefault()
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, ms(from)); ContentUris.appendId(it, ms(to)) }.build()
        val columns = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.ALL_DAY)
        return resolver.query(uri, columns, null, null, CalendarContract.Instances.BEGIN)?.use { c ->
            buildList {
                while (c.moveToNext() && size < 500) {
                    val allDay = c.getInt(6) == 1
                    // Bütün gün süren olaylar UTC gece yarısıyla saklanır.
                    fun time(i: Int) = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(i)), if (allDay) ZoneOffset.UTC else zone)
                    add(CalendarEvent(c.getString(0).orEmpty(), time(1), time(2), c.getString(3).orEmpty(), c.getString(4).orEmpty(), c.getString(5).orEmpty(), allDay))
                }
            }
        }.orEmpty()
    }

    /** Şu an süren olaylar; izin yoksa null. */
    fun current(): String? {
        if (!Accesses.granted(context, Access.CALENDAR)) return null
        val now = LocalDateTime.now()
        return events(now.minusMinutes(1), now.plusMinutes(1)).filter { it.start <= now && now < it.end }.joinToString("\n") { "${it.calendar}\t${it.title.replace('\n', ' ')}" }
    }

    fun list(a: Item, days: Long): String {
        need(Access.CALENDAR)
        val now = LocalDateTime.now()
        return Lists.of(events(now, now.plusDays(days)).filter { it.matches(a) }.map {
            mapOf("baslik" to it.title, "baslangic" to it.start.format(CalendarEvent.format), "bitis" to it.end.format(CalendarEvent.format), "yer" to it.location, "takvim" to it.calendar)
        })
    }

    fun add(a: Item, minutes: Long) {
        need(Access.CALENDAR)
        val start = (parseDate(a["date"]) ?: error("tarih anlaşılamadı")).atTime(parseTime(a["time"]) ?: error("saat anlaşılamadı")).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val id = resolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}", null, "${CalendarContract.Calendars.IS_PRIMARY} DESC")?.use { c ->
            var found: Long? = null
            while (found == null && c.moveToNext()) if (c.getString(1).orEmpty().contains(a["calendar"].trim(), ignoreCase = true)) found = c.getLong(0)
            found
        } ?: error("yazılabilir takvim bulunamadı")
        resolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, id)
            put(CalendarContract.Events.TITLE, a["title"])
            put(CalendarContract.Events.DESCRIPTION, a["text"])
            put(CalendarContract.Events.EVENT_LOCATION, a["location"])
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + minutes * 60_000)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }) ?: error("takvime eklenemedi")
    }

    fun contacts(filter: String): String {
        need(Access.CONTACTS)
        val f = filter.trim()
        val digits = f.filter { it.isDigit() }
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        return Lists.of(resolver.query(phone, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val name = c.getString(0).orEmpty()
                    val number = c.getString(1).orEmpty()
                    if (name.contains(f, ignoreCase = true) || (digits.length >= 3 && number.filter { it.isDigit() }.contains(digits))) add(mapOf("ad" to name, "numara" to number))
                }
            }
        }.orEmpty().distinct())
    }
}
