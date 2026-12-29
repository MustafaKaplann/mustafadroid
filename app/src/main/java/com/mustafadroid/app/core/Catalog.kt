package com.mustafadroid.app.core

enum class Kind(val title: String) { TRIGGER("Tetikleyiciler"), ACTION("Eylemler"), CONSTRAINT("Kısıtlar") }

enum class FieldKind { TEXT, NUMBER, TIME, DAYS, CHOICE, APP, MACRO }

/** Bir özelliğin çalışması için kullanıcının vermesi gereken erişim. */
enum class Access { NOTIFICATION_LISTENER, USAGE, WRITE_SETTINGS, OVERLAY, DND, BLUETOOTH, PHONE_STATE, CALL }

data class Field(
    val key: String,
    val label: String,
    val kind: FieldKind = FieldKind.TEXT,
    val default: String = "",
    val options: List<Pair<String, String>> = emptyList(),
    val required: Boolean = true,
    val range: LongRange = 0L..Int.MAX_VALUE.toLong(),
    /** Alan bir değişkenin adıysa sihirli metin önerilmez. */
    val isName: Boolean = false,
)

data class Def(
    val kind: Kind,
    val type: String,
    val title: String,
    val group: String,
    val fields: List<Field> = emptyList(),
    val accesses: List<Access> = emptyList(),
    val hint: String = "",
)

/** Uygulamanın bildiği bütün parçalar. Düzenleme ekranı buradan üretilir. */
object Catalog {
    private val days = Field("days", "Günler", FieldKind.DAYS, "1234567")
    private fun percent(key: String, label: String, default: String) =
        Field(key, label, FieldKind.NUMBER, default, range = 0L..100L)
    private fun number(key: String, label: String, default: String, range: LongRange) = Field(key, label, FieldKind.NUMBER, default, range = range)
    private fun state(vararg options: Pair<String, String>) = Field("state", "Durum", FieldKind.CHOICE, options.first().first, options.toList())
    private fun onOff(on: String = "Açık", off: String = "Kapalı") = state("on" to on, "off" to off)
    private fun text(key: String, label: String, required: Boolean = true, default: String = "") = Field(key, label, default = default, required = required)
    private fun variable(key: String = "var", label: String = "Sonucu şu değişkene yaz", required: Boolean = true) =
        Field(key, label, required = required, isName = true)
    private val stream = Field("stream", "Ses türü", FieldKind.CHOICE, "music", listOf("music" to "Medya", "ring" to "Zil", "notification" to "Bildirim", "alarm" to "Alarm"))
    private val ringerOptions = arrayOf("normal" to "Sesli", "vibrate" to "Titreşim", "silent" to "Sessiz")
    private val orientation = arrayOf("portrait" to "Dikey", "landscape" to "Yatay")
    private val compareOps = listOf("=" to "eşit", "!=" to "eşit değil", ">" to "büyük", "<" to "küçük", "contains" to "içeriyor")
    private val condition = listOf(
        text("left", "Değer", default = "{battery}"),
        Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", compareOps),
        text("right", "Karşılaştırılan", required = false))
    private val macro = Field("macro", "Makro", FieldKind.MACRO)

    private fun trigger(type: String, title: String, group: String, vararg f: Field, access: Access? = null, hint: String = "") =
        Def(Kind.TRIGGER, type, title, group, f.toList(), listOfNotNull(access), hint)
    private fun action(type: String, title: String, group: String, vararg f: Field, access: List<Access> = emptyList(), hint: String = "") =
        Def(Kind.ACTION, type, title, group, f.toList(), access, hint)
    private fun constraint(type: String, title: String, group: String, vararg f: Field, access: Access? = null) =
        Def(Kind.CONSTRAINT, type, title, group, f.toList(), listOfNotNull(access))

    private val overlay = listOf(Access.OVERLAY)
    private const val SENSOR_HINT = "Ekran kapalıyken telefon uyursa algılanmayabilir."

