package com.mustafadroid.app.core

enum class Kind(val title: String) { TRIGGER("Tetikleyiciler"), ACTION("Eylemler"), CONSTRAINT("Kısıtlar"), /** Yalnız "Kendi ekranımı göster" içinde kullanılır. */ ELEMENT("Ekran öğeleri") }

enum class FieldKind { TEXT, NUMBER, TIME, DAYS, CHOICE, APP, MACRO, DATE, PLACE, ITEMS, TRIGGER_TYPE, CELL, SOUND, IMAGE, SHORTCUT, FOLDER, /** Tasker/Locale eklentisi ve ayarı. */ PLUGIN }

/** Bir özelliğin çalışması için kullanıcının vermesi gereken erişim. */
enum class Access { NOTIFICATION_LISTENER, USAGE, WRITE_SETTINGS, OVERLAY, DND, BLUETOOTH, PHONE_STATE, CALL, ANSWER, LOCATION, SMS_RECEIVE, SMS_SEND, ACCESSIBILITY, CALENDAR, CONTACTS, CALL_LOG, SMS_READ, MEDIA, CAMERA, MICROPHONE, ACTIVITY, BEACON, ALL_FILES, SECURE, LOGS, DUMP, HELPER }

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
    /** [FieldKind.ITEMS] için: içine konabilecek parçaların türü. */
    val of: Kind = Kind.TRIGGER,
    val single: Boolean = false,
    /** Yalnız bu alan doldurulursa gereken erişim. */
    val access: Access? = null,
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
    internal fun percent(key: String, label: String, default: String) =
        Field(key, label, FieldKind.NUMBER, default, range = 0L..100L)
    internal fun number(key: String, label: String, default: String, range: LongRange) = Field(key, label, FieldKind.NUMBER, default, range = range)
    internal fun state(vararg options: Pair<String, String>) = Field("state", "Durum", FieldKind.CHOICE, options.first().first, options.toList())
    internal fun onOff(on: String = "Açık", off: String = "Kapalı") = state("on" to on, "off" to off)
    internal fun text(key: String, label: String, required: Boolean = true, default: String = "") = Field(key, label, default = default, required = required)
    internal fun variable(key: String = "var", label: String = "Sonucu şu değişkene yaz", required: Boolean = true) =
        Field(key, label, required = required, isName = true)
    internal val stream = Field("stream", "Ses türü", FieldKind.CHOICE, "music", listOf("music" to "Medya", "ring" to "Zil", "notification" to "Bildirim", "alarm" to "Alarm"))
    private val ringerOptions = arrayOf("normal" to "Sesli", "vibrate" to "Titreşim", "silent" to "Sessiz")
    private val orientation = arrayOf("portrait" to "Dikey", "landscape" to "Yatay")
    internal val compareOps = listOf("=" to "eşit", "!=" to "eşit değil", ">" to "büyük", "<" to "küçük", "contains" to "içeriyor")
    internal val condition = listOf(
        text("left", "Değer", default = "{battery}"),
        Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", compareOps),
        text("right", "Karşılaştırılan", required = false))
    /** Kısıt seçilirse karşılaştırma yerine onlara bakılır. */
    private val conditionOrWhen = condition + Field("when", "Ya da şu kısıtlara bak (seçersen karşılaştırma kullanılmaz)", FieldKind.ITEMS, required = false, of = Kind.CONSTRAINT)
    internal val macro = Field("macro", "Makro", FieldKind.MACRO)

    internal fun trigger(type: String, title: String, group: String, vararg f: Field, access: Access? = null, hint: String = "") =
        Def(Kind.TRIGGER, type, title, group, f.toList(), listOfNotNull(access), hint)
    internal fun action(type: String, title: String, group: String, vararg f: Field, access: List<Access> = emptyList(), hint: String = "") =
        Def(Kind.ACTION, type, title, group, f.toList(), access, hint)
    internal fun constraint(type: String, title: String, group: String, vararg f: Field, access: Access? = null) =
        Def(Kind.CONSTRAINT, type, title, group, f.toList(), listOfNotNull(access))

    internal val place = Field("place", "Yer (enlem,boylam)", FieldKind.PLACE)
    internal val radius = number("radius", "Yarıçap (metre)", "200", 100L..50_000L)
    private val ssid = Field("ssid", "Wi-Fi adı (boş: hepsi)", required = false)
    internal val levelOp = Field("op", "Koşul", FieldKind.CHOICE, "above", listOf("above" to "Şundan fazla", "below" to "Şundan az"))
    internal val crossing = Field("op", "Yön", FieldKind.CHOICE, "above", listOf("above" to "Üstüne çıkınca", "below" to "Altına düşünce"))
    internal val ui = listOf(Access.ACCESSIBILITY)
    private const val LOCATION_HINT = "Konum izni \"Her zaman\" olmalı ve telefonun konumu açık olmalı."

    internal val overlay = listOf(Access.OVERLAY)
    private const val FILE_HINT = "Dosyalar İndirilenler/mustafadroid klasöründedir. Yalnız uygulamanın kendi yazdıklarına erişir; Android 10 ve sonrası gerekir."
    private const val SENSOR_HINT = "Ekran kapalıyken telefon uyursa algılanmayabilir."

    val all: List<Def> = listOf(
        // Tetikleyiciler
        trigger("time", "Belirli saatte", "Zaman", Field("time", "Saat (SS:DD)", FieldKind.TIME, "08:00"), days),
        trigger("interval", "Düzenli aralıkla", "Zaman", number("minutes", "Kaç dakikada bir", "30", 1L..1440L)),
        trigger("monthly", "Ayın belirli günü", "Zaman", number("day", "Ayın kaçı", "1", 1L..31L), Field("time", "Saat (SS:DD)", FieldKind.TIME, "09:00"),
            hint = "31 seçersen kısa aylarda ayın son günü çalışır."),
        trigger("date", "Belirli tarihte bir kez", "Zaman", Field("date", "Tarih (GG.AA.YYYY)", FieldKind.DATE), Field("time", "Saat (SS:DD)", FieldKind.TIME, "09:00")),
        trigger("sun", "Gün doğumu veya batımı", "Zaman", Field("event", "Olay", FieldKind.CHOICE, "rise", listOf("rise" to "Gün doğumu", "set" to "Gün batımı")),
            Field("side", "Ne zaman", FieldKind.CHOICE, "after", listOf("before" to "Önce", "after" to "Sonra")), number("minutes", "Kaç dakika (0: tam o an)", "0", 0L..240L), place),

        trigger("battery", "Pil seviyesi", "Pil ve güç",
            Field("op", "Yön", FieldKind.CHOICE, "below", listOf("below" to "Altına düşünce", "above" to "Üstüne çıkınca")), percent("level", "Seviye (%)", "20")),
        trigger("power", "Şarj", "Pil ve güç", onOff("Şarja takılınca", "Şarjdan çıkınca")),
        trigger("battery_saver", "Pil tasarrufu", "Pil ve güç", onOff("Açılınca", "Kapanınca")),

        trigger("battery_temp", "Pil sıcaklığı", "Pil ve güç", crossing, number("level", "Sıcaklık (°C)", "40", 0L..80L)),

        trigger("wifi", "Wi-Fi bağlantısı", "Bağlantı", onOff("Bağlanınca", "Kopunca"), ssid, access = Access.LOCATION, hint = "Konum izni yalnız Wi-Fi adı yazarsan gerekir; Android ağ adını konum bilgisi sayıyor."),
        trigger("internet", "İnternet bağlantısı", "Bağlantı", onOff("Gelince", "Kesilince")),
        trigger("bluetooth", "Bluetooth cihazı", "Bağlantı", onOff("Bağlanınca", "Kopunca"),
            Field("name", "Cihaz adı şunu içersin (boş: hepsi)", required = false), access = Access.BLUETOOTH),
        trigger("airplane", "Uçak modu", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("gps", "Konum servisi", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("headset", "Kablolu kulaklık", "Bağlantı", onOff("Takılınca", "Çıkarılınca")),

        trigger("hotspot", "Kişisel erişim noktası", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("vpn", "VPN", "Bağlantı", onOff("Bağlanınca", "Kopunca")),
        trigger("nfc", "NFC", "Bağlantı", onOff("Açılınca", "Kapanınca")),
        trigger("nfc_tag", "NFC etiketi okutunca", "Bağlantı", Field("tag", "Etiket kimliği (boş: hepsi)", required = false),
            hint = "Etiketi bir kez okutunca kimliği Günlük sekmesine yazılır; belirli bir etiket için oradan kopyala."),
        trigger("usb", "USB aygıtı", "Bağlantı", onOff("Takılınca", "Çıkarılınca"), hint = "Telefona takılan bellek, klavye gibi aygıtlar. Şarj kablosu sayılmaz."),
        trigger("location", "Bir yere varınca veya ayrılınca", "Bağlantı", onOff("Varınca", "Ayrılınca"), place, radius, access = Access.LOCATION,
            hint = "$LOCATION_HINT Birkaç dakika gecikebilir, pil harcar."),

        trigger("boot", "Telefon açılınca", "Cihaz"),
        trigger("screen", "Ekran", "Cihaz", state("on" to "Ekran açılınca", "off" to "Ekran kapanınca", "unlocked" to "Kilit açılınca")),
        trigger("dark", "Koyu tema", "Cihaz", onOff("Açılınca", "Kapanınca")),
        trigger("orientation", "Ekran yönü", "Cihaz", state(*orientation)),
        trigger("ringer", "Zil modu değişince", "Cihaz", state(*ringerOptions)),
        trigger("dnd", "Rahatsız Etmeyin", "Cihaz", onOff("Açılınca", "Kapanınca")),
        trigger("music", "Müzik veya video sesi", "Cihaz", onOff("Başlayınca", "Durunca")),

        trigger("dream", "Ekran koruyucu", "Cihaz", onOff("Başlayınca", "Bitince")),
        trigger("light", "Ortam ışığı", "Cihaz", crossing, number("level", "Işık (lüks)", "50", 0L..100_000L), hint = "Karanlık oda 0-10, aydınlık oda 100-500, güneş 10.000 ve üstü. $SENSOR_HINT"),
        trigger("volume_key", "Ses tuşu", "Cihaz", Field("key", "Tuş", FieldKind.CHOICE, "up", listOf("up" to "Ses artırma", "down" to "Ses azaltma")),
            Field("block", "Ses seviyesi", FieldKind.CHOICE, "no", listOf("no" to "Yine değişsin", "yes" to "Değişmesin")), access = Access.ACCESSIBILITY),
        trigger("power_toggle", "Güç tuşuna art arda basınca", "Cihaz", number("count", "Kaç basış", "4", 3L..8L), hint = "İki basış çoğu telefonda kamerayı açar. Ekranın açılıp kapanması sayılır; basışlar arası en çok 1,5 saniye."),
        trigger("screen_text", "Ekranda metin belirince", "Cihaz", text("text", "Metin"), access = Access.ACCESSIBILITY),

        trigger("shake", "Telefonu sallayınca", "Hareket", hint = SENSOR_HINT),
        trigger("flip", "Telefonu çevirince", "Hareket", state("down" to "Ekran aşağı bakınca", "up" to "Ekran yukarı bakınca"), hint = SENSOR_HINT),
        trigger("proximity", "Yakınlık algılayıcısı", "Hareket", state("near" to "Bir şey yaklaşınca", "far" to "Uzaklaşınca"), hint = SENSOR_HINT),

        trigger("notification", "Bildirim gelince", "Uygulama ve arama",
            Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false),
            text("contains", "Şu metni içersin (boş: fark etmez)", required = false), access = Access.NOTIFICATION_LISTENER),
        trigger("notification_removed", "Bildirim kapanınca", "Uygulama ve arama", Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false), access = Access.NOTIFICATION_LISTENER),
        trigger("sms", "SMS gelince", "Uygulama ve arama", text("from", "Gönderen numara veya ad (boş: hepsi)", required = false),
            text("contains", "Şu metni içersin (boş: fark etmez)", required = false), access = Access.SMS_RECEIVE),
        trigger("share_text", "Metin paylaşılınca", "Uygulama ve arama", text("contains", "Şu metni içersin (boş: fark etmez)", required = false),
            hint = "Başka bir uygulamada Paylaş deyip mustafadroid'i seçince çalışır."),
        trigger("intent", "Başka uygulamadan yayın gelince", "Uygulama ve arama", text("action", "Intent eylemi, ör. com.ornek.OLAY"),
            hint = "Bu adı bilen her uygulama makroyu başlatabilir; önemli işlerde kısıt ekle."),
        trigger("app_opened", "Uygulama açılınca", "Uygulama ve arama", Field("package", "Uygulama", FieldKind.APP), access = Access.USAGE),
        trigger("app_closed", "Uygulamadan çıkınca", "Uygulama ve arama", Field("package", "Uygulama", FieldKind.APP), access = Access.USAGE),
        trigger("package", "Uygulama kurulunca veya silinince", "Uygulama ve arama", state("installed" to "Kurulunca", "removed" to "Silinince", "updated" to "Güncellenince")),
        trigger("call", "Telefon araması", "Uygulama ve arama",
            state("ringing" to "Çalınca", "outgoing" to "Ben arayınca", "active" to "Görüşme başlayınca", "ended" to "Görüşme bitince", "missed" to "Cevapsız kalınca"),
            Field("from", "Numara veya kişi adı (boş: hepsi)", required = false, access = Access.CALL_LOG), access = Access.PHONE_STATE,
            hint = "Kişi adı yazarsan Kişiler izni de gerekir; numara her zaman çalışır."),

        trigger("manual", "Elle veya kısayolla", "Elle", hint = "Kendiliğinden çalışmaz. Makronun menüsünden çalıştırabilir, ana ekrana kısayol koyabilir ya da başka bir makrodan çağırabilirsin."),
        trigger("tile", "Hızlı ayar kutucuğu", "Elle", hint = "Bildirim panelini düzenleyip \"mustafadroid\" kutucuğunu eklemen gerekir."),
        trigger("widget", "Ana ekran aracı", "Elle", hint = "Ana ekrana uzun bas, Araçlar'dan mustafadroid'i ekle."),
        trigger("floating", "Yüzen düğme", "Elle", text("text", "Düğme yazısı veya emoji", default = "⚡"), access = Access.OVERLAY,
            hint = "Makro açıkken ekranın üstünde durur, sürükleyebilirsin."),
        trigger("macro_finished", "Başka makro bitince", "Elle", macro),
        trigger("macro_state", "Makro açılınca veya kapanınca", "Elle", macro, onOff("Açılınca", "Kapanınca")),
        trigger("variable", "Değişken değişince", "Elle", variable("name", "Değişken adı")),

        // Eylemler
        action("notify", "Bildirim göster", "Ekranda göster", text("title", "Başlık"), text("text", "Metin", required = false),
            text("button", "Düğme yazısı (boş: düğme yok)", required = false), macro.copy(label = "Düğmenin çalıştıracağı makro", required = false)),
        action("toast", "Kısa mesaj göster", "Ekranda göster", text("text", "Metin")),
        action("message", "Pencerede mesaj göster", "Ekranda göster", text("title", "Başlık", required = false), text("text", "Metin"), access = overlay),
        action("ask", "Evet / hayır sor", "Ekranda göster", text("text", "Soru"), variable("var", "Cevabı şu değişkene yaz"), access = overlay,
            hint = "Değişkene \"evet\" veya \"hayır\" yazılır. Cevap verilmezse boş kalır."),
        action("input", "Metin iste", "Ekranda göster", text("text", "Soru"), variable("var", "Cevabı şu değişkene yaz"), access = overlay),
        action("choose", "Listeden seçtir", "Ekranda göster", text("text", "Soru"), text("options", "Seçenekler (virgülle ayır)"),
            variable("var", "Seçimi şu değişkene yaz"), access = overlay),

        action("overlay_text", "Ekranın üstünde yazı göster", "Ekranda göster", text("text", "Metin"), number("seconds", "Kaç saniye (0: gizlenene kadar)", "10", 0L..86_400L),
            Field("side", "Yer", FieldKind.CHOICE, "top", listOf("top" to "Üst", "center" to "Orta", "bottom" to "Alt")), access = overlay),
        action("overlay_hide", "Ekrandaki yazıyı gizle", "Ekranda göster"),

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

        action("sync", "Otomatik eşitleme", "Cihaz ayarları", onOff("Aç", "Kapat")),
        action("get_location", "Konumu al", "Cihaz ayarları", variable(), access = listOf(Access.LOCATION), hint = "Değişkene \"enlem,boylam\" yazılır. $LOCATION_HINT"),

        action("nav", "Sistem tuşu", "Ekranı kullan", Field("key", "Tuş", FieldKind.CHOICE, "back",
            listOf("back" to "Geri", "home" to "Ana ekran", "recents" to "Son uygulamalar", "notifications" to "Bildirim paneli", "quick" to "Hızlı ayarlar", "power" to "Güç menüsü", "lock" to "Ekranı kilitle", "screenshot" to "Ekran görüntüsü al")), access = ui),
        action("click_text", "Yazıya dokun", "Ekranı kullan", text("text", "Ekrandaki yazı"), access = ui, hint = "Önce tam aynısını, yoksa içinde geçeni arar."),
        action("tap", "Noktaya dokun", "Ekranı kullan", number("x", "Soldan (%)", "50", 0L..100L), number("y", "Üstten (%)", "50", 0L..100L),
            Field("long", "Dokunma", FieldKind.CHOICE, "no", listOf("no" to "Kısa", "yes" to "Uzun")), access = ui),
        action("swipe", "Kaydır", "Ekranı kullan", Field("dir", "Yön", FieldKind.CHOICE, "up", listOf("up" to "Yukarı", "down" to "Aşağı", "left" to "Sola", "right" to "Sağa")), access = ui),
        action("type_text", "Seçili kutuya yaz", "Ekranı kullan", text("text", "Metin"), access = ui, hint = "Önce kutuya dokunulmuş olmalı. Kutudaki eski metnin yerine geçer."),
        action("read_screen", "Ekrandaki yazıları oku", "Ekranı kullan", variable(), access = ui, hint = "Şifre kutuları okunmaz."),
        action("wait_text", "Ekranda yazı belirene kadar bekle", "Ekranı kullan", text("text", "Metin"), number("seconds", "En fazla kaç saniye", "15", 1L..600L),
            variable("var", "Sonucu şu değişkene yaz (evet/hayır)", required = false), access = ui),

        action("launch_app", "Uygulama aç", "Uygulama ve iletişim", Field("package", "Uygulama", FieldKind.APP), access = overlay),
        action("home", "Ana ekrana dön", "Uygulama ve iletişim", access = overlay),
        action("open_url", "Web sayfası aç", "Uygulama ve iletişim", text("url", "Adres", default = "https://"), access = overlay),
        action("dial", "Numarayı çeviricide aç", "Uygulama ve iletişim", text("number", "Telefon numarası"), access = overlay),
        action("call", "Telefonla ara", "Uygulama ve iletişim", text("number", "Telefon numarası"), access = listOf(Access.CALL, Access.OVERLAY)),
        action("call_answer", "Gelen aramayı aç", "Uygulama ve iletişim", access = listOf(Access.ANSWER)),
        action("call_end", "Aramayı kapat veya reddet", "Uygulama ve iletişim", access = listOf(Access.ANSWER)),
        action("send_sms", "SMS gönder", "Uygulama ve iletişim", text("number", "Telefon numarası"), text("text", "Metin"), access = listOf(Access.SMS_SEND),
            hint = "Mesaj gerçekten gönderilir ve tarifene göre ücretli olabilir. Güvenlik için bütün makrolar toplam dakikada en çok 5 SMS gönderebilir."),
        action("close_app", "Uygulamayı arka planda kapat", "Uygulama ve iletişim", Field("package", "Uygulama", FieldKind.APP), hint = "Ekranda açık olan uygulamayı kapatmaz."),
        action("send_intent", "Intent gönder", "Uygulama ve iletişim", Field("mode", "Tür", FieldKind.CHOICE, "broadcast", listOf("broadcast" to "Yayın", "activity" to "Ekran aç")),
            text("action", "Eylem, ör. com.ornek.OLAY"), text("package", "Hedef paket", required = false), text("data", "Veri adresi", required = false),
            text("extras", "Ekler, her satıra ad=değer", required = false), access = overlay),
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

        action("file_write", "Dosyaya yaz", "Dosya", text("name", "Dosya adı", default = "notlar.txt"), text("text", "Metin"),
            Field("mode", "Biçim", FieldKind.CHOICE, "append", listOf("append" to "Sonuna ekle", "replace" to "Baştan yaz")), hint = FILE_HINT),
        action("file_read", "Dosyadan oku", "Dosya", text("name", "Dosya adı", default = "notlar.txt"), variable(), hint = FILE_HINT),
        action("file_delete", "Dosyayı sil", "Dosya", text("name", "Dosya adı"), hint = "$FILE_HINT Geri alınamaz."),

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
        action("if", "Eğer", "Akış", *conditionOrWhen.toTypedArray()),
        action("elseif", "Değilse eğer", "Akış", *conditionOrWhen.toTypedArray()),
        action("else", "Değilse", "Akış"),
        action("endif", "Eğer sonu", "Akış"),
        action("loop", "Tekrarla", "Akış", number("count", "Kaç kez", "3", 0L..1000L)),
        action("while", "Şart doğru oldukça tekrarla", "Akış", *conditionOrWhen.toTypedArray()),
        action("endloop", "Tekrar sonu", "Akış"),
        action("break", "Tekrardan çık", "Akış"),
        action("continue", "Sonraki tekrara geç", "Akış"),
        action("stop", "Makroyu bitir", "Akış"),
        action("macro_run", "Başka makroyu çalıştır", "Akış", macro,
            Field("wait", "Bitmesini", FieldKind.CHOICE, "no", listOf("no" to "Bekleme", "yes" to "Bekle"), required = false),
            text("inputs", "Verilecek değerler, her satıra ad=değer", required = false), variable("var", "Döndürdüğü sonucu şu değişkene yaz", required = false),
            hint = "Diğer makronun kısıtlarına bakılmaz. Verdiğin değerler o makroda {ad} olarak kullanılır. Sonuç istersen bitmesi beklenir."),
        action("macro_state", "Makroyu aç veya kapat", "Akış", macro, state("on" to "Aç", "off" to "Kapat", "toggle" to "Tersine çevir")),
        action("log", "Günlüğe yaz", "Akış", text("text", "Metin")),

        // Kısıtlar
        constraint("time_range", "Saat aralığı", "Zaman", Field("from", "Başlangıç (SS:DD)", FieldKind.TIME, "09:00"), Field("to", "Bitiş (SS:DD)", FieldKind.TIME, "18:00")),
        constraint("days", "Haftanın günleri", "Zaman", days),
        constraint("day_of_month", "Ayın günleri", "Zaman", number("from", "İlk gün", "1", 1L..31L), number("to", "Son gün", "15", 1L..31L)),
        constraint("month", "Ay", "Zaman", Field("month", "Ay", FieldKind.CHOICE, "1",
            listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık").mapIndexed { i, n -> "${i + 1}" to n })),
        constraint("sun", "Gündüz veya gece", "Zaman", state("day" to "Gündüz", "night" to "Gece"), place),
        constraint("cooldown", "Son çalışmadan beri geçen süre", "Zaman", number("minutes", "En az kaç dakika geçmiş olsun", "10", 1L..10_080L)),
        constraint("uptime", "Telefonun açık kalma süresi", "Zaman", levelOp, number("level", "Dakika", "5", 0L..100_000L)),
        constraint("battery_level", "Pil seviyesi", "Pil ve güç",
            Field("op", "Koşul", FieldKind.CHOICE, "above", listOf("above" to "Şundan fazla", "below" to "Şundan az")), percent("level", "Seviye (%)", "20")),
        constraint("charging", "Şarj durumu", "Pil ve güç", onOff("Şarjda", "Şarjda değil")),
        constraint("battery_saver", "Pil tasarrufu", "Pil ve güç", onOff()),
        constraint("battery_temp", "Pil sıcaklığı", "Pil ve güç", levelOp, number("level", "Sıcaklık (°C)", "40", 0L..80L)),
        constraint("wifi", "Wi-Fi", "Bağlantı", onOff("Bağlı", "Bağlı değil"), ssid, access = Access.LOCATION),
        constraint("mobile", "Mobil veriyle bağlı", "Bağlantı", onOff("Evet", "Hayır")),
        constraint("vpn", "VPN", "Bağlantı", onOff("Bağlı", "Bağlı değil")),
        constraint("nfc", "NFC", "Bağlantı", onOff()),
        constraint("bluetooth_device", "Bluetooth cihazı", "Bağlantı", Field("name", "Cihaz adı şunu içersin (boş: herhangi biri)", required = false), onOff("Bağlı", "Bağlı değil"), access = Access.BLUETOOTH),
        constraint("location", "Bulunduğum yer", "Bağlantı", onOff("Şu yerdeyim", "Şu yerde değilim"), place, radius, access = Access.LOCATION),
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
        constraint("volume", "Ses seviyesi", "Cihaz", stream, levelOp, percent("level", "Seviye (%)", "0")),
        constraint("auto_rotate", "Otomatik döndürme", "Cihaz", onOff()),
        constraint("sync", "Otomatik eşitleme", "Cihaz", onOff()),
        constraint("keyboard", "Ekran klavyesi", "Cihaz", onOff("Görünüyor", "Görünmüyor"), access = Access.ACCESSIBILITY),
        constraint("screen_text", "Ekrandaki metin", "Cihaz", text("text", "Metin"), onOff("Ekranda var", "Ekranda yok"), access = Access.ACCESSIBILITY),
        constraint("notification_present", "Bekleyen bildirim", "Uygulama ve değişken", Field("package", "Uygulama (boş: hepsi)", FieldKind.APP, required = false),
            text("contains", "Şu metni içersin (boş: fark etmez)", required = false), onOff("Var", "Yok"), access = Access.NOTIFICATION_LISTENER),
        constraint("macro_enabled", "Makro açık mı", "Uygulama ve değişken", macro, onOff()),
        constraint("macro_running", "Makro şu an çalışıyor mu", "Uygulama ve değişken", macro, onOff("Çalışıyor", "Çalışmıyor")),
        constraint("in_call", "Telefon görüşmesi", "Uygulama ve değişken", onOff("Görüşme var", "Görüşme yok")),
        constraint("foreground_app", "Ekrandaki uygulama", "Uygulama ve değişken", Field("package", "Uygulama", FieldKind.APP),
            state("on" to "Bu uygulama açık", "off" to "Bu uygulama açık değil"), access = Access.USAGE),
        constraint("variable", "Değişken", "Uygulama ve değişken", variable("name", "Değişken adı"),
            Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", compareOps), text("value", "Değer", required = false)),
    ) + flowTriggers() + flowActions() + flowConstraints() + deviceTriggers() + deviceActions() + deviceConstraints() + screenTriggers() + screenActions() + screenConstraints() + elements() + systemTriggers() + systemActions() + systemConstraints() + smartTriggers() + smartActions() + smartConstraints()

    /** Yürütücünün kendisinin yorumladığı, tek başına denenemeyen eylemler. */
    val flow = setOf("wait", "if", "elseif", "else", "endif", "loop", "while", "endloop", "break", "continue", "stop",
        "foreach", "group", "endgroup", "label", "goto", "return", "note", "wait_event", "lock", "unlock")

    private val byKey = all.associateBy { it.kind to it.type }
    fun find(kind: Kind, type: String): Def? = byKey[kind to type]
    fun create(def: Def) = Item(def.type, def.fields.associate { it.key to it.default })

    /** Bu parçanın, seçili ayarlarıyla gerçekten ihtiyaç duyduğu erişimler. */
    fun accesses(kind: Kind, item: Item): List<Access> {
        if (kind == Kind.ACTION && item.type in setOf("volume", "volume_step") && item["stream"] !in setOf("ring", "notification")) return emptyList()
        // Ağ adı yazılmadıysa Wi-Fi için konum izni gerekmez.
        if (item.type == "wifi" && item["ssid"].isBlank()) return emptyList()
        // Kilit ekranının üstüne yalnız erişilebilirlik penceresi çıkabiliyor.
        if (kind == Kind.TRIGGER && item.type == "swipe" && item["lock"] == "on") return listOf(Access.ACCESSIBILITY)
        // Resim seçilmediyse ekranın kendisi okunur.
        if (kind == Kind.ACTION && item.type in setOf("ai_image", "qr_read")) return if (item["uri"].isBlank()) listOf(Access.ACCESSIBILITY) else emptyList()
        val def = find(kind, item.type) ?: return emptyList()
        // Android arayan numarayı yalnız arama kaydı izniyle veriyor.
        val number = if (item.params.values.any { "{call_number}" in it }) listOf(Access.CALL_LOG) else emptyList()
        // Görüşme sürerken mikrofonu paylaşma istisnası yalnız erişilebilirlik servisi açık uygulamaya tanınıyor.
        val voice = if (kind == Kind.ACTION && item.type == "audio_record" && item["source"] == "voice") ui else emptyList()
        return number + voice + def.accesses + def.fields.mapNotNull { f -> f.access?.takeIf { item[f.key].isNotBlank() } } + def.fields.filter { it.kind == FieldKind.ITEMS }.flatMap { f -> Nested.decode(item[f.key]).filter { it.enabled }.flatMap { accesses(f.of, it) } }
    }

    fun accesses(m: Macro): Set<Access> = parts(m).flatMap { (kind, items) -> items.filter { it.enabled }.flatMap { accesses(kind, it) } }.toSet()

    private fun parts(m: Macro) = listOf(Kind.TRIGGER to m.triggers, Kind.ACTION to m.actions, Kind.CONSTRAINT to m.constraints)

    /** İlk hatayı döndürür; sorun yoksa null. */
    fun validate(def: Def, params: Map<String, String>): String? {
        for (f in def.fields) {
            val v = params[f.key].orEmpty().trim()
            if (v.isEmpty()) { if (f.required) return "${f.label} boş olamaz"; continue }
            specialRule(def.type, f.key, v)?.let { return it }
            // Eylem sayıları çalışırken dolan bir değer de olabilir, ör. {v=seviye}.
            if (def.kind in setOf(Kind.ACTION, Kind.ELEMENT) && f.kind == FieldKind.NUMBER && MagicText.isUsedIn(v)) continue
            when (f.kind) {
                FieldKind.NUMBER -> if (v.toLongOrNull()?.let { it in f.range } != true)
                    return "${f.label}: ${f.range.first} ile ${f.range.last} arasında olmalı"
                FieldKind.TIME -> if (parseTime(v) == null) return "${f.label}: örnek 08:30"
                FieldKind.DATE -> if (parseDate(v) == null) return "${f.label}: örnek 05.01.2027"
                FieldKind.PLACE -> if (Place.parse(v) == null) return "${f.label}: örnek 41.0082,28.9784"
                FieldKind.CHOICE -> if (f.options.none { it.first == v }) return "${f.label}: geçersiz seçim"
                FieldKind.ITEMS -> Nested.decode(v).let { list ->
                    if (list.isEmpty()) return "${f.label}: seçim okunamadı"
                    for (i in list) {
                        val d = find(f.of, i.type)?.takeIf { it.type != "trigger_group" } ?: return "${f.label}: buraya konamaz"
                        validate(d, i.params)?.let { return "${d.title}: $it" }
                    }
                }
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
        return Blocks.parse(Runner.enabled(macro.actions)).error
    }

    /** [name] uygulama ve makro kimliklerini okunur ada çevirir. */
    fun summary(kind: Kind, item: Item, name: (FieldKind, String) -> String = { _, v -> v }): String {
        val def = find(kind, item.type) ?: return ""
        val byWhen = item["when"].isNotBlank()
        return def.fields.filterNot { byWhen && it.key in setOf("left", "op", "right") }.mapNotNull { f ->
            val v = item[f.key]
            when {
                v.isBlank() -> null
                f.kind == FieldKind.CHOICE -> f.options.firstOrNull { it.first == v }?.second ?: v
                f.kind == FieldKind.DAYS -> daysText(v)
                f.kind == FieldKind.SOUND || f.kind == FieldKind.IMAGE || f.kind == FieldKind.SHORTCUT -> "seçildi"
                f.kind == FieldKind.PLUGIN -> pluginTitle(v)
                f.kind == FieldKind.ITEMS -> Nested.decode(v).joinToString(" + ") { find(f.of, it.type)?.title ?: it.type }
                f.kind == FieldKind.TRIGGER_TYPE -> find(Kind.TRIGGER, v)?.title ?: v
                f.kind == FieldKind.APP || f.kind == FieldKind.MACRO -> name(f.kind, v)
                else -> unit(f.label, v)
            }
        }.joinToString(" · ")
    }

    /** Etiketin sonundaki birimi sayıya ekler: "Süre (saniye)" ve 50 → "50 saniye". */
    private fun unit(label: String, v: String): String {
        val u = Regex("\\((saniye|metre|%)\\)$").find(label)?.groupValues?.get(1) ?: return v
        return if (v.toDoubleOrNull() == null) v else if (u == "%") "%$v" else "$v $u"
    }

    val dayNames = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    private fun daysText(v: String) =
        if (v.length == 7) "Her gün" else v.toList().sorted().mapNotNull { dayNames.getOrNull(it - '1') }.joinToString(", ")
}
