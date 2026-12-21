package com.mustafadroid.app

import com.mustafadroid.app.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class CoreTest {
    private fun item(type: String, vararg p: Pair<String, String>) = Item(type, mapOf(*p))
    private val tuesday = LocalDateTime.of(2026, 12, 22, 23, 30)

    private class FakeHost(val fail: Boolean = false) : Host {
        val done = mutableListOf<String>(); val logs = mutableListOf<String>(); val v = mutableMapOf<String, String>()
        override suspend fun perform(action: Item) {
            if (fail && action.type == "vibrate") error("bozuk"); done += action["text"].ifEmpty { action.type }
        }
        override fun values() = mapOf("battery" to "15")
        override fun getVars() = v
        override fun setVar(name: String, value: String) { v[name] = value }
        override fun log(message: String) { logs += message }
    }
    private fun run(vararg a: Item, host: FakeHost = FakeHost(), event: Event = Event("test")) =
        host.also { runBlocking { Runner.run(a.toList(), event, it) } }

    @Test fun nextTimeSkipsToMatchingDay() {
        val t = item("time", "time" to "08:00", "days" to "1")
        assertEquals(LocalDateTime.of(2026, 12, 28, 8, 0), Rules.nextTime(listOf(t), tuesday))
        assertNull(Rules.nextTime(listOf(item("time", "time" to "08:00", "days" to "")), tuesday))
    }
    @Test fun nextTimeSameMinuteGoesToNextWeek() {
        val t = item("time", "time" to "23:30", "days" to "2")
        assertEquals(tuesday.plusDays(7), Rules.nextTime(listOf(t), tuesday))
        assertTrue(Rules.dueAt(t, tuesday)); assertFalse(Rules.dueAt(t, tuesday.plusDays(1)))
    }
    @Test fun intervalWrapsAtMidnight() {
        val t = item("interval", "minutes" to "50")
        val next = Rules.nextTime(listOf(t), tuesday)!!
        assertEquals(LocalDateTime.of(2026, 12, 23, 0, 0), next); assertTrue(Rules.dueAt(t, next))
    }
    @Test fun batteryFiresOnlyWhenCrossing() {
        val t = item("battery", "op" to "below", "level" to "20")
        fun e(p: String, l: String) = Event("battery", mapOf("previous" to p, "level" to l))
        assertTrue(Rules.matches(t, e("20", "19"))); assertFalse(Rules.matches(t, e("19", "18"))); assertFalse(Rules.matches(t, e("", "10")))
    }
    @Test fun notificationFilter() {
        val e = Event("notification", mapOf("app_package" to "a.b", "not_title" to "Kargo", "not_text" to "Yolda"))
        assertTrue(Rules.matches(item("notification"), e))
        assertTrue(Rules.matches(item("notification", "package" to "a.b", "contains" to "yolda"), e))
        assertFalse(Rules.matches(item("notification", "package" to "x.y"), e))
        assertFalse(Rules.matches(item("notification").copy(enabled = false), e))
    }
    @Test fun constraints() {
        val s = DeviceState(tuesday, 50, charging = true, screenOn = false)
        assertTrue(Rules.allows(item("time_range", "from" to "22:00", "to" to "07:00"), s))
        assertFalse(Rules.allows(item("time_range", "from" to "09:00", "to" to "18:00"), s))
        assertTrue(Rules.allows(item("days", "days" to "2"), s)); assertTrue(Rules.allows(item("charging", "state" to "on"), s))
        assertFalse(Rules.allows(item("screen_state", "state" to "on"), s)); assertFalse(Rules.allows(item("yok"), s))
    }
    @Test fun ifElse() {
        val cond = item("if", "left" to "{battery}", "op" to "<", "right" to "20")
        val rest = arrayOf(item("toast", "text" to "az"), item("else"), item("toast", "text" to "çok"), item("endif"), item("toast", "text" to "son"))
        assertEquals(listOf("az", "son"), run(cond, *rest).done)
        assertEquals(listOf("çok", "son"), run(cond.copy(params = cond.params + ("op" to ">")), *rest).done)
    }
    @Test fun nestedLoops() {
        val h = run(item("loop", "count" to "2"), item("loop", "count" to "3"), item("toast", "text" to "x"), item("endloop"), item("endloop"))
        assertEquals(6, h.done.size)
    }
    @Test fun unbalancedBlocksDoNotRun() {
        assertTrue(run(item("toast", "text" to "x"), item("if")).done.isEmpty())
        assertNotNull(Blocks.parse(listOf(item("endloop"))).error); assertNotNull(Blocks.parse(listOf(item("if"), item("endloop"))).error)
    }
    @Test fun variablesAndNoReinterpretation() {
        val h = run(item("set_var", "name" to "a", "value" to "{not_text}"), item("toast", "text" to "{v=a}|{yok}"),
            event = Event("notification", mapOf("not_text" to "{battery}")))
        assertEquals(listOf("{battery}|{yok}"), h.done)
    }
    @Test fun failingActionIsLoggedAndRunContinues() {
        val h = run(item("vibrate"), item("toast", "text" to "devam"), host = FakeHost(fail = true))
        assertEquals(listOf("devam"), h.done); assertTrue(h.logs.single().contains("bozuk"))
    }
    @Test fun valuesInsideUrlAreEncoded() {
        val v = mapOf("not_text" to "a&x=1 @kötü.com/", "u" to "https://example.com/")
        assertEquals("https://example.com/?q=a%26x%3D1%20%40k%C3%B6t%C3%BC.com%2F", MagicText.fill("https://example.com/?q={not_text}", v, emptyMap(), url = true))
        assertEquals("https://example.com/", MagicText.fill("{u}", v, emptyMap(), url = true))
        assertEquals("not: a&x=1 @kötü.com/", MagicText.fill("not: {not_text}", v, emptyMap()))
    }
    @Test fun urlPolicy() {
        for (ok in listOf("https://example.com/a", "http://192.168.1.5:8123/x", "http://10.0.0.1", "http://ev.local")) assertNull(ok, UrlPolicy.error(ok))
        for (bad in listOf("http://example.com", "http://192.168.1.5.example.com", "file:///etc/hosts", "http://172.32.0.1", "http://192.168.1.5@example.com", "saçma")) assertNotNull(bad, UrlPolicy.error(bad))
    }
    @Test fun catalogDefaultsAndValidation() {
        assertEquals(Catalog.all.size, Catalog.all.distinctBy { it.kind to it.type }.size)
        val time = Catalog.find(Kind.TRIGGER, "time")!!
        assertNull(Catalog.validate(time, Catalog.create(time).params)); assertNotNull(Catalog.validate(time, mapOf("time" to "25:00", "days" to "1")))
        val ok = Macro("Ad", triggers = listOf(Catalog.create(time)), actions = listOf(item("toast", "text" to "x")))
        assertNull(Catalog.validate(ok)); assertNotNull(Catalog.validate(ok.copy(actions = ok.actions + item("endif"))))
    }
    @Test fun macroJsonRoundTrip() {
        val m = Macro("Gece", triggers = listOf(item("time", "time" to "23:00")))
        assertEquals(m, Json.decodeFromString<Macro>(Json.encodeToString(m)))
    }
}
