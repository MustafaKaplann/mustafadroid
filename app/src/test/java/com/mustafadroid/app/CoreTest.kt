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
        override fun removeVar(name: String) { v.remove(name) }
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
    @Test fun elseIfRunsOnlyFirstMatchingBranch() {
        fun branch(kind: String, right: String) = item(kind, "left" to "{battery}", "op" to "=", "right" to right)
        fun go(a: String, b: String) = run(branch("if", a), item("toast", "text" to "1"), branch("elseif", b), item("toast", "text" to "2"),
            branch("elseif", "15"), item("toast", "text" to "3"), item("else"), item("toast", "text" to "4"), item("endif"), item("toast", "text" to "son")).done
        assertEquals(listOf("1", "son"), go("15", "15")); assertEquals(listOf("2", "son"), go("0", "15")); assertEquals(listOf("3", "son"), go("0", "0"))
        assertNotNull(Blocks.parse(listOf(item("if"), item("else"), item("elseif"), item("endif"))).error)
    }
    @Test fun whileBreakContinueStop() {
        val counter = arrayOf(item("set_var", "name" to "i", "value" to "0"), item("while", "left" to "{v=i}", "op" to "<", "right" to "5"),
            item("calc", "expr" to "{v=i}+1", "var" to "i"))
        fun at(n: String, then: String) = arrayOf(item("if", "left" to "{v=i}", "op" to "=", "right" to n), item(then), item("endif"))
        val tail = arrayOf(item("toast", "text" to "{v=i}"), item("endloop"), item("toast", "text" to "son"))
        assertEquals(listOf("1", "2", "3", "4", "5", "son"), run(*counter, *tail).done)
        assertEquals(listOf("1", "2", "son"), run(*counter, *at("3", "break"), *tail).done)
        assertEquals(listOf("1", "2", "4", "5", "son"), run(*counter, *at("3", "continue"), *tail).done)
        assertEquals(listOf("1", "2"), run(*counter, *at("3", "stop"), *tail).done)
        assertNotNull(Blocks.parse(listOf(item("break"))).error)
    }
    @Test fun endlessLoopIsStopped() {
        val h = run(item("while", "left" to "1", "op" to "=", "right" to "1"), item("endloop"))
        assertTrue(h.logs.single().contains("çok fazla adım"))
    }
    @Test fun loopCountCanBeZeroOrVariable() {
        assertEquals(listOf("son"), run(item("loop", "count" to "0"), item("toast", "text" to "x"), item("endloop"), item("toast", "text" to "son")).done)
        val h = run(item("set_var", "name" to "n", "value" to "2"), item("loop", "count" to "{v=n}"), item("toast", "text" to "x"), item("endloop"))
        assertEquals(2, h.done.size)
        assertNull(Catalog.validate(Catalog.find(Kind.ACTION, "loop")!!, mapOf("count" to "{v=n}")))
        assertNotNull(Catalog.validate(Catalog.find(Kind.TRIGGER, "interval")!!, mapOf("minutes" to "{v=n}")))
    }
    private fun fails(block: () -> Unit) = assertTrue(runCatching(block).exceptionOrNull() is IllegalStateException)
    @Test fun calculator() {
        assertEquals("7", Compute.calc("1 + 2 * 3")); assertEquals("9", Compute.calc("(1+2)*3")); assertEquals("-2.5", Compute.calc("-5/2"))
        assertEquals("0.3", Compute.calc("0,1+0,2")); assertEquals("1", Compute.calc("10 % 3")); assertEquals("100", Compute.calc("50*2")); assertEquals("-1", Compute.calc("1-1-1"))
        for (bad in listOf("", "1/0", "2+", "(1", "1)", "a+1", "1 2")) fails { Compute.calc(bad) }
    }
    @Test fun textAndJson() {
        assertEquals("İSTANBUL", Compute.text("upper", "istanbul", "", "")); assertEquals("a-b", Compute.text("replace", "a b", " ", "-"))
        assertEquals("482913", Compute.text("extract", "Kodun: 482913.", "(\\d{6})", "")); assertEquals("", Compute.text("extract", "yok", "\\d+", ""))
        fails { Compute.text("extract", "x", "(", "") }
        val j = """{"hava":{"gunler":[{"derece":7},{"derece":9.5}]},"ok":true}"""
        assertEquals("9.5", Compute.json(j, "hava.gunler[1].derece")); assertEquals("true", Compute.json(j, "ok"))
        fails { Compute.json(j, "hava.yok") }; fails { Compute.json("bozuk {", "a") }
        repeat(50) { assertTrue(Compute.random(3, 5).toInt() in 3..5) }
    }
    @Test fun factConstraintsAndAnyMode() {
        val s = DeviceState(tuesday, 50, charging = true, screenOn = true, vars = mapOf("mod" to "ev")) { mapOf("wifi" to "on", "foreground_app" to "a.b")[it] }
        assertTrue(Rules.allows(item("wifi", "state" to "on"), s)); assertFalse(Rules.allows(item("wifi", "state" to "off"), s))
        assertFalse("bilinmeyen durum", Rules.allows(item("music", "state" to "off"), s))
        assertTrue(Rules.allows(item("variable", "name" to "mod", "op" to "=", "value" to "ev"), s))
        assertTrue(Rules.allows(item("foreground_app", "package" to "x", "state" to "off"), s))
        assertTrue(Rules.allows(item("day_of_month", "from" to "20", "to" to "5"), s)); assertFalse(Rules.allows(item("month", "month" to "1"), s))
        val m = Macro("x", constraints = listOf(item("wifi", "state" to "on"), item("wifi", "state" to "off")))
        assertFalse(Rules.allows(m, s)); assertTrue(Rules.allows(m.copy(anyConstraint = true), s))
        assertTrue(Rules.allows(Macro("x", anyConstraint = true), s))
        assertFalse(Rules.allows(m.copy(anyConstraint = true, constraints = listOf(item("wifi", "state" to "on").copy(enabled = false), item("wifi", "state" to "off"))), s))
    }
    @Test fun newTriggers() {
        val bt = Event("bluetooth", mapOf("state" to "on", "bt_name" to "Galaxy Buds"))
        assertTrue(Rules.matches(item("bluetooth", "state" to "on", "name" to "buds"), bt)); assertTrue(Rules.matches(item("bluetooth", "state" to "on"), bt))
        assertFalse(Rules.matches(item("bluetooth", "state" to "off"), bt)); assertFalse(Rules.matches(item("bluetooth", "state" to "on", "name" to "araba"), bt))
        assertTrue(Rules.matches(item("variable", "name" to "a"), Event("variable", mapOf("var_name" to "a")))); assertFalse(Rules.matches(item("manual"), Event("manual")))
    }
    /** Katalogdaki her tetikleyici ve kısıt, kurallarda gerçekten karşılanıyor olmalı. */
    @Test fun everyCatalogPartIsHandled() {
        fun sample(d: Def) = Catalog.create(d).let { i -> i.copy(params = i.params.mapValues { (k, v) ->
            if (d.fields.first { it.key == k }.kind == FieldKind.PLACE) "41.0,29.0" else v.ifEmpty { "x" } }) }
        val scheduled = setOf("time", "interval", "manual", "monthly", "date", "sun")
        for (d in Catalog.all.filter { it.kind == Kind.TRIGGER && it.type !in scheduled }) {
            val t = sample(d)
            val up = t["op"] == "above"
            val level = t["level"].toLongOrNull() ?: 0
            val e = Event(d.type, t.params + mapOf("app_package" to "x", "bt_name" to "x", "var_name" to "x", "not_text" to "x", "sms_from" to "x", "sms_text" to "x",
                "intent_action" to "x", "shared_text" to "x", "macro_id" to "x", "previous" to "$level", "level" to "${if (up) level + 1 else level - 1}"))
            assertTrue(d.type, Rules.matches(t, e))
        }
        for (d in Catalog.all.filter { it.kind == Kind.CONSTRAINT }) {
            val c = sample(d)
            val s = DeviceState(LocalDateTime.of(2026, 1, 5, 12, 0), 50, charging = true, screenOn = true, vars = mapOf("x" to "x")) {
                when (it.substringBefore(':')) {
                    "foreground_app", "ssid", "screen_text" -> "x"; "notifications" -> "x\tx"; "location" -> "41.0,29.0"; "since_run" -> null
                    "battery_temp", "volume", "uptime" -> "99"; else -> c["state"]
                }
            }
            assertTrue(d.type, Rules.allows(c, s))
        }
    }
    @Test fun sunTimesForIstanbul() {
        val zone = java.time.ZoneId.of("Europe/Istanbul"); val ist = Place(41.0082, 28.9784)
        fun near(expected: String, actual: LocalDateTime?) = assertTrue("$expected ~ $actual", java.time.Duration.between(LocalDateTime.parse(expected), actual).abs().toMinutes() <= 5)
        near("2026-12-21T08:25", Sun.time(java.time.LocalDate.of(2026, 12, 21), ist, true, zone)); near("2026-12-21T17:38", Sun.time(java.time.LocalDate.of(2026, 12, 21), ist, false, zone))
        near("2026-06-21T05:32", Sun.time(java.time.LocalDate.of(2026, 6, 21), ist, true, zone)); near("2026-06-21T20:39", Sun.time(java.time.LocalDate.of(2026, 6, 21), ist, false, zone))
        assertNull(Sun.time(java.time.LocalDate.of(2026, 6, 21), Place(78.0, 15.0), false, zone))
        assertEquals(true, Sun.isDay(LocalDateTime.of(2026, 6, 21, 12, 0), ist, zone)); assertEquals(false, Sun.isDay(LocalDateTime.of(2026, 6, 21, 23, 0), ist, zone))
    }
    @Test fun sunMonthlyAndDateAreScheduledConsistently() {
        val items = listOf(item("sun", "event" to "set", "side" to "before", "minutes" to "30", "place" to "41.0,29.0"),
            item("monthly", "day" to "31", "time" to "09:00"), item("date", "date" to "05.01.2027", "time" to "10:15"))
        for (t in items) { val next = Rules.nextTime(listOf(t), tuesday)!!; assertTrue(t.type, next > tuesday && Rules.dueAt(t, next)); assertFalse(Rules.dueAt(t, next.plusMinutes(1))) }
        assertEquals(LocalDateTime.of(2027, 2, 28, 9, 0), Rules.nextTime(listOf(items[1]), LocalDateTime.of(2027, 1, 31, 9, 0)))
        assertNull(Rules.nextTime(listOf(items[2]), LocalDateTime.of(2027, 1, 5, 10, 15))); assertNull(parseDate("31.02.2027"))
    }
    @Test fun placesAndZones() {
        assertNull(Place.parse("91,0")); assertNull(Place.parse("41")); assertNull(Place.parse("a,b")); assertEquals("41.00820,28.97840", Place.parse(" 41.0082, 28.9784 ").toString())
        assertEquals(349_000.0, Place(41.0082, 28.9784).distanceTo(Place(39.9334, 32.8597)), 5_000.0)
        assertEquals("on", zoneState(200.0, 200.0)); assertNull(zoneState(260.0, 200.0)); assertEquals("off", zoneState(271.0, 200.0))
    }
    @Test fun wifiNameRules() {
        fun e(state: String, ssid: String, switch: String) = Event("wifi", mapOf("state" to state, "ssid" to ssid, "switch" to switch))
        val any = item("wifi", "state" to "on"); val home = item("wifi", "state" to "on", "ssid" to "Ev")
        assertTrue(Rules.matches(any, e("on", "", "no"))); assertFalse("ağ değişimi", Rules.matches(any, e("on", "Ev", "yes")))
        assertTrue(Rules.matches(home, e("on", "ev", "yes"))); assertFalse(Rules.matches(home, e("on", "", "no")))
        fun ok(state: String, wifi: String, ssid: String?) = Rules.allows(item("wifi", "state" to state, "ssid" to "Ev"), DeviceState(tuesday, 50, true, true) { if (it == "wifi") wifi else ssid })
        assertTrue(ok("on", "on", "Ev")); assertFalse(ok("on", "on", null)); assertTrue(ok("off", "off", null)); assertTrue(ok("off", "on", "İş")); assertFalse("ad okunamadı", ok("off", "on", null))
    }
    @Test fun smsSenderMatching() {
        assertTrue(Rules.sameSender("0555 111 22 33", "+905551112233")); assertFalse(Rules.sameSender("0555 111 22 33", "+905551112234"))
        assertTrue(Rules.sameSender("banka", "BANKA")); assertTrue(Rules.sameSender("", "x")); assertFalse(Rules.sameSender("Banka1234567", "+901234567"))
    }
    @Test fun cooldownAndScreenTextConstraints() {
        val m = Macro("x", constraints = listOf(item("cooldown", "minutes" to "10")))
        fun s(since: String?) = DeviceState(tuesday, 50, true, true) { if (it == "since_run:${m.id}") since else null }
        assertTrue(Rules.allows(m, s(null))); assertFalse(Rules.allows(m, s("9"))); assertTrue(Rules.allows(m, s("10")))
        assertFalse("ekran okunamıyorsa çalışmaz", Rules.allows(item("screen_text", "text" to "a", "state" to "off"), s(null)))
    }
    @Test fun smsLimitKeepsBlocking() {
        val g = LoopGuard(limit = 2, windowMs = 1000, resetOnBlock = false)
        assertTrue(g.allow("s", 0) && g.allow("s", 1)); assertFalse(g.allow("s", 2)); assertFalse(g.allow("s", 3)); assertTrue(g.allow("s", 1002))
    }
    @Test fun powerKeyStreak() { val s = Streak(1500); assertEquals(listOf(1, 2, 3, 1), listOf(0L, 1000L, 2500L, 4100L).map(s::hit)) }
    @Test fun phoneNumbersCannotCarryOperatorCodes() {
        assertEquals("+905551112233", PhoneNumber.clean("+90 (555) 111-22 33"))
        for (bad in listOf("*#06#", "**21*555#", "tel:112", "", "12")) assertNull(bad, PhoneNumber.clean(bad))
    }
    @Test fun loopGuardStopsBurstsOnly() {
        val g = LoopGuard(limit = 3, windowMs = 1000)
        assertTrue((0L..2L).all { g.allow("a", it) }); assertFalse(g.allow("a", 3)); assertTrue(g.allow("b", 3))
        assertTrue((1..10).all { g.allow("c", it * 600L) })
    }
    @Test fun backupRoundTripIsSafe() {
        val a = Macro("A", triggers = listOf(item("manual")), actions = listOf(item("toast", "text" to "x")))
        val b = Macro("B", triggers = listOf(item("manual")), actions = listOf(item("macro_run", "macro" to a.id)))
        val (a2, b2) = Backup.decode(Backup.encode(listOf(a, b)))
        assertFalse(a2.enabled || b2.enabled); assertNotEquals(a.id, a2.id); assertEquals(a2.id, b2.actions[0]["macro"]); assertEquals("A", a2.name)
        fails { Backup.decode("[]") }; fails { Backup.decode("""{"app":"baska","version":1,"macros":[]}""") }
    }
    @Test fun templatesAreValid() { Templates.all.forEach { assertNull(it.description, Catalog.validate(it.macro)) } }
    @Test fun oldMacroFilesStillOpen() {
        val old = """{"name":"Eski","enabled":true,"triggers":[{"type":"screen","params":{"state":"on"},"enabled":true,"id":"1"}],"actions":[],"constraints":[],"id":"m"}"""
        assertEquals("Eski", Json.decodeFromString<Macro>(old).name)
    }
    @Test fun accessIsAskedOnlyWhenNeeded() {
        assertTrue(Catalog.accesses(Kind.ACTION, item("volume", "stream" to "music")).isEmpty())
        assertEquals(listOf(Access.DND), Catalog.accesses(Kind.ACTION, item("volume", "stream" to "ring")))
    }
}
