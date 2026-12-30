package com.mustafadroid.app.core

// 0.7.0: dosya, web ve sistem ayarları.

private const val HELPER = "Bilgisayar yardımcısı çalışmalı; İzinler ekranından kurulur, telefon her yeniden başladığında bir kez daha başlatılır."
private const val ADB = "Bilgisayardan bir kez izin vermek gerekir; komut izin ekranında yazar."
private val table = Field("table", "Tablo", FieldKind.CHOICE, "secure", listOf("system" to "System", "secure" to "Secure", "global" to "Global"))
private const val FILE_DATA = "Dosyanın adı {file_name}, adresi {file_uri}."

internal fun Catalog.systemTriggers(): List<Def> {
    val file = "Dosya ve web"
    return listOf(
        trigger("file_changed", "Klasörde dosya değişince", file, Field("folder", "Klasör", FieldKind.FOLDER), Field("what", "Ne olunca", FieldKind.CHOICE, "added", listOf("added" to "Yeni dosya gelince", "changed" to "Dosya değişince", "removed" to "Dosya silinince", "any" to "Herhangi biri")),
            text("contains", "Adı şunu içersin (boş: hepsi)", required = false), hint = "Alt klasörlere bakılmaz. Yaklaşık 20 saniyede, telefon uykudayken daha geç fark edilir. $FILE_DATA"),
        trigger("file_opened", "Dosyayı mustafadroid ile açınca", file, text("contains", "Adı şunu içersin (boş: hepsi)", required = false), hint = "Bu makro açıkken mustafadroid, dosyaların \"birlikte aç\" listesinde görünür. $FILE_DATA"),
        trigger("share_file", "Dosyayı mustafadroid ile paylaşınca", file, text("contains", "Adı şunu içersin (boş: hepsi)", required = false), hint = "Paylaş menüsünde görünür. $FILE_DATA"),
        trigger("link_opened", "Bağlantı açılınca", file, text("code", "Kod, ör. isik-ac"), hint = "mustafadroid://calistir/KOD bağlantısına dokununca çalışır. Bir web sayfası da bu bağlantıyı açabilir; tahmin edilemeyecek bir kod seç. Bağlantıdaki ?a=b değerleri {a} olarak gelir."),
        trigger("http_request", "Ev ağından HTTP isteği gelince", file, text("path", "Yol, ör. isik", default = "makro"), text("key", "Gizli anahtar"), number("port", "Port", "8765", 1024L..65_535L),
            hint = "http://TELEFONUN-IP-ADRESİ:PORT/YOL?key=ANAHTAR adresi makroyu başlatır. Yalnız aynı ağdan çalışır. İstek şifresizdir; anahtarı başka yerde kullanma. Gövde {http_body}, ?a=b değerleri {a} olarak gelir."),
        trigger("clipboard", "Panoya kopyalanınca", "Ekran", text("contains", "Metin şunu içersin (boş: hepsi)", required = false),
            hint = "\"Kopyala\" düğmesine dokunman izlenir, sonra pano okunur. Uygulamanın kendi yaptığı kopyalama fark edilmeyebilir. Metin: {clip_text}").copy(accesses = listOf(Access.ACCESSIBILITY, Access.OVERLAY)),
        trigger("logcat", "Sistem günlüğünde satır belirince", "Cihaz", text("contains", "Satır şunu içersin"), access = Access.LOGS, hint = "$ADB Satır: {log_line}. Her tetikleyici saniyede en çok bir kez çalışır."),
        trigger("helper", "Bilgisayar yardımcısı", "Cihaz", onOff("Başlayınca", "Durunca")),
    )
}