    val all: List<Def> = listOf(
        // Tetikleyiciler
        trigger("time", "Belirli saatte", "Zaman", Field("time", "Saat (SS:DD)", FieldKind.TIME, "08:00"), days),
        trigger("interval", "Düzenli aralıkla", "Zaman", number("minutes", "Kaç dakikada bir", "30", 1L..1440L)),

        trigger("battery", "Pil seviyesi", "Pil ve güç",
            Field("op", "Yön", FieldKind.CHOICE, "below", listOf("below" to "Altına düşünce", "above" to "Üstüne çıkınca")), percent("level", "Seviye (%)", "20")),
        trigger("power", "Şarj", "Pil ve güç", onOff("Şarja takılınca", "Şarjdan çıkınca")),
        trigger("battery_saver", "Pil tasarrufu", "Pil ve güç", onOff("Açılınca", "Kapanınca")),

        trigger("wifi", "Wi-Fi bağlantısı", "Bağlantı", onOff("Bağlanınca", "Kopunca")),
        trigger("internet", "İnternet bağlantısı", "Bağlantı", onOff("Gelince", "Kesilince")),
        trigger("bluetooth", "Bluetooth cihazı", "Bağlantı", onOff("Bağlanınca", "Kopunca"),
            Field("name", "Cihaz adı şunu içersin (boş: hepsi)", required = false), access = Access.BLUETOOTH),
        trigger("airplane", "Uçak modu", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("gps", "Konum servisi", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("headset", "Kablolu kulaklık", "Bağlantı", onOff("Takılınca", "Çıkarılınca")),

        trigger("boot", "Telefon açılınca", "Cihaz"),
        trigger("screen", "Ekran", "Cihaz", state("on" to "Ekran açılınca", "off" to "Ekran kapanınca", "unlocked" to "Kilit açılınca")),
        trigger("dark", "Koyu tema", "Cihaz", onOff("Açılınca", "Kapanınca")),
        trigger("orientation", "Ekran yönü", "Cihaz", state(*orientation)),
        trigger("ringer", "Zil modu değişince", "Cihaz", state(*ringerOptions)),
        trigger("dnd", "Rahatsız Etmeyin", "Cihaz", onOff("Açılınca", "Kapanınca")),
        trigger("music", "Müzik veya video sesi", "Cihaz", onOff("Başlayınca", "Durunca")),

        trigger("shake", "Telefonu sallayınca", "Hareket", hint = SENSOR_HINT),
        trigger("flip", "Telefonu çevirince", "Hareket", state("down" to "Ekran aşağı bakınca", "up" to "Ekran yukarı bakınca"), hint = SENSOR_HINT),
        trigger("proximity", "Yakınlık algılayıcısı", "Hareket", state("near" to "Bir şey yaklaşınca", "far" to "Uzaklaşınca"), hint = SENSOR_HINT),

        trigger("notification", "Bildirim gelince", "Uygulama ve arama",
            Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false),
            text("contains", "Şu metni içersin (boş: fark etmez)", required = false), access = Access.NOTIFICATION_LISTENER),
        trigger("app_opened", "Uygulama açılınca", "Uygulama ve arama", Field("package", "Uygulama", FieldKind.APP), access = Access.USAGE),
        trigger("app_closed", "Uygulamadan çıkınca", "Uygulama ve arama", Field("package", "Uygulama", FieldKind.APP), access = Access.USAGE),
        trigger("package", "Uygulama kurulunca veya silinince", "Uygulama ve arama", state("installed" to "Kurulunca", "removed" to "Silinince", "updated" to "Güncellenince")),
        trigger("call", "Telefon araması", "Uygulama ve arama",
            state("ringing" to "Çalınca", "active" to "Görüşme başlayınca", "ended" to "Görüşme bitince", "missed" to "Cevapsız kalınca"), access = Access.PHONE_STATE),

        trigger("manual", "Elle veya kısayolla", "Elle", hint = "Kendiliğinden çalışmaz. Makronun menüsünden çalıştırabilir, ana ekrana kısayol koyabilir ya da başka bir makrodan çağırabilirsin."),
        trigger("tile", "Hızlı ayar kutucuğu", "Elle", hint = "Bildirim panelini düzenleyip \"mustafadroid\" kutucuğunu eklemen gerekir."),
        trigger("variable", "Değişken değişince", "Elle", variable("name", "Değişken adı")),

        // Eylemler
        action("notify", "Bildirim göster", "Ekranda göster", text("title", "Başlık"), text("text", "Metin", required = false)),
        action("toast", "Kısa mesaj göster", "Ekranda göster", text("text", "Metin")),
        action("message", "Pencerede mesaj göster", "Ekranda göster", text("title", "Başlık", required = false), text("text", "Metin"), access = overlay),
        action("ask", "Evet / hayır sor", "Ekranda göster", text("text", "Soru"), variable("var", "Cevabı şu değişkene yaz"), access = overlay,
            hint = "Değişkene \"evet\" veya \"hayır\" yazılır. Cevap verilmezse boş kalır."),
        action("input", "Metin iste", "Ekranda göster", text("text", "Soru"), variable("var", "Cevabı şu değişkene yaz"), access = overlay),
        action("choose", "Listeden seçtir", "Ekranda göster", text("text", "Soru"), text("options", "Seçenekler (virgülle ayır)"),
            variable("var", "Seçimi şu değişkene yaz"), access = overlay),

        action("volume", "Ses seviyesi", "Ses", stream, percent("level", "Seviye (%)", "50"), access = listOf(Access.DND)),
        action("volume_step", "Sesi artır veya azalt", "Ses", stream,
            Field("dir", "Yön", FieldKind.CHOICE, "up", listOf("up" to "Artır", "down" to "Azalt")), access = listOf(Access.DND)),
        action("ringer", "Zil modu", "Ses", Field("mode", "Mod", FieldKind.CHOICE, "normal", ringerOptions.toList()), access = listOf(Access.DND)),
        action("dnd", "Rahatsız Etmeyin", "Ses", Field("mode", "Mod", FieldKind.CHOICE, "priority",
            listOf("off" to "Kapalı", "priority" to "Yalnız öncelikli", "alarms" to "Yalnız alarmlar", "none" to "Tam sessizlik")), access = listOf(Access.DND)),
        action("media", "Müzik denetimi", "Ses", Field("key", "Komut", FieldKind.CHOICE, "toggle",
            listOf("toggle" to "Oynat / duraklat", "play" to "Oynat", "pause" to "Duraklat", "next" to "Sonraki", "previous" to "Önceki"))),
        action("sound", "Ses çal", "Ses", Field("sound", "Ses", FieldKind.CHOICE, "notification",
            listOf("notification" to "Bildirim sesi", "alarm" to "Alarm sesi", "ringtone" to "Zil sesi")), number("seconds", "En fazla kaç saniye", "5", 1L..60L)),
        action("speak", "Sesli oku", "Ses", text("text", "Metin")),
        action("vibrate", "Titreşim", "Ses", number("ms", "Süre (milisaniye)", "400", 1L..10_000L)),

        action("brightness", "Ekran parlaklığı", "Cihaz ayarları", percent("level", "Seviye (%)", "50"), access = listOf(Access.WRITE_SETTINGS)),
        action("auto_brightness", "Otomatik parlaklık", "Cihaz ayarları", onOff(), access = listOf(Access.WRITE_SETTINGS)),
        action("screen_timeout", "Ekran kapanma süresi", "Cihaz ayarları", number("seconds", "Süre (saniye)", "60", 15L..3600L), access = listOf(Access.WRITE_SETTINGS)),
        action("auto_rotate", "Otomatik döndürme", "Cihaz ayarları", onOff(), access = listOf(Access.WRITE_SETTINGS)),
        action("screen_on", "Ekranı aç", "Cihaz ayarları", number("seconds", "En az kaç saniye açık kalsın", "10", 1L..600L)),
        action("flashlight", "El feneri", "Cihaz ayarları", state("on" to "Aç", "off" to "Kapat", "toggle" to "Tersine çevir")),
        action("bluetooth_set", "Bluetooth", "Cihaz ayarları", onOff("Aç", "Kapat"), access = listOf(Access.BLUETOOTH), hint = "Android 13 ve sonrası buna izin vermiyor."),
        action("settings_screen", "Ayar ekranı aç", "Cihaz ayarları", Field("page", "Ekran", FieldKind.CHOICE, "wifi",
            listOf("wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "airplane" to "Uçak modu", "location" to "Konum", "nfc" to "NFC", "sound" to "Ses", "display" to "Ekran", "battery" to "Pil tasarrufu", "all" to "Ayarlar")),
            access = overlay, hint = "Android, Wi-Fi ve uçak modunu uygulamaların doğrudan değiştirmesine izin vermiyor; bu eylem ilgili ekranı açar."),

        action("launch_app", "Uygulama aç", "Uygulama ve iletişim", Field("package", "Uygulama", FieldKind.APP), access = overlay),
        action("home", "Ana ekrana dön", "Uygulama ve iletişim", access = overlay),
        action("open_url", "Web sayfası aç", "Uygulama ve iletişim", text("url", "Adres", default = "https://"), access = overlay),
        action("dial", "Numarayı çeviricide aç", "Uygulama ve iletişim", text("number", "Telefon numarası"), access = overlay),
        action("call", "Telefonla ara", "Uygulama ve iletişim", text("number", "Telefon numarası"), access = listOf(Access.CALL, Access.OVERLAY)),
        action("email", "E-posta taslağı aç", "Uygulama ve iletişim", text("to", "Alıcı", required = false), text("subject", "Konu", required = false), text("text", "Metin", required = false), access = overlay),
        action("share", "Metin paylaş", "Uygulama ve iletişim", text("text", "Metin"), access = overlay),
        action("clipboard", "Panoya kopyala", "Uygulama ve iletişim", text("text", "Metin")),
        action("alarm", "Alarm kur", "Uygulama ve iletişim", Field("time", "Saat (SS:DD)", FieldKind.TIME, "07:00"), text("text", "Ad", required = false), access = overlay),
        action("timer", "Geri sayım başlat", "Uygulama ve iletişim", number("seconds", "Süre (saniye)", "300", 1L..86_400L), text("text", "Ad", required = false), access = overlay),
        action("http", "HTTP isteği", "Uygulama ve iletişim",
            Field("method", "Yöntem", FieldKind.CHOICE, "GET", listOf("GET" to "GET", "POST" to "POST", "PUT" to "PUT", "DELETE" to "DELETE")),
            text("url", "Adres (yerel ağ dışında https)", default = "https://"),
            text("body", "Gövde", required = false),
            variable("var", "Yanıtı şu değişkene yaz", required = false)),

        action("reply", "Bildirime yanıt ver", "Bildirimler", text("text", "Yanıt"), access = listOf(Access.NOTIFICATION_LISTENER),
            hint = "Yalnız \"Bildirim gelince\" ile başlayan makroda, yanıt kutusu olan bildirimlerde çalışır. Mesaj gerçekten gönderilir."),
        action("dismiss", "Gelen bildirimi kapat", "Bildirimler", access = listOf(Access.NOTIFICATION_LISTENER), hint = "Makroyu başlatan bildirimi kapatır."),
        action("clear_notifications", "Bildirimleri temizle", "Bildirimler", Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false), access = listOf(Access.NOTIFICATION_LISTENER)),

        action("set_var", "Değişken ata", "Değişkenler ve metin", variable("name", "Değişken adı"), text("value", "Değer", required = false)),
        action("calc", "Hesapla", "Değişkenler ve metin", text("expr", "İşlem, ör. ({v=sayac} + 1) * 2"), variable()),
        action("random", "Rastgele sayı", "Değişkenler ve metin", number("min", "En az", "1", 0L..1_000_000_000L), number("max", "En çok", "100", 0L..1_000_000_000L), variable()),
        action("text", "Metni işle", "Değişkenler ve metin", text("text", "Metin", required = false),
            Field("op", "İşlem", FieldKind.CHOICE, "replace", listOf("replace" to "Değiştir", "extract" to "Düzenli ifadeyle bul", "upper" to "Büyük harf", "lower" to "Küçük harf", "trim" to "Kenar boşluklarını sil", "length" to "Uzunluk")),
            text("find", "Aranan (değiştir ve bul için)", required = false), text("with", "Yerine (değiştir için)", required = false), variable()),
        action("json", "JSON'dan değer oku", "Değişkenler ve metin", text("text", "JSON", default = "{v=yanit}"), text("path", "Yol, ör. hava.gunler[0].derece"), variable()),
        action("del_var", "Değişken sil", "Değişkenler ve metin", variable("name", "Değişken adı")),

        action("wait", "Bekle", "Akış", number("seconds", "Süre (saniye)", "5", 1L..3600L)),
        action("if", "Eğer", "Akış", *condition.toTypedArray()),
        action("elseif", "Değilse eğer", "Akış", *condition.toTypedArray()),
        action("else", "Değilse", "Akış"),
        action("endif", "Eğer sonu", "Akış"),
        action("loop", "Tekrarla", "Akış", number("count", "Kaç kez", "3", 0L..1000L)),
        action("while", "Şart doğru oldukça tekrarla", "Akış", *condition.toTypedArray()),
        action("endloop", "Tekrar sonu", "Akış"),
        action("break", "Tekrardan çık", "Akış"),
        action("continue", "Sonraki tekrara geç", "Akış"),
        action("stop", "Makroyu bitir", "Akış"),
        action("macro_run", "Başka makroyu çalıştır", "Akış", macro, hint = "Diğer makro ayrı çalışır, bitmesi beklenmez. Kısıtlarına bakılmaz."),
        action("macro_state", "Makroyu aç veya kapat", "Akış", macro, state("on" to "Aç", "off" to "Kapat", "toggle" to "Tersine çevir")),
        action("log", "Günlüğe yaz", "Akış", text("text", "Metin")),

        // Kısıtlar
        constraint("time_range", "Saat aralığı", "Zaman", Field("from", "Başlangıç (SS:DD)", FieldKind.TIME, "09:00"), Field("to", "Bitiş (SS:DD)", FieldKind.TIME, "18:00")),
        constraint("days", "Haftanın günleri", "Zaman", days),
        constraint("day_of_month", "Ayın günleri", "Zaman", number("from", "İlk gün", "1", 1L..31L), number("to", "Son gün", "15", 1L..31L)),
        constraint("month", "Ay", "Zaman", Field("month", "Ay", FieldKind.CHOICE, "1",
            listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık").mapIndexed { i, n -> "${i + 1}" to n })),
        constraint("battery_level", "Pil seviyesi", "Pil ve güç",
            Field("op", "Koşul", FieldKind.CHOICE, "above", listOf("above" to "Şundan fazla", "below" to "Şundan az")), percent("level", "Seviye (%)", "20")),
        constraint("charging", "Şarj durumu", "Pil ve güç", onOff("Şarjda", "Şarjda değil")),
        constraint("battery_saver", "Pil tasarrufu", "Pil ve güç", onOff()),
        constraint("wifi", "Wi-Fi", "Bağlantı", onOff("Bağlı", "Bağlı değil")),
        constraint("internet", "İnternet", "Bağlantı", onOff("Var", "Yok")),
        constraint("airplane", "Uçak modu", "Bağlantı", onOff()),
        constraint("gps", "Konum servisi", "Bağlantı", onOff()),
        constraint("headphones", "Kulaklık (kablolu veya Bluetooth)", "Bağlantı", onOff("Bağlı", "Bağlı değil")),
        constraint("screen_state", "Ekran durumu", "Cihaz", onOff()),
        constraint("locked", "Kilit", "Cihaz", onOff("Kilitli", "Kilitli değil")),
        constraint("dark", "Koyu tema", "Cihaz", onOff()),
        constraint("orientation", "Ekran yönü", "Cihaz", state(*orientation)),
        constraint("ringer", "Zil modu", "Cihaz", state(*ringerOptions)),
        constraint("dnd", "Rahatsız Etmeyin", "Cihaz", onOff()),
        constraint("music", "Müzik veya video sesi", "Cihaz", onOff("Çalıyor", "Çalmıyor")),
        constraint("in_call", "Telefon görüşmesi", "Uygulama ve değişken", onOff("Görüşme var", "Görüşme yok")),
        constraint("foreground_app", "Ekrandaki uygulama", "Uygulama ve değişken", Field("package", "Uygulama", FieldKind.APP),
            state("on" to "Bu uygulama açık", "off" to "Bu uygulama açık değil"), access = Access.USAGE),
        constraint("variable", "Değişken", "Uygulama ve değişken", variable("name", "Değişken adı"),
            Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", compareOps), text("value", "Değer", required = false)),
    )

    /** Yürütücünün kendisinin yorumladığı, tek başına denenemeyen eylemler. */
    val flow = setOf("wait", "if", "elseif", "else", "endif", "loop", "while", "endloop", "break", "continue", "stop")

    private val byKey = all.associateBy { it.kind to it.type }
    fun find(kind: Kind, type: String): Def? = byKey[kind to type]
    fun create(def: Def) = Item(def.type, def.fields.associate { it.key to it.default })

    /** Bu parçanın, seçili ayarlarıyla gerçekten ihtiyaç duyduğu erişimler. */
    fun accesses(kind: Kind, item: Item): List<Access> {
        if (kind == Kind.ACTION && item.type in setOf("volume", "volume_step") && item["stream"] !in setOf("ring", "notification")) return emptyList()
        return find(kind, item.type)?.accesses.orEmpty()
    }

    fun accesses(m: Macro): Set<Access> = parts(m).flatMap { (kind, items) -> items.filter { it.enabled }.flatMap { accesses(kind, it) } }.toSet()

    private fun parts(m: Macro) = listOf(Kind.TRIGGER to m.triggers, Kind.ACTION to m.actions, Kind.CONSTRAINT to m.constraints)

    /** İlk hatayı döndürür; sorun yoksa null. */
    fun validate(def: Def, params: Map<String, String>): String? {
        for (f in def.fields) {
            val v = params[f.key].orEmpty().trim()
            if (v.isEmpty()) { if (f.required) return "${f.label} boş olamaz"; continue }
            // Eylem sayıları çalışırken dolan bir değer de olabilir, ör. {v=seviye}.
            if (def.kind == Kind.ACTION && f.kind == FieldKind.NUMBER && MagicText.isUsedIn(v)) continue
            when (f.kind) {
                FieldKind.NUMBER -> if (v.toLongOrNull()?.let { it in f.range } != true)
                    return "${f.label}: ${f.range.first} ile ${f.range.last} arasında olmalı"
                FieldKind.TIME -> if (parseTime(v) == null) return "${f.label}: örnek 08:30"
                FieldKind.CHOICE -> if (f.options.none { it.first == v }) return "${f.label}: geçersiz seçim"
                else -> Unit
            }
        }
        return null
    }

    fun validate(macro: Macro): String? {
        if (macro.name.isBlank()) return "Makroya bir ad ver"
        if (macro.triggers.isEmpty()) return "En az bir tetikleyici ekle"
        if (macro.actions.isEmpty()) return "En az bir eylem ekle"
        for ((kind, items) in parts(macro))
            for (i in items) {
                val def = find(kind, i.type) ?: return "Bilinmeyen parça: ${i.type}"
                validate(def, i.params)?.let { return "${def.title}: $it" }
            }
        return Blocks.parse(macro.actions.filter { it.enabled }).error
    }

    /** [name] uygulama ve makro kimliklerini okunur ada çevirir. */
    fun summary(kind: Kind, item: Item, name: (FieldKind, String) -> String = { _, v -> v }): String {
        val def = find(kind, item.type) ?: return ""
        return def.fields.mapNotNull { f ->
            val v = item[f.key]
            when {
                v.isBlank() -> null
                f.kind == FieldKind.CHOICE -> f.options.firstOrNull { it.first == v }?.second ?: v
                f.kind == FieldKind.DAYS -> daysText(v)
                f.kind == FieldKind.APP || f.kind == FieldKind.MACRO -> name(f.kind, v)
                else -> v
            }
        }.joinToString(" · ")
    }

    val dayNames = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    private fun daysText(v: String) =
        if (v.length == 7) "Her gün" else v.toList().sorted().mapNotNull { dayNames.getOrNull(it - '1') }.joinToString(", ")
}
