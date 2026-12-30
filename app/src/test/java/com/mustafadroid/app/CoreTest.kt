package com.mustafadroid.app

import com.mustafadroid.app.core.*
import com.mustafadroid.ortak.WatchLink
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
        override suspend fun perform(action: Item): Map<String, String> {
            if (fail && action.type == "vibrate") error("bozuk"); done += action["text"].ifEmpty { action.type }
            return if (action.type == "wait_event") mapOf("gelen" to "olay") else emptyMap()
        }
        override fun values() = mapOf("battery" to "15")
        override fun getVars() = v
        override fun setVar(name: String, value: String) { v[name] = value }
        override fun removeVar(name: String) { v.remove(name) }
        override fun log(message: String) { logs += message }
        override fun allows(constraints: List<Item>) = constraints.all { it["state"] == "on" }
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
            when (d.fields.first { it.key == k }.kind) { FieldKind.PLACE -> "41.0,29.0"; FieldKind.ITEMS -> Nested.encode(listOf(item("charging", "state" to "on"))); else -> v.ifEmpty { "x" } } }) }
        val scheduled = setOf("time", "interval", "manual", "monthly", "date", "sun", "calendar", "note")
        for (d in Catalog.all.filter { it.kind == Kind.TRIGGER && it.type !in scheduled }) {
            val t = sample(d)
            val up = t["op"] != "below"
            val level = t["level"].toLongOrNull() ?: 0
            val e = Event(d.type, t.params + mapOf("app_package" to "x", "bt_name" to "x", "var_name" to "x", "not_text" to "x", "sms_from" to "x", "sms_text" to "x",
                "voice_text" to "x", "webhook_topic" to "x", "webhook_server" to "https://ntfy.sh", "webhook_text" to "x", "intent_action" to "x", "shared_text" to "x", "macro_id" to "x", "group_id" to t.id, "item_id" to t.id, "mode" to "x", "sms_to" to "x", "sms_port" to "x", "call_name" to "x", "setting_value" to "x", "clicked_text" to "x", "button" to "x", "file_name" to "x", "clip_text" to "x", "item_ids" to t.id, "previous" to "$level", "level" to if (d.type == "stopwatch") "$level" else "${if (up) level + 1 else level - 1}"))
            assertTrue(d.type, Rules.matches(t, e))
        }
        for (d in Catalog.all.filter { it.kind == Kind.CONSTRAINT }) {
            val c = sample(d)
            val s = DeviceState(LocalDateTime.of(2026, 1, 5, 12, 0), 50, charging = true, screenOn = true, vars = mapOf("x" to "x"), event = Event("time", mapOf("trigger_type" to "x")), fill = { "x" }, fact = {
                when (it.substringBefore(':')) {
                    "foreground_app", "ssid", "screen_text", "mode", "ip", "setting", "clipboard" -> "x"; "sensor", "brightness", "data_used" -> "99999"; "notifications", "calendar" -> "x\tx"; "location" -> "41.0,29.0"; "since_run" -> null
                    "battery_temp", "volume", "uptime", "stopwatch" -> "99"; else -> c["state"]
                }
            })
            assertTrue(d.type, Rules.allows(c, s))
        }
    }
    @Test fun forEachWalksListsDictsAndLines() {
        fun walk(list: String) = run(item("foreach", "list" to list, "item" to "x", "key" to "k"), item("toast", "text" to "{v=k}:{v=x}"), item("endloop"), item("toast", "text" to "son")).done
        assertEquals(listOf("1:a", "2:b", "son"), walk("""["a","b"]""")); assertEquals(listOf("ad:Ali", "son"), walk("""{"ad":"Ali"}"""))
        assertEquals(listOf("1:bir", "2:iki", "son"), walk("bir\n\niki")); assertEquals(listOf("son"), walk("")); assertEquals(listOf("son"), walk("[]"))
        val h = run(item("foreach", "list" to "[1,2,3,4]", "item" to "x"), item("if", "left" to "{v=x}", "op" to "=", "right" to "2"), item("continue"), item("endif"),
            item("if", "left" to "{v=x}", "op" to "=", "right" to "4"), item("break"), item("endif"), item("toast", "text" to "{v=x}"), item("endloop"))
        assertEquals(listOf("1", "3"), h.done)
    }
    @Test fun watchMessagesSurviveTheTrip() {
        val m = WatchLink.Message("speak", "Çay hazır \"şimdi\"\n🙂", 3, listOf("ışık", "müzik")); val out = java.io.ByteArrayOutputStream()
        WatchLink.write(out, m); WatchLink.write(out, WatchLink.Message("ok"))
        val input = out.toByteArray().inputStream(); assertEquals(m, WatchLink.read(input)); assertEquals("ok", WatchLink.read(input).what)
        // Bozuk uzunluk bellek ayırtmamalı; yarım kalan ileti hata vermeli.
        for (bad in listOf(byteArrayOf(127, 0, 0, 0), byteArrayOf(-1, 0, 0, 0), byteArrayOf(0, 0, 0, 9, 123), byteArrayOf())) assertTrue(runCatching { WatchLink.read(bad.inputStream()) }.isFailure)
        assertTrue(runCatching { WatchLink.write(out, WatchLink.Message("x", "a".repeat(70_000))) }.isFailure)
    }
    @Test fun gotoAndLabels() {
        val h = run(item("label", "name" to "bas"), item("calc", "expr" to "{v=n}0/10+1", "var" to "n"), item("if", "left" to "{v=n}", "op" to "<", "right" to "3"), item("goto", "name" to "bas"), item("endif"), item("toast", "text" to "{v=n}"),
            host = FakeHost().apply { v["n"] = "0" })
        assertEquals(listOf("3"), h.done)
        assertNotNull(Blocks.parse(listOf(item("goto", "name" to "yok"))).error)
        assertNotNull("tekrarın içine atlanamaz", Blocks.parse(listOf(item("goto", "name" to "a"), item("loop"), item("label", "name" to "a"), item("endloop"))).error)
        assertNotNull(Blocks.parse(listOf(item("label", "name" to "a"), item("label", "name" to "a"))).error)
    }
    @Test fun disabledGroupIsSkippedWhole() {
        val inner = arrayOf(item("toast", "text" to "a"), item("group"), item("toast", "text" to "b"), item("endgroup"), item("toast", "text" to "c"), item("endgroup"), item("toast", "text" to "d"))
        assertEquals(listOf("a", "b", "c", "d"), run(item("group"), *inner).done); assertEquals(listOf("d"), run(item("group").copy(enabled = false), *inner).done)
        assertNotNull(Blocks.parse(listOf(item("group"))).error); assertNotNull(Blocks.parse(listOf(item("group"), item("endif"))).error)
    }
    @Test fun returnGivesValueAndWaitedDataIsUsable() {
        assertEquals("15!", runBlocking { Runner.run(listOf(item("return", "value" to "{battery}!"), item("toast")), Event("test"), FakeHost()) })
        assertEquals(listOf("wait_event", "olay"), run(item("wait_event"), item("toast", "text" to "{gelen}")).done)
    }
    @Test fun nestedItemsAreNotFilledFromOutside() {
        val nested = Nested.encode(listOf(item("compare", "left" to "{battery}", "state" to "on")))
        assertEquals(listOf("evet"), run(item("if", "left" to "1", "op" to "=", "right" to "2", "when" to nested), item("toast", "text" to "evet"), item("endif")).done)
        assertEquals("{battery}", Nested.decode(nested)[0]["left"]); assertTrue(Nested.decode("bozuk").isEmpty())
    }
    @Test fun listsAndDicts() {
        fun l(op: String, t: String, v: String = "", i: String = "") = Lists.list(op, t, v, i).let { it.changed ?: it.value }
        assertEquals("""["a"]""", l("add", "", "a")); assertEquals("""["x","a"]""", l("add", """["a"]""", "x", "1")); assertEquals("""["2","10"]""", l("sort", """["10","2"]"""))
        assertEquals("b", l("get", """["a","b"]""", i = "2")); assertEquals("0", l("find", """["a"]""", "z")); assertEquals("a-b", l("join", """["a","b"]""", "-"))
        assertEquals("""["a","b"]""", l("split", "a, b", ",")); assertEquals("""["b"]""", l("remove", """["a","b"]""", i = "1"))
        for (i in listOf("0", "3", "", "x")) assertThrows(IllegalStateException::class.java) { l("get", """["a","b"]""", i = i) }
        assertThrows(IllegalStateException::class.java) { l("add", "düz metin", "a") }
        val d = Lists.dict("set", "", "ad", "Ali \"x\"").changed!!
        assertEquals("Ali \"x\"", Lists.dict("get", d, "ad", "").value); assertEquals("hayır", Lists.dict("has", d, "yok", "").value); assertEquals("""["ad"]""", Lists.dict("keys", d, "", "").value)
        val h = run(item("list", "name" to "l", "op" to "add", "value" to "{battery}"), item("list", "name" to "l", "op" to "count", "var" to "n")); assertEquals(mapOf("l" to """["15"]""", "n" to "1"), h.v)
    }
    @Test fun encryption() {
        val a = Secrets.apply("encrypt", "gizli çay", "parola"); assertNotEquals(a, Secrets.apply("encrypt", "gizli çay", "parola"))
        assertEquals("gizli çay", Secrets.apply("decrypt", a, "parola"))
        for ((t, p) in listOf(a to "yanlış", "AAAA" to "parola", "%%" to "parola", a to "")) assertThrows(IllegalStateException::class.java) { Secrets.apply("decrypt", t, p) }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Secrets.apply("sha256", "abc", ""))
    }
    @Test fun triggerGroupNeedsAllWithinWindow() {
        val a = item("shake"); val b = item("widget"); val g = GroupTracker()
        fun group(ordered: String) = item("trigger_group", "items" to Nested.encode(listOf(a, b)), "seconds" to "10", "ordered" to ordered)
        val any = group("no"); assertFalse(g.hit(any, b, 0)); assertTrue(g.hit(any, a, 9_000)); assertFalse("sayım sıfırlanmalı", g.hit(any, b, 9_100)); assertFalse("süre doldu", g.hit(any, a, 30_000))
        val ordered = group("yes"); assertFalse(g.hit(ordered, b, 0)); assertFalse(g.hit(ordered, a, 1)); assertTrue(g.hit(ordered, b, 2))
        assertEquals(listOf("shake", "widget"), any.withChildren().map { it.type })
    }
    @Test fun stopwatchCounts() {
        val w = Stopwatch().start(1_000); assertEquals(5_000, w.elapsed(6_000)); assertEquals(61_000L, w.reaches(60, 6_000)); assertNull(w.reaches(5, 6_000))
        val s = w.stop(6_000); assertEquals(5_000, s.elapsed(99_000)); assertNull(s.reaches(60, 99_000)); assertEquals(155_000L, s.start(100_000).reaches(60, 100_000)); assertEquals(s, Stopwatch.parse(s.toString())); assertEquals(Stopwatch(), Stopwatch.parse("x"))
    }
    @Test fun calendarMoments() {
        val e = CalendarEvent("Diş randevusu", tuesday, tuesday.plusHours(1), "Kişisel")
        assertEquals(tuesday.minusMinutes(10), e.moment(item("calendar", "state" to "on", "minutes" to "10", "contains" to "randevu"))); assertEquals(tuesday.plusHours(1), e.moment(item("calendar", "state" to "off")))
        assertNull(e.moment(item("calendar", "contains" to "toplantı"))); assertNull(e.moment(item("calendar", "calendar" to "Okul")))
    }
    @Test fun constraintGroupsAndNotes() {
        val s = DeviceState(tuesday, 50, charging = true, screenOn = false)
        val yes = item("charging", "state" to "on"); val no = item("charging", "state" to "off")
        fun g(mode: String, vararg i: Item) = Rules.allows(item("group", "mode" to mode, "items" to Nested.encode(i.toList())), s)
        assertTrue(g("any", yes, no)); assertFalse(g("all", yes, no)); assertFalse(g("none", yes, no)); assertTrue(g("none", no)); assertFalse("boş grup serbest bırakmaz", g("all"))
        assertFalse("not, biri yeter kipinde sayılmaz", Rules.allows(Macro("x", constraints = listOf(item("note"), no), anyConstraint = true), s)); assertTrue(Rules.allows(Macro("x", constraints = listOf(item("note"))), s))
    }
    @Test fun nestedPartsAreValidatedAndCounted() {
        val bad = Nested.encode(listOf(item("time", "time" to "99:99", "days" to "1"))); val def = Catalog.find(Kind.TRIGGER, "trigger_group")!!
        assertNotNull(Catalog.validate(def, mapOf("items" to bad, "seconds" to "5", "ordered" to "no"))); assertNotNull(Catalog.validate(def, mapOf("items" to "", "seconds" to "5", "ordered" to "no")))
        assertEquals(listOf(Access.BLUETOOTH), Catalog.accesses(Kind.ACTION, item("wait_event", "items" to Nested.encode(listOf(item("bluetooth", "state" to "on"))))))
    }
    @Test fun backupRelinksNestedMacros() {
        val target = Macro("hedef", triggers = listOf(item("manual")), actions = listOf(item("home")))
        val m = Macro("a", triggers = listOf(item("trigger_group", "items" to Nested.encode(listOf(item("macro_finished", "macro" to target.id))))), actions = listOf(item("macro_run", "macro" to target.id)))
        val (t2, m2) = Backup.decode(Backup.encode(listOf(target, m)))
        assertEquals(t2.id, m2.actions[0]["macro"]); assertEquals(t2.id, Nested.decode(m2.triggers[0]["items"])[0]["macro"])
    }
    @Test fun activityNeedsTwoSameGuesses() {
        assertEquals("walking", ActivityGuess.classify(90, null)); assertEquals("running", ActivityGuess.classify(160, 3.0)); assertEquals("vehicle", ActivityGuess.classify(0, 12.0)); assertEquals("still", ActivityGuess.classify(0, null))
        val g = ActivityGuess(); assertNull(g.update(0, null)); assertNull("ilk durum olay değil", g.update(0, null)); assertNull(g.update(100, null)); assertEquals("walking", g.update(100, null)); assertNull(g.update(100, null))
        assertNull(g.update(0, null)); assertNull("tek ölçüm yetmez", g.update(100, null))
    }
    @Test fun sleepStartsOnlyInsideWindow() {
        val t = item("sleep", "minutes" to "45", "from" to "22:00", "to" to "08:00"); val day = tuesday.toLocalDate()
        assertEquals(day.atTime(23, 45), sleepMoment(day.atTime(23, 0), t)); assertEquals(day.atTime(22, 0), sleepMoment(day.atTime(20, 0), t))
        assertEquals(day.atTime(1, 45), sleepMoment(day.atTime(1, 0), t)); assertEquals(day.atTime(22, 0), sleepMoment(day.atTime(7, 30), t)); assertNull(sleepMoment(day.atTime(1, 0), item("sleep")))
    }
    @Test fun weatherAnswerIsRead() {
        val w = Weather.parse("""{"current":{"temperature_2m":-3.4,"relative_humidity_2m":81,"precipitation":0.2,"weather_code":95,"wind_speed_10m":14.6}}""")
        assertEquals("storm", w.state); assertTrue(w.holds(item("weather", "what" to "rain"))); assertTrue(w.holds(item("weather", "what" to "below", "level" to "0"))); assertFalse(w.holds(item("weather", "what" to "snow")))
        assertEquals("fırtınalı", Compute.json(w.json(), "durum")); assertThrows(IllegalStateException::class.java) { Weather.parse("<html>") }
        assertTrue("konum yuvarlanmalı", "latitude=41.01&longitude=28.98" in Weather.url(Place(41.00821, 28.97843)))
    }
    @Test fun callerFilter() {
        fun call(from: String, number: String, name: String = "") = Rules.matches(item("call", "state" to "ringing", "from" to from), Event("call", mapOf("state" to "ringing", "call_number" to number, "call_name" to name)))
        assertTrue(call("", "")); assertTrue(call("0555 111 22 33", "+905551112233")); assertTrue(call("ayşe", "+905551112233", "Ayşe Teyze")); assertFalse(call("0555 111 22 33", "")); assertFalse(call("Ali", "+905551112233", "Ayşe"))
    }
    @Test fun optionalFieldAsksItsAccess() {
        assertEquals(listOf(Access.PHONE_STATE), Catalog.accesses(Kind.TRIGGER, item("call", "state" to "ringing"))); assertEquals(setOf(Access.PHONE_STATE, Access.CALL_LOG), Catalog.accesses(Kind.TRIGGER, item("call", "from" to "Ali")).toSet())
    }
    @Test fun qrCodeShape() {
        // cikti: build/qr klasörü; ayrıca gerçek bir okuyucuyla (OpenCV) denenir.
        val dir = java.io.File("build/qr").apply { mkdirs() }
        for ((i, t) in listOf("https://example.com", "Çay demlendi, gel İğdır şöyle böyle", "x".repeat(200), "Uzun metin 1234567890 ".repeat(40), "a").withIndex()) {
            val q = QrCode.encode(t); assertEquals(1, q.size % 4); assertTrue(q.all { it.size == q.size })
            assertTrue(q[0][0] && !q[1][1] && q[3][3] && q[q.size - 8][8]); java.io.File(dir, "$i.txt").writeText(t + "\n" + q.joinToString("\n") { r -> r.joinToString("") { if (it) "1" else "0" } })
        }
        assertEquals(21, QrCode.encode("a").size); assertThrows(IllegalStateException::class.java) { QrCode.encode("x".repeat(3000)) }
    }
    @Test fun imageIsFoundOnScreen() {
        val w = 300; val h = 200; val rnd = java.util.Random(1); val screen = IntArray(w * h) { rnd.nextInt(0xFFFFFF) }
        val iw = 40; val ih = 30; val img = IntArray(iw * ih) { screen[(it / iw + 90) * w + it % iw + 120] }
        assertEquals(140 to 105, ImageFind.find(screen, w, h, img, iw, ih, 20))
        assertEquals("küçük renk farkı kabul", 140 to 105, ImageFind.find(screen, w, h, IntArray(img.size) { val c = img[it]; val b = c and 255; (c and 0xFFFF00) or if (b > 10) b - 10 else b }, iw, ih, 20))
        assertNull(ImageFind.find(screen, w, h, IntArray(iw * ih) { rnd.nextInt(0xFFFFFF) }, iw, ih, 20)); assertNull(ImageFind.find(screen, w, h, IntArray(400 * 10), 400, 10, 20))
    }
    @Test fun sceneButtonsMatch() {
        fun m(text: String, what: String, e: String, button: String) = Rules.matches(item("scene", "name" to "Kumanda", "what" to what, "text" to text), Event("scene", mapOf("name" to "Kumanda", "what" to e, "button" to button)))
        assertTrue(m("", "button", "button", "Aç")); assertTrue(m("Aç", "button", "button", "Aç")); assertFalse(m("Kapat", "button", "button", "Aç")); assertFalse(m("", "on", "off", "")); assertTrue(m("Aç", "off", "off", ""))
        assertNotNull(Catalog.validate(Catalog.find(Kind.ACTION, "scene_show")!!, mapOf("name" to "a", "mode" to "window", "wait" to "no", "items" to Nested.encode(listOf(item("toast", "text" to "x"))))))
    }
    @Test fun helperAcceptsOnlySignedCommands() {
        val key = Helper.newKey(); val seen = java.util.Collections.synchronizedList(ArrayList<String>())
        val socket = Helper.loopback(0); val port = socket.localPort
        Thread { Helper.serve(socket, key) { c, s -> seen += "$c/$s"; if (c == "bozuk") error("olmadı") else Helper.Reply(0, "çıktı: $c") } }.apply { isDaemon = true }.start()
        socket.use {
            assertEquals("çıktı: günaydın", Helper.call(key, "günaydın", 7, port).text)
            Helper.call(key, "bozuk", 7, port).let { r -> assertEquals(1, r.code); assertEquals("olmadı", r.text) }
            assertThrows(IllegalStateException::class.java) { Helper.call(Helper.newKey(), "gizli", 7, port) }
            assertEquals(listOf("günaydın/7", "bozuk/7"), seen.toList())
        }
        assertThrows(IllegalStateException::class.java) { Helper.call(key, "x", 1, port) }
        // Anahtarı bilmeyen sahte bir yardımcının yanıtı kabul edilmez.
        val fake = Helper.loopback(0)
        Thread { Helper.serve(fake, Helper.newKey()) { _, _ -> Helper.Reply(0, "sahte") } }.apply { isDaemon = true }.start()
        fake.use { f -> assertThrows(IllegalStateException::class.java) { Helper.call(key, "x", 1, f.localPort) } }
        assertEquals("com.a.b", Helper.pkg(" com.a.b ")); for (p in listOf("a", "com.a; reboot", "com.a\nls", "com.\$(x)")) assertThrows(IllegalStateException::class.java) { Helper.pkg(p) }
    }
    @Test fun httpRequestIsParsed() {
        fun read(s: String) = HttpRequest.read(s.toByteArray().inputStream())
        val r = read("POST /i%C5%9F%C4%B1k?key=abc&oda=mutfak+1 HTTP/1.1\r\nX-Key: k\r\nContent-Length: 4\r\n\r\nçay")!!
        assertEquals("POST", r.method); assertTrue(HttpRequest.samePath("Işık", r.path) || HttpRequest.samePath("ışık", r.path)); assertEquals("mutfak 1", r.query["oda"]); assertEquals("k", r.headers["x-key"]); assertEquals("çay", r.body)
        for (bad in listOf("", "GET", "GET / HTTP/1.1\r\nContent-Length: -5\r\n\r\n", "GET / HTTP/1.1\r\nContent-Length: 9999999\r\n\r\n", "GET / HTTP/1.1\r\nContent-Length: 10\r\n\r\nkısa", "x".repeat(9000))) assertNull(read(bad))
        assertTrue(HttpRequest.sameKey("abc", "abc")); assertFalse(HttpRequest.sameKey("", "")); assertFalse(HttpRequest.sameKey("abc", "abd"))
        fun local(a: String) = HttpRequest.isLocal(java.net.InetAddress.getByName(a))
        assertTrue(local("192.168.1.5")); assertTrue(local("10.0.0.1")); assertTrue(local("fd00::1")); assertFalse(local("8.8.8.8")); assertFalse(local("2001:4860::1"))
        val def = Catalog.find(Kind.TRIGGER, "http_request")!!; val ok = mapOf("path" to "a", "key" to "12345678", "port" to "8765")
        assertNull(Catalog.validate(def, ok)); assertNotNull(Catalog.validate(def, ok + ("key" to "123")))
    }
    @Test fun folderChangesAndSwitchStates() {
        assertEquals(setOf("c" to "added", "b" to "changed", "a" to "removed"), fileChanges(mapOf("a" to "1", "b" to "1", "d" to "1"), mapOf("b" to "2", "c" to "1", "d" to "1")).toSet())
        assertEquals("off", switchState("Wi-Fi, Kapalı., Düğme")); assertEquals("on", switchState("Wi-Fi, Açık")); assertEquals("off", switchState("Bluetooth, Off")); assertEquals("on", switchState("Mobile data, On")); assertNull(switchState("Konum"))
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
    /** Hazır makroyu cihaz yerine geçen [facts] ile çalıştırır; yapılan eylemleri "tür:ayrıntı" olarak verir. */
    private fun template(name: String, event: Event, vars: MutableMap<String, String> = mutableMapOf(), facts: Map<String, String> = emptyMap(), answer: (Item) -> String? = { null }): List<String> {
        val done = mutableListOf<String>()
        val host = object : Host {
            override suspend fun perform(action: Item): Map<String, String> {
                done += action.type + ":" + action["text"].ifEmpty { action["url"] }.ifEmpty { action["op"] }.ifEmpty { action["mode"] }.ifEmpty { action["level"] }
                answer(action)?.let { vars[action["var"]] = it }
                return emptyMap()
            }
            override fun values() = mapOf("charging" to (facts["charging"] ?: "hayır"), "volume" to "40", "date" to "30.12.2026", "time" to "10:00")
            override fun getVars() = vars
            override fun setVar(name: String, value: String) { vars[name] = value }
            override fun removeVar(name: String) { vars.remove(name) }
            override fun log(message: String) = fail(message)
            override fun allows(constraints: List<Item>) = DeviceState(tuesday, 50, charging = false, screenOn = true, vars = vars, event = event, fact = { facts[it] }).let { s -> constraints.all { Rules.allows(it, s) } }
        }
        runBlocking { Runner.run(Templates.all.single { it.macro.name == name }.macro.actions.filter { it.type != "wait" }, event, host) }
        return done
    }
    private fun by(type: String, vararg p: Pair<String, String>) = Event(type, mapOf(*p) + ("trigger_type" to type))

    @Test fun codeTemplateFindsTheCode() {
        for ((sms, code) in listOf("Doğrulama kodunuz: 482913" to "482913", "482913 kodunu kimseyle paylaşma. B002" to "482913", "1250 TL ödeme için şifreniz 7788" to "7788",
            "Your code is 123456." to "123456", "Şifre: 0042" to "0042"))
            assertEquals(sms, listOf("clipboard:$code", "toast:Kod kopyalandı: $code"), template("Doğrulama kodunu kopyala", by("sms", "sms_text" to sms)))
        assertTrue(template("Doğrulama kodunu kopyala", by("sms", "sms_text" to "Kodun yakında gelecek, 0555 yerine 05551234567 ara".replace("0555 yerine ", ""))).isEmpty())
    }
    @Test fun carTemplateSavesThenOpens() {
        val vars = mutableMapOf<String, String>()
        assertEquals(listOf("toast:Henüz kayıtlı yer yok"), template("Arabam nerede?", Event("manual"), vars))
        assertEquals(listOf("get_location:", "notify:30.12.2026 10:00"), template("Arabam nerede?", by("bluetooth"), vars) { if (it.type == "get_location") "36.80000,34.60000" else null })
        assertTrue(template("Arabam nerede?", Event("manual"), vars).last().endsWith("destination=36.80000%2C34.60000"))
    }
    @Test fun callerGetsSmsOnlyWhenAsked() {
        fun sent(answer: String, number: String = "05551112233") = template("Arayana kısa mesaj", by("call", "call_number" to number, "call_name" to "Ali")) { if (it.type == "notify_ask") answer else null }.filter { it.startsWith("send_sms") }
        assertEquals(listOf("send_sms:Birazdan ararım"), sent("Birazdan ararım"))
        assertTrue(sent("Hayır").isEmpty() && sent("").isEmpty() && sent("Birazdan ararım", number = "").isEmpty())
        assertTrue(Access.CALL_LOG in Catalog.accesses(Templates.all.single { it.macro.name == "Arayana kısa mesaj" }.macro))
    }
    @Test fun chargeGuardRingsOnlyWhenArmedAndLocked() {
        val vars = mutableMapOf<String, String>(); val name = "Şarj bekçisi"
        assertTrue(template(name, by("power"), vars, mapOf("locked" to "on")).isEmpty())
        assertEquals(listOf("toast:Önce telefonu şarja tak"), template(name, Event("manual"), vars))
        template(name, Event("manual"), vars, mapOf("charging" to "evet")); assertEquals("açık", vars["sarj_bekcisi"])
        assertEquals(60, template(name, by("power"), vars.toMutableMap(), mapOf("locked" to "on")).count { it.startsWith("sound") })
        assertEquals(0, template(name, by("power"), vars, mapOf("locked" to "off")).count { it.startsWith("sound") }); assertEquals("kapalı", vars["sarj_bekcisi"])
    }
    @Test fun focusTemplateSteps() {
        fun at(e: Event, seconds: Int) = template("Odak 25 + 5", e, facts = mapOf("stopwatch:odak" to "$seconds"))
        assertEquals(listOf("dnd:priority", "stopwatch:restart"), at(Event("manual"), 0).take(2))
        assertEquals("toast:Odak iptal edildi", at(Event("manual"), 90).last())
        assertEquals(listOf("dnd:off", "notify:5 dakika mola ver"), at(by("stopwatch"), 1500).take(2))
        assertEquals("stopwatch:reset", at(by("stopwatch"), 1800).first())
    }
    @Test fun appLimitTemplateCountsOnlyInTheApp() {
        fun at(type: String, seconds: Int = 10) = template("Günlük uygulama süresi", by(type), facts = mapOf("stopwatch:günlük süre" to "$seconds"))
        assertEquals(listOf("stopwatch:start"), at("app_opened")); assertEquals(2, at("app_opened", 1900).size)
        assertEquals(listOf("stopwatch:stop"), at("app_closed")); assertEquals(listOf("stopwatch:stop"), at("screen")); assertEquals(listOf("stopwatch:reset"), at("time"))
        assertEquals("overlay_text:Bugünlük süren doldu", at("stopwatch", 1800).last())
    }
    @Test fun smallTemplates() {
        assertTrue(template("Sen karar ver", Event("manual")) { if (it.type == "input") "a, b" else null }.last() in listOf("message:a", "message:b"))
        assertEquals(1, template("Sen karar ver", Event("manual")) { if (it.type == "input") "" else null }.size)
        assertEquals("volume:40", template("Uyku zamanlayıcısı", Event("manual")) { if (it.type == "choose") "15" else null }.last())
        assertEquals(1, template("Uyku zamanlayıcısı", Event("manual")) { if (it.type == "choose") "" else null }.size)
        assertEquals(1, template("Unutulan feneri kapat", by("torch")) { if (it.type == "wait_event") "evet" else null }.size)
        assertEquals(3, template("Unutulan feneri kapat", by("torch")) { if (it.type == "wait_event") "hayır" else null }.size)
        assertEquals(1, template("Telefonumu bul", by("sms"), facts = mapOf("locked" to "off")).count { it.startsWith("sound") })
    }
    @Test fun lockScreenSongTemplate() {
        fun at(edge: String): String? { var key: String? = null; template("Kilit ekranında şarkı değiştir", Event("swipe", mapOf("edge" to edge, "part" to "top", "lock" to "on"))) { if (it.type == "media") key = it["key"]; null }; return key }
        assertEquals("next", at("right")); assertEquals("previous", at("left"))
        val m = Templates.all.single { it.macro.name == "Kilit ekranında şarkı değiştir" }.macro
        assertEquals(setOf(Access.ACCESSIBILITY), Catalog.accesses(m))
        fun hit(t: Item, lock: String) = Rules.matches(t, Event("swipe", mapOf("edge" to t["edge"], "part" to "top", "lock" to lock)))
        assertTrue(hit(m.triggers[0], "on")); assertFalse(hit(m.triggers[0], "off"))
        // Eski kayıtlarda "lock" alanı yok; onlar yalnız kilit açıkken çalışmaya devam eder.
        val old = item("swipe", "edge" to "left", "part" to "top")
        assertTrue(hit(old, "off")); assertFalse(hit(old, "on"))
    }
    @Test fun callRecordingTemplates() {
        assertEquals(4, template("Arama kaydı denemesi", by("call")).count { it.startsWith("audio_record") })
        val record = Templates.all.single { it.macro.name == "Görüşmeyi kaydet" }.macro
        assertTrue(Catalog.accesses(record).containsAll(listOf(Access.ACCESSIBILITY, Access.MICROPHONE, Access.PHONE_STATE)))
        assertFalse(Access.ACCESSIBILITY in Catalog.accesses(Kind.ACTION, item("audio_record", "seconds" to "30")))
        assertNull(Catalog.validate(Catalog.find(Kind.ACTION, "audio_record")!!, mapOf("seconds" to "30")))
    }
    @Test fun oldMacroFilesStillOpen() {
        val old = """{"name":"Eski","enabled":true,"triggers":[{"type":"screen","params":{"state":"on"},"enabled":true,"id":"1"}],"actions":[],"constraints":[],"id":"m"}"""
        assertEquals("Eski", Json.decodeFromString<Macro>(old).name)
    }
    @Test fun accessIsAskedOnlyWhenNeeded() {
        assertTrue(Catalog.accesses(Kind.ACTION, item("volume", "stream" to "music")).isEmpty())
        assertEquals(listOf(Access.DND), Catalog.accesses(Kind.ACTION, item("volume", "stream" to "ring")))
    }

    // --- 0.8.0 ---
    private fun pixels(c: Array<BooleanArray>, k: Int): Triple<IntArray, Int, Int> { val n = (c.size + 8) * k; return Triple(IntArray(n * n) { i -> val x = i % n / k - 4; val y = i / n / k - 4; if (c.getOrNull(y)?.getOrNull(x) == true) -0x1000000 else -1 }, n, n) }
    @Test fun qrCodeIsReadBack() {
        for (t in listOf("https://ornek.com/?a=1", "Ğüşiöç ıİ", "7", "x".repeat(700))) { val (p, w, h) = pixels(QrCode.encode(t), 4); assertEquals(t, QrRead.read(p, w, h)) }
        assertNull(QrRead.read(IntArray(90_000) { -1 }, 300, 300))
    }
    @Test fun damagedQrIsRepairedOrRefused() {
        val c = QrCode.encode("Bir kısmı silinmiş karekod yine de okunmalı"); val v = (c.size - 17) / 4
        for (y in 12..15) for (x in 12..15) c[y][x] = !c[y][x]
        assertEquals("Bir kısmı silinmiş karekod yine de okunmalı", QrRead.text(c, v))
        for (y in 9 until c.size) for (x in 9 until c.size) c[y][x] = true
        assertTrue(runCatching { QrRead.text(c, v) }.isFailure)
    }
    private val claude = Ai.Config("claude", "https://api.anthropic.com/", "gizli-anahtar", "m")
    @Test fun aiRequestsAndAnswers() {
        val r = Ai.ask(claude, "selam \"x\"", "QUJD")
        assertEquals("https://api.anthropic.com/v1/messages", r.url); assertEquals("gizli-anahtar", r.headers["x-api-key"]); assertFalse("gizli" in r.body); assertTrue("\"data\":\"QUJD\"" in r.body)
        val o = Ai.Config("openai", "http://192.168.1.5:11434/v1", "", "m")
        assertNull(Ai.problem(o)); assertEquals("http://192.168.1.5:11434/v1/chat/completions", Ai.ask(o, "a").url); assertTrue(Ai.ask(o, "a").headers.isEmpty())
        assertNotNull(Ai.problem(Ai.Config("openai", "http://ornek.com/v1", "k", "m"))); assertNotNull(Ai.problem(Ai.Config("claude", Ai.CLAUDE, "", "m")))
        assertEquals("ab", Ai.answer("claude", """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":""},{"type":"text","text":"a"},{"type":"text","text":"b"}]}"""))
        assertEquals("a", Ai.answer("openai", """{"choices":[{"finish_reason":"stop","message":{"content":"a"}}]}"""))
        for (bad in listOf("""{"stop_reason":"refusal","content":[]}""", """{"stop_reason":"max_tokens","content":[{"type":"text","text":"a"}]}""", "<html>", "{}")) assertTrue(bad, runCatching { Ai.answer("claude", bad) }.isFailure)
        assertFalse("gizli-anahtar" in Ai.failure(401, """{"error":{"message":"bad key gizli-anahtar"}}""", "gizli-anahtar"))
    }
    @Test fun macroDescriptionHidesSecrets() {
        val d = Ai.describe(Macro("Ev", triggers = listOf(item("http_request", "path" to "kapi", "key" to "cokgizli123"), item("webhook", "topic" to "gizlikonu1234567", "server" to "https://ntfy.sh")), actions = listOf(item("toast", "text" to "selam"))))
        assertTrue("selam" in d); assertFalse("cokgizli123" in d); assertFalse("gizlikonu1234567" in d)
    }
    private val tools = listOf(Mcp.Tool("isik", "Işığı açar", listOf("oda")))
    private fun mcp(body: String, vararg h: Pair<String, String>, method: String = "POST") = Mcp.handle(HttpRequest(method, "/mcp", emptyMap(), mapOf(*h), body), tools, "1")
    @Test fun mcpCurrentVersion() {
        val meta = """"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28"}"""
        val v = "mcp-protocol-version" to "2026-07-28"
        val list = mcp("""{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{$meta}}""", v, "mcp-method" to "tools/list")
        assertEquals(200, list.status); assertTrue("\"resultType\":\"complete\"" in list.body); assertTrue("\"required\":[\"oda\"]" in list.body)
        assertTrue("supportedVersions" in mcp("""{"id":1,"method":"server/discover","params":{$meta}}""", v, "mcp-method" to "server/discover").body)
        val call = """{"id":"a","method":"tools/call","params":{"name":"isik","arguments":{"oda":"salon","fazla":"x"},$meta}}"""
        val ok = mcp(call, v, "mcp-method" to "tools/call", "mcp-name" to "isik").call!!
        assertEquals(mapOf("oda" to "salon"), ok.args); assertTrue("\"id\":\"a\"" in ok.finish("yandı", false)); assertTrue("\"isError\":true" in ok.finish("x", true))
        val wrong = mcp(call, v, "mcp-method" to "tools/call", "mcp-name" to "baska"); assertEquals(400, wrong.status); assertTrue("-32020" in wrong.body); assertNull(wrong.call)
        assertTrue("-32022" in mcp("""{"id":1,"method":"tools/list","params":{"_meta":{"io.modelcontextprotocol/protocolVersion":"2099-01-01"}}}""", "mcp-protocol-version" to "2099-01-01", "mcp-method" to "tools/list").body)
        assertEquals(404, mcp("""{"id":1,"method":"yok","params":{$meta}}""", v, "mcp-method" to "yok").status)
    }
    @Test fun mcpOlderVersionsAndRefusals() {
        val init = mcp("""{"id":0,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
        assertTrue("\"protocolVersion\":\"2025-06-18\"" in init.body); assertFalse("resultType" in init.body)
        val note = mcp("""{"method":"notifications/initialized"}"""); assertEquals(202, note.status); assertEquals("", note.body)
        assertTrue("isik" in mcp("""{"id":1,"method":"tools/list"}""", "mcp-protocol-version" to "2025-06-18").body)
        val missing = mcp("""{"id":2,"method":"tools/call","params":{"name":"isik","arguments":{}}}"""); assertNull(missing.call); assertTrue("\"isError\":true" in missing.body)
        assertEquals(405, mcp("", method = "GET").status); assertEquals(403, mcp("{}", "origin" to "https://kotu.com").status); assertEquals(400, mcp("bozuk").status)
    }
    @Test fun webhookLinesAndTopics() {
        val m = Ntfy.parse("""{"id":"a1","time":1767000000,"event":"message","topic":"t","title":"b","message":"kapı"}""")!!
        assertEquals("kapı", m.text); assertEquals(1767000000L, m.time); assertNull(Ntfy.parse("""{"id":"x","time":1,"event":"keepalive"}""")); assertNull(Ntfy.parse("bozuk"))
        val d = Catalog.find(Kind.TRIGGER, "webhook")!!
        assertNotNull(Catalog.validate(d, mapOf("topic" to "kisa", "server" to "https://ntfy.sh"))); assertNotNull(Catalog.validate(d, mapOf("topic" to "a".repeat(20), "server" to "http://ntfy.sh")))
        assertNull(Catalog.validate(d, mapOf("topic" to "a".repeat(20), "server" to "https://ntfy.sh")))
        val t = item("webhook", "topic" to "a".repeat(20), "server" to "https://ntfy.sh/", "contains" to "KAPI")
        fun e(topic: String, text: String) = Event("webhook", mapOf("webhook_server" to "https://ntfy.sh", "webhook_topic" to topic, "webhook_text" to text))
        assertTrue(Rules.matches(t, e("a".repeat(20), "kapi aç"))); assertFalse(Rules.matches(t, e("b".repeat(20), "kapi"))); assertFalse(Rules.matches(t, e("a".repeat(20), "pencere")))
    }
    @Test fun scriptsAreNotFilledAndScreenAccessIsConditional() {
        val got = mutableListOf<Item>()
        val h = object : Host by FakeHost() { override suspend fun perform(action: Item): Map<String, String> { got += action; return emptyMap() } }
        runBlocking { Runner.run(listOf(item("javascript", "script" to "return {battery}", "input" to "{battery}")), Event("test"), h) }
        assertEquals("return {battery}", got[0]["script"]); assertEquals("15", got[0]["input"])
        assertEquals(listOf(Access.ACCESSIBILITY), Catalog.accesses(Kind.ACTION, item("qr_read"))); assertTrue(Catalog.accesses(Kind.ACTION, item("qr_read", "uri" to "content://a")).isEmpty())
    }
    @Test fun summaryShowsUnits() {
        assertEquals("50 saniye", Catalog.summary(Kind.ACTION, item("wait", "seconds" to "50")))
        assertEquals("{v=sure}", Catalog.summary(Kind.ACTION, item("wait", "seconds" to "{v=sure}")))
    }
}