internal fun Catalog.systemActions(): List<Def> {
    val file = "Dosya"
    val web = "Web ve ağ"
    val sys = "Sistem ayarları"
    val secure = listOf(Access.SECURE)
    val helped = "Bilgisayar yardımcısı"
    val helper = listOf(Access.HELPER)
    return listOf(
        action("file_manage", "Dosya ve klasör işlemi", file, Field("op", "İşlem", FieldKind.CHOICE, "list", listOf("list" to "Klasörü listele", "copy" to "Kopyala", "move" to "Taşı veya ad değiştir", "delete" to "Sil", "mkdir" to "Klasör oluştur", "exists" to "Var mı")),
            text("path", "Yol, ör. Download/rapor.pdf"), text("to", "Hedef yol (kopyala ve taşı için)", required = false), variable(label = "Sonucu şu değişkene yaz", required = false), access = listOf(Access.ALL_FILES),
            hint = "Yollar telefonun ortak deposuna göredir. Var olan hedefin üzerine yazılmaz. Dolu klasör silinmez; silinen dosya geri gelmez."),
        action("file_open", "Dosyayı aç", file, text("uri", "Dosyanın adresi veya İndirilenler/mustafadroid içindeki adı"), access = overlay),
        action("http_upload", "Dosyayı web adresine yükle", web, text("url", "Adres"), text("uri", "Dosyanın adresi, ör. {file_uri}"), text("field", "Form alanının adı", default = "file"), variable(label = "Yanıtı şu değişkene yaz", required = false),
            hint = "Dosya telefondan çıkar. Çekilen fotoğrafı yüklemek için \"Fotoğraf çekilince\" tetikleyicisiyle kullan."),
        action("udp", "UDP mesajı gönder", web, text("host", "Adres, ör. 192.168.1.20"), number("port", "Port", "9", 1L..65_535L), text("text", "Metin")),
        action("http_reply", "HTTP isteğine yanıt ver", web, text("text", "Yanıt"), number("code", "Durum kodu", "200", 200L..599L), hint = "\"HTTP isteği gelince\" tetikleyicisiyle kullanılır; 10 saniye içinde verilmeli."),
        action("reachable", "Bağlantıyı denetle", web, text("host", "Adres (https://… veya 192.168.1.20)", default = "https://www.google.com"), variable(label = "Sonucu (evet/hayır) şu değişkene yaz")),

        action("clipboard_read", "Panoyu oku", "Uygulama ve iletişim", variable(), access = overlay, hint = "Pano ancak öndeki pencereye açık olduğu için bir an görünmez bir pencere öne gelir; açık klavye kapanabilir."),
        action("quick_switch", "Wi-Fi, mobil veri gibi anahtarı çevir", sys, Field("what", "Hangisi", FieldKind.CHOICE, "wifi", quickNames.map { it.key to it.value.first() }), onOff("Aç", "Kapat"), access = this.ui,
            hint = "Android bu anahtarları uygulamalara kapattığı için hızlı ayar panelini açıp kutucuğa dokunur; ekran açık ve kilitsiz, kutucuk panelde olmalı. Bilgisayar yardımcısı çalışıyorsa Wi-Fi, mobil veri, uçak modu ve NFC ekrana dokunmadan değişir."),
        action("tethering", "USB veya Bluetooth ile internet paylaş", sys, Field("what", "Hangisi", FieldKind.CHOICE, "usb", listOf("usb" to "USB", "bluetooth" to "Bluetooth")), onOff("Aç", "Kapat"), access = overlay + this.ui, hint = "Paylaşım ayarlarını açıp anahtara dokunur; ekran açık ve kilitsiz olmalı."),
        action("secure_switch", "Gelişmiş sistem anahtarı", sys, Field("what", "Hangisi", FieldKind.CHOICE, "dark", listOf("dark" to "Koyu tema", "invert" to "Renkleri ters çevir", "battery_saver" to "Pil tasarrufu", "location" to "Konum",
            "heads_up" to "Açılır bildirimler", "ambient" to "Bildirimle ekran uyanması", "always_on" to "Her zaman açık ekran", "daydream" to "Ekran koruyucu")), onOff("Aç", "Kapat"), access = secure, hint = "$ADB Bazı üreticiler bazılarını yok sayar."),
        action("immersive", "Tam ekran kipi (çubukları gizle)", sys, Field("mode", "Gizlenecek", FieldKind.CHOICE, "full", listOf("full" to "İkisi de", "status" to "Durum çubuğu", "navigation" to "Gezinme çubuğu", "off" to "Hiçbiri (kapat)")), access = secure,
            hint = "$ADB Yalnız Android 10 ve öncesinde çalışır; Google bu ayarı Android 11'de kaldırdı."),
        action("setting_write", "Sistem ayarını yaz", sys, table, text("key", "Ayarın adı"), text("value", "Değer (boş: sil)", required = false), access = secure, hint = "$ADB Yanlış ayar telefonu bozabilir; eski değeri not et."),
        action("font_scale", "Yazı boyutunu değiştir", sys, number("level", "Boyut (%)", "100", 70L..200L), access = listOf(Access.WRITE_SETTINGS)),
        action("a11y_set", "Erişilebilirlik servisini aç veya kapat", sys, text("id", "Servis, ör. com.ornek/.Servis"), onOff("Aç", "Kapat"), access = secure, hint = "$ADB Yalnız güvendiğin servisi aç: ekranın tamamını okuyabilir."),
        action("keyboard_set", "Klavyeyi değiştir", sys, Field("id", "Klavye kimliği (boş: seçim penceresi)", required = false, access = Access.SECURE), hint = "Kimlik yazarsan doğrudan geçer; bunun için $ADB"),
        action("assistant_set", "Dijital asistanı değiştir", sys, text("id", "Asistanın ekranı veya servisi, ör. com.ornek/.Asistan"), access = secure, hint = ADB),
        action("daydream_start", "Ekran koruyucuyu başlat", sys, access = overlay),
        action("demo_mode", "Durum çubuğu tanıtım kipi", sys, onOff("Aç", "Kapat"), access = listOf(Access.SECURE, Access.DUMP), hint = "$ADB Ekran görüntüsü için saati ve simgeleri sadeleştirir."),
        action("shell", "Kabuk komutu çalıştır", sys, text("command", "Komut"), number("seconds", "En çok kaç saniye", "10", 1L..300L), Field("as", "Hangi yetkiyle", FieldKind.CHOICE, "app", listOf("app" to "Uygulama", "helper" to "Yardımcı", "root" to "Root")), variable(required = false),
            hint = "Yardımcı, bilgisayarda \"adb shell\" yazmışsın gibi çalıştırır. Anlamadığın komutu çalıştırma; dışarıdan gelen metni ({http_body}, {sms_text} gibi) komuta koyma."),

        action("input_key", "Tuşa bas", helped, Field("key", "Tuş", FieldKind.CHOICE, "66", listOf("66" to "Enter", "61" to "Sekme", "67" to "Sil", "111" to "Esc", "82" to "Menü", "27" to "Kamera", "84" to "Arama", "26" to "Güç", "24" to "Ses +", "25" to "Ses -")),
            text("code", "ya da tuş kodu (Android KEYCODE sayısı)", required = false), access = helper, hint = HELPER),
        action("density", "Ekran yoğunluğunu değiştir", helped, number("dpi", "Yoğunluk (dpi, 0: varsayılan)", "0", 0L..900L), access = helper, hint = "$HELPER Sayı büyüdükçe her şey büyür. 200 ile 900 arası kabul edilir."),
        action("language", "Telefonun dilini değiştir", helped, text("tag", "Dil kodu, ör. tr-TR veya en-US", default = "tr-TR"), access = helper, hint = HELPER),
        action("app_disable", "Uygulamayı devre dışı bırak veya aç", helped, Field("package", "Uygulama", FieldKind.APP), onOff("Aç", "Devre dışı bırak"), access = helper, hint = "$HELPER Devre dışı uygulama simgesiyle birlikte kaybolur; bu listede de görünmez, geri açmak için paket adını not et."),
        action("app_clear", "Uygulamanın verisini sil", helped, Field("package", "Uygulama", FieldKind.APP), access = helper, hint = "$HELPER Uygulama ilk kurulduğu hâle döner; içindeki her şey ve oturum silinir, geri gelmez."),
        action("app_notifications", "Uygulamanın bildirimlerini aç veya kapat", helped, Field("package", "Uygulama", FieldKind.APP), onOff("Aç", "Kapat"), access = helper, hint = HELPER),
        action("reboot", "Telefonu yeniden başlat veya kapat", helped, Field("mode", "Ne yapsın", FieldKind.CHOICE, "reboot", listOf("reboot" to "Yeniden başlat", "off" to "Kapat")), access = helper, hint = "$HELPER Telefon açıldıktan sonraki ilk 5 dakikada çalışmaz. Yeniden başlayınca yardımcı kapanır."),
    )
}

