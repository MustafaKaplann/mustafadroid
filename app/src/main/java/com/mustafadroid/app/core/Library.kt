package com.mustafadroid.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Makroların dosyaya yazılıp geri okunması. */
object Backup {
    @Serializable private data class Content(val app: String, val version: Int, val macros: List<Macro>)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun encode(macros: List<Macro>): String = json.encodeToString(Content("mustafadroid", 1, macros))

    /** Gelen makrolar kapalı ve yeni kimlikle döner: hiçbiri kendiliğinden çalışmaz, var olanın üzerine yazmaz. */
    fun decode(text: String): List<Macro> {
        val c = try { json.decodeFromString<Content>(text) } catch (_: Exception) { error("Bu dosya bir mustafadroid yedeği değil") }
        if (c.app != "mustafadroid") error("Bu dosya bir mustafadroid yedeği değil")
        if (c.version > 1) error("Yedek daha yeni bir sürümden; önce uygulamayı güncelle")
        val copies = c.macros.map { it to it.duplicate(enabled = false) }
        val ids = copies.associate { (old, new) -> old.id to new.id }
        // Birbirini çağıran makrolar yeni kimlikleri göstermeli.
        return copies.map { (_, m) ->
            fun List<Item>.linked() = map { i -> i.copy(params = i.params.mapValues { (_, v) -> ids.entries.fold(v) { t, (old, new) -> t.replace(old, new) } }) }
            m.copy(triggers = m.triggers.linked(), actions = m.actions.linked(), constraints = m.constraints.linked())
        }
    }
}

class Template(val description: String, val group: String = "Temel", private val build: () -> Macro) {
    val macro: Macro get() = build()
}

/** Hazır örnekler. Düzenleyicide taslak olarak açılır, kaydedilmeden çalışmaz. */
object Templates {
    private fun part(kind: Kind, type: String, vararg p: Pair<String, String>): Item {
        val base = Catalog.create(Catalog.find(kind, type) ?: error("yok: $type"))
        return base.copy(params = base.params + p)
    }
    private fun t(type: String, vararg p: Pair<String, String>) = part(Kind.TRIGGER, type, *p)
    private fun a(type: String, vararg p: Pair<String, String>) = part(Kind.ACTION, type, *p)
    private fun c(type: String, vararg p: Pair<String, String>) = part(Kind.CONSTRAINT, type, *p)

    /** Karşılaştırma yerine kısıtlara bakan "Eğer". */
    private fun whenever(vararg constraints: Item) = a("if", "when" to Nested.encode(constraints.toList()))
    private fun by(trigger: String) = c("by_trigger", "trigger" to trigger)
    /** Kaynağı deneyip en yüksek ses düzeyini değişkene yazar; kaynak hiç açılmazsa "açılmadı" kalır. */
    private fun tryLine(source: String, name: String, result: String) = listOf(
        a("set_var", "name" to result, "value" to "açılmadı"),
        a("audio_record", "seconds" to "10", "source" to source, "name" to name, "level_var" to result))
    private const val CALLS = "Müzik ve arama"
    private const val DAILY = "Günlük hayat"
    private const val SAFETY = "Güvenlik"
    private const val FOCUS = "Odak ve uyku"