internal fun Catalog.systemConstraints(): List<Def> = listOf(
    constraint("clipboard", "Son okunan pano metni", "Ekran", text("contains", "Metin şunu içersin")),
    constraint("ambient", "Ekran uykuda gösterimde (Always On)", "Cihaz", onOff("Evet", "Hayır")),
    constraint("adb", "Bilgisayardan izin verilmiş", "Cihaz", onOff("Evet", "Hayır")),
    constraint("helper", "Bilgisayar yardımcısı", "Cihaz", onOff("Çalışıyor", "Çalışmıyor")),
)

/** Kutucuğun paneldeki olası adları; ilki ekranda gösterilir. */
val quickNames = linkedMapOf(
    "wifi" to listOf("Wi-Fi"), "data" to listOf("Mobil veri", "Mobile data"), "airplane" to listOf("Uçak modu", "Uçuş modu", "Airplane mode", "Flight mode"),
    "nfc" to listOf("NFC"), "hotspot" to listOf("Kişisel erişim noktası", "Mobil Erişim Noktası", "Hotspot"), "gps" to listOf("Konum", "Location"), "bluetooth" to listOf("Bluetooth"),
    "saver" to listOf("Güç tasarrufu", "Pil tasarrufu", "Güç tasarruf modu", "Power saving", "Battery Saver"), "dark" to listOf("Koyu mod", "Koyu tema", "Dark mode", "Dark theme"),
)