    val all = listOf(
        Template("Her gece 23:00'te telefonu titreşime alır.") {
            Macro("Gece titreşime al", triggers = listOf(t("time", "time" to "23:00")), actions = listOf(a("ringer", "mode" to "vibrate")))
        },
        Template("Hafta içi 07:30'da sesi yeniden açar.") {
            Macro("Sabah sesi aç", triggers = listOf(t("time", "time" to "07:30", "days" to "12345")), actions = listOf(a("ringer", "mode" to "normal")))
        },
        Template("Şarjdayken pil %80'i geçince haber verir.") {
            Macro("Şarj yeter", triggers = listOf(t("battery", "op" to "above", "level" to "80")), constraints = listOf(c("charging")),
                actions = listOf(a("notify", "title" to "Şarjdan çıkarabilirsin", "text" to "Pil %{battery}"), a("sound")))
        },
        Template("Pil %20'nin altına düşünce sesli uyarır.") {
            Macro("Pil azaldı", triggers = listOf(t("battery")), actions = listOf(a("speak", "text" to "Pil yüzde {battery}. Şarja tak.")))
        },
        Template("Telefonu ters koyunca sessize alır.") {
            Macro("Ters çevirince sessiz", triggers = listOf(t("flip", "state" to "down")), actions = listOf(a("ringer", "mode" to "silent"), a("vibrate", "ms" to "150")))
        },
        Template("Telefonu sallayınca feneri açar, yeniden sallayınca kapatır.") {
            Macro("Sallayınca fener", triggers = listOf(t("shake")), actions = listOf(a("flashlight", "state" to "toggle")))
        },
        Template("Bluetooth cihazı bağlanınca medya sesini %50 yapar.") {
            Macro("Kulaklık sesi", triggers = listOf(t("bluetooth")), actions = listOf(a("wait", "seconds" to "3"), a("volume", "level" to "50")))
        },
        Template("Kulaklık takılıyken gelen bildirimleri sesli okur.") {
            Macro("Bildirimi kulağıma oku", triggers = listOf(t("notification")), constraints = listOf(c("headphones")),
                actions = listOf(a("speak", "text" to "{app_name}. {not_title}. {not_text}")))
        },
        Template("Kısayola basınca not ister ve \"notlar\" değişkenine ekler.") {
            Macro("Hızlı not", triggers = listOf(t("manual")), actions = listOf(
                a("input", "text" to "Notun ne?", "var" to "not"),
                a("if", "left" to "{v=not}", "op" to "!=", "right" to ""),
                a("set_var", "name" to "notlar", "value" to "{v=notlar}\n{date} {time}  {v=not}"),
                a("toast", "text" to "Not eklendi"),
                a("endif")))
        },

        Template("Ekran kilitliyken müziği değiştirir: sağ üst kenardan içeri kaydırınca sonraki, sol üst kenardan içeri kaydırınca önceki şarkı.", CALLS) {
            Macro("Kilit ekranında şarkı değiştir", triggers = listOf("right", "left").map { t("swipe", "edge" to it, "lock" to "on") }, constraints = listOf(c("music")), actions = listOf(
                a("if", "left" to "{edge}", "op" to "=", "right" to "right"),
                a("media", "key" to "next"),
                a("else"),
                a("media", "key" to "previous"),
                a("endif"),
                a("vibrate", "ms" to "60")))
        },
        Template("Önce bunu dene: bir görüşmenin ilk 40 saniyesinde dört ses kaynağını onar saniye kaydeder, sonra hangisinde ses olduğunu bildirir. Karşı tarafa söyleyerek yap.", CALLS) {
            Macro("Arama kaydı denemesi", triggers = listOf(t("call", "state" to "active")), actions = listOf(a("wait", "seconds" to "2")) +
                tryLine("voice", "Deneme 1 sesli komut", "kayit_1") + tryLine("mic", "Deneme 2 mikrofon", "kayit_2") +
                tryLine("comm", "Deneme 3 internet görüşmesi", "kayit_3") + tryLine("line", "Deneme 4 telefon hattı", "kayit_4") +
                a("notify", "title" to "Arama kaydı denemesi bitti", "text" to "Ses düzeyi (0 = sessiz). Sesli komut: {v=kayit_1}, mikrofon: {v=kayit_2}, internet görüşmesi: {v=kayit_3}, telefon hattı: {v=kayit_4}. Dosyalar Müzik/mustafadroid içinde."))
        },
        Template("Görüşme başlayınca kaydeder, bitince durur. Karşı tarafın duyulup duyulmadığı telefona bağlı; hoparlör açıkken daha iyi duyulur. Kaydettiğini karşı tarafa söyle.", CALLS) {
            Macro("Görüşmeyi kaydet", triggers = listOf(t("call", "state" to "active")), actions = listOf(
                a("toast", "text" to "Görüşme kaydediliyor. Karşı tarafa söylemeyi unutma"),
                a("audio_record", "seconds" to "10800", "until" to "call", "source" to "voice", "name" to "Arama", "var" to "son_arama_kaydi", "level_var" to "son_arama_sesi"),
                a("if", "left" to "{v=son_arama_sesi}", "op" to "=", "right" to "0"),
                a("notify", "title" to "Görüşme kaydı sessiz çıktı", "text" to "Android mikrofonu vermedi. Eylemdeki ses kaynağını değiştirip yeniden dene."),
                a("else"),
                a("notify", "title" to "Görüşme kaydedildi", "text" to "Müzik/mustafadroid klasöründe"),
                a("endif")))
        },

        Template("SMS'le gelen doğrulama kodunu bulup panoya kopyalar; sana yapıştırmak kalır.", DAILY) {
            Macro("Doğrulama kodunu kopyala", triggers = listOf("kod", "code", "şifre").map { t("sms", "contains" to it) }, actions = listOf(
                // Önce "kod" sözünden sonraki sayı aranır; tutar veya tarih kod sanılmasın.
                a("text", "text" to "{sms_text}", "op" to "extract", "find" to """(?i)(?:kod|code|[şŞ]ifre)\D{0,30}(\d{4,8})(?!\d)""", "var" to "kod"),
                a("if", "left" to "{v=kod}", "op" to "=", "right" to ""),
                a("text", "text" to "{sms_text}", "op" to "extract", "find" to """(?<!\d)\d{4,8}(?!\d)""", "var" to "kod"),
                a("endif"),
                a("if", "left" to "{v=kod}", "op" to "!=", "right" to ""),
                a("clipboard", "text" to "{v=kod}"),
                a("toast", "text" to "Kod kopyalandı: {v=kod}"),
                a("endif"),
                a("del_var", "name" to "kod")))
        },
        Template("Arabanın Bluetooth'u kopunca yerini kaydeder. Elle çalıştırınca oraya yürüyüş yolunu açar. Bluetooth adına arabanınkini yaz.", DAILY) {
            Macro("Arabam nerede?", triggers = listOf(t("bluetooth", "state" to "off", "name" to "Araba"), t("manual")), actions = listOf(
                whenever(by("bluetooth")),
                a("get_location", "var" to "araba_yeri"),
                a("set_var", "name" to "araba_saati", "value" to "{date} {time}"),
                a("notify", "title" to "Arabanın yeri kaydedildi", "text" to "{v=araba_saati}"),
                a("elseif", "left" to "{v=araba_yeri}", "op" to "=", "right" to ""),
                a("toast", "text" to "Henüz kayıtlı yer yok"),
                a("else"),
                a("toast", "text" to "Park zamanı: {v=araba_saati}"),
                a("open_url", "url" to "https://www.google.com/maps/dir/?api=1&travelmode=walking&destination={v=araba_yeri}"),
                a("endif")))
        },
        Template("Cevapsız kalan veya reddettiğin aramadan sonra sorar; dokunduğun mesajı arayana SMS atar.", DAILY) {
            Macro("Arayana kısa mesaj", triggers = listOf(t("call", "state" to "missed")), actions = listOf(
                a("if", "left" to "{call_number}", "op" to "!=", "right" to ""),
                a("notify_ask", "title" to "{call_name} {call_number}", "text" to "Kısa mesaj atayım mı?", "options" to "Birazdan ararım, Meşgulüm yazabilirsin, Hayır", "seconds" to "900", "var" to "arayana"),
                a("if", "left" to "{v=arayana}", "op" to "=", "right" to ""),
                a("elseif", "left" to "{v=arayana}", "op" to "!=", "right" to "Hayır"),
                a("send_sms", "number" to "{call_number}", "text" to "{v=arayana}"),
                a("endif"),
                a("endif")))
        },
        Template("Kararsız kalınca seçenekleri yaz, birini o seçsin.", DAILY) {
            Macro("Sen karar ver", triggers = listOf(t("manual")), actions = listOf(
                a("input", "text" to "Seçenekleri virgülle yaz. Örnek: pizza, döner, evde yemek", "var" to "secenekler"),
                a("if", "left" to "{v=secenekler}", "op" to "=", "right" to ""), a("stop"), a("endif"),
                a("list", "name" to "secenekler", "op" to "split", "value" to ","),
                a("list", "name" to "secenekler", "op" to "shuffle"),
                a("list", "name" to "secenekler", "op" to "get", "index" to "1", "var" to "karar"),
                a("vibrate", "ms" to "200"),
                a("message", "title" to "Karar verildi", "text" to "{v=karar}")))
        },
        Template("Fener 5 dakika açık kalırsa kapatır; cebinde açık unutulan fener pili bitirmez.", DAILY) {
            Macro("Unutulan feneri kapat", triggers = listOf(t("torch")), actions = listOf(
                a("wait_event", "items" to Nested.encode(listOf(t("torch", "state" to "off"))), "seconds" to "300", "var" to "fener_kapandi"),
                a("if", "left" to "{v=fener_kapandi}", "op" to "=", "right" to "hayır"),
                a("flashlight", "state" to "off"),
                a("toast", "text" to "Fener açık unutulmuştu, kapattım"),
                a("endif")))
        },

        Template("Kafede veya kütüphanede: elle çalıştırıp telefonu kilitle. Biri şarjdan çekerse kilit açılana kadar alarm çalar. Alarm sesini sona getirir.", SAFETY) {
            Macro("Şarj bekçisi", triggers = listOf(t("manual"), t("power", "state" to "off")), actions = listOf(
                whenever(by("power")),
                a("if", "left" to "{v=sarj_bekcisi}", "op" to "=", "right" to "açık"),
                a("set_var", "name" to "sarj_bekcisi", "value" to "kapalı"),
                a("volume", "stream" to "alarm", "level" to "100"),
                a("loop", "count" to "60"),
                whenever(c("locked", "state" to "off")), a("break"), a("endif"),
                a("vibrate", "ms" to "800"),
                a("sound", "sound" to "alarm", "seconds" to "5"),
                a("endloop"),
                a("endif"),
                a("elseif", "left" to "{v=sarj_bekcisi}", "op" to "=", "right" to "açık"),
                a("set_var", "name" to "sarj_bekcisi", "value" to "kapalı"),
                a("toast", "text" to "Şarj bekçisi kapandı"),
                a("elseif", "left" to "{charging}", "op" to "=", "right" to "evet"),
                a("set_var", "name" to "sarj_bekcisi", "value" to "açık"),
                a("toast", "text" to "Şarj bekçisi açık. Telefonu kilitle"),
                a("else"),
                a("toast", "text" to "Önce telefonu şarja tak"),
                a("endif")))
        },
        Template("Sessizdeki telefonu buldurur: başka telefondan gizli sözü SMS at, alarm çalar ve fener yanıp söner. Sözü kendine göre değiştir.", SAFETY) {
            Macro("Telefonumu bul", triggers = listOf(t("sms", "contains" to "telefonum nerede")), actions = listOf(
                a("volume", "stream" to "alarm", "level" to "100"),
                a("loop", "count" to "12"),
                a("flashlight", "state" to "on"),
                a("sound", "sound" to "alarm", "seconds" to "5"),
                a("flashlight", "state" to "off"),
                whenever(c("locked", "state" to "off")), a("break"), a("endif"),
                a("wait", "seconds" to "1"),
                a("endloop")))
        },

        Template("Elle başlat: 25 dakika Rahatsız Etmeyin, sonra 5 dakika mola haberi. Yeniden çalıştırırsan iptal eder.", FOCUS) {
            Macro("Odak 25 + 5", triggers = listOf(t("manual"), t("stopwatch", "name" to "odak", "level" to "1500"), t("stopwatch", "name" to "odak", "level" to "1800")), actions = listOf(
                whenever(by("stopwatch"), c("stopwatch", "name" to "odak", "op" to "above", "level" to "1700")),
                a("stopwatch", "name" to "odak", "op" to "reset"),
                a("notify", "title" to "Mola bitti", "text" to "Yeni tur için makroyu yeniden çalıştır"),
                a("sound"),
                whenever(by("stopwatch")).copy(type = "elseif"),
                a("dnd", "mode" to "off"),
                a("notify", "title" to "25 dakika doldu", "text" to "5 dakika mola ver"),
                a("sound"),
                whenever(c("stopwatch", "name" to "odak", "op" to "above", "level" to "0")).copy(type = "elseif"),
                a("stopwatch", "name" to "odak", "op" to "reset"),
                a("dnd", "mode" to "off"),
                a("toast", "text" to "Odak iptal edildi"),
                a("else"),
                a("dnd", "mode" to "priority"),
                a("stopwatch", "name" to "odak", "op" to "restart"),
                a("toast", "text" to "25 dakika başladı. Kolay gelsin"),
                a("endif")))
        },
        Template("Instagram'da günde toplam 30 dakikayı doldurunca uyarır, sonra her açışında hatırlatır. Üç yerde uygulamayı veya süreyi değiştirebilirsin.", FOCUS) {
            val limit = "1800"; val app = "package" to "com.instagram.android"; val watch = "name" to "günlük süre"
            Macro("Günlük uygulama süresi", triggers = listOf(t("app_opened", app), t("app_closed", app), t("screen", "state" to "off"), t("time", "time" to "00:00"), t("stopwatch", watch, "level" to limit)), actions = listOf(
                whenever(by("app_opened")),
                a("stopwatch", watch, "op" to "start"),
                whenever(c("stopwatch", watch, "op" to "above", "level" to limit)),
                a("overlay_text", "text" to "Bugünkü süren dolmuştu", "seconds" to "8", "side" to "center"),
                a("endif"),
                whenever(by("stopwatch")).copy(type = "elseif"),
                a("vibrate", "ms" to "600"),
                a("overlay_text", "text" to "Bugünlük süren doldu", "seconds" to "15", "side" to "center"),
                whenever(by("time")).copy(type = "elseif"),
                a("stopwatch", watch, "op" to "reset"),
                a("else"),
                a("stopwatch", watch, "op" to "stop"),
                a("endif")))
        },
        Template("Müzikle uyuyanlar için: süreyi seç, dolunca sesi yavaşça kısıp müziği durdurur ve sesi eski hâline getirir.", FOCUS) {
            Macro("Uyku zamanlayıcısı", triggers = listOf(t("manual")), actions = listOf(
                a("choose", "text" to "Müzik kaç dakika sonra dursun?", "options" to "15, 30, 45, 60", "var" to "uyku"),
                a("if", "left" to "{v=uyku}", "op" to "=", "right" to ""), a("stop"), a("endif"),
                a("toast", "text" to "{v=uyku} dakika sonra duracak"),
                a("calc", "expr" to "{v=uyku} * 60", "var" to "uyku"),
                a("wait", "seconds" to "{v=uyku}"),
                a("set_var", "name" to "uyku_sesi", "value" to "{volume}"),
                a("loop", "count" to "8"),
                a("volume_step", "dir" to "down"),
                a("wait", "seconds" to "4"),
                a("endloop"),
                a("media", "key" to "pause"),
                a("wait", "seconds" to "2"),
                a("volume", "level" to "{v=uyku_sesi}")))
        },
    )
}
