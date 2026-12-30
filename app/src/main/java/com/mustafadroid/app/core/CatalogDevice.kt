package com.mustafadroid.app.core

// 0.5.0: arama ve mesaj, kamera ve ses, algılayıcı ve cihaz durumu.

private const val SLOW = "Değişiklik yaklaşık 20 saniyede, telefon uykudayken daha geç fark edilir."
private const val LIST_HINT = "Sonuç bir liste olur; \"Her biri için tekrarla\" ile gezebilirsin."
private const val MEDIA_HINT = "Android arka planda kamera ve mikrofona izin vermediği için kısa süre bir ekran açılır. Android 10 ve sonrası gerekir."
private val sensors = listOf("light" to "Işık (lüks)", "proximity" to "Yakınlık (cm)", "pressure" to "Basınç (hPa)", "magnetic" to "Manyetik alan (µT)", "acceleration" to "İvme (m/sn²)",
    "humidity" to "Nem (%)", "temperature" to "Ortam sıcaklığı (°C)", "hinge" to "Katlanır ekran açısı (°)")
private val sensor = Field("sensor", "Algılayıcı", FieldKind.CHOICE, "light", sensors)
private val period = Field("period", "Dönem", FieldKind.CHOICE, "day", listOf("day" to "Bugün", "month" to "Bu ay"))
private val table = Field("table", "Tablo", FieldKind.CHOICE, "system", listOf("system" to "System", "secure" to "Secure", "global" to "Global"))
private fun Catalog.app(label: String = "Uygulama", required: Boolean = true) = Field("package", label, FieldKind.APP, required = required)
private fun Catalog.contains(label: String = "Şu metni içersin (boş: fark etmez)") = text("contains", label, required = false)
// Arka planda tarama konum izni de istiyor.
private val beaconName = Field("name", "Cihazın tam adı veya adresi", access = Access.LOCATION)
private val networkTypes = listOf("2g" to "2G", "3g" to "3G", "4g" to "4G", "5g" to "5G", "none" to "Yok")

internal fun Catalog.deviceTriggers(): List<Def> {
    val comm = "Uygulama ve arama"
    val net = "Bağlantı"
    val dev = "Cihaz"
    return listOf(
        trigger("sms_sent", "SMS gönderilince", comm, text("to", "Alıcı numarası (boş: hepsi)", required = false), contains(), access = Access.SMS_READ),
        trigger("sms_data", "Veri SMS'i gelince", comm, text("port", "Port (boş: hepsi)", required = false), access = Access.SMS_RECEIVE, hint = "Cihazların birbirine gönderdiği, gelen kutusunda görünmeyen mesajlar."),
        trigger("email", "E-posta gelince", comm, contains("Gönderen veya konu şunu içersin (boş: hepsi)"), access = Access.NOTIFICATION_LISTENER, hint = "E-posta uygulamasının bildiriminden anlaşılır; bildirimi kapalıysa çalışmaz."),
        trigger("notification_button", "Sabit bildirimdeki düğme", "Elle", text("text", "Düğme yazısı"), hint = "mustafadroid'in sabit bildirimine düğme ekler; en çok üç düğme görünür."),
        trigger("activity_opened", "Uygulamanın belirli ekranı açılınca", comm, app(), text("class", "Ekran sınıfının adı şunu içersin"), access = Access.USAGE),
        trigger("recents", "Son uygulamalar açılınca", comm, access = Access.ACCESSIBILITY, hint = "Bazı telefonlarda algılanmayabilir."),

        trigger("photo", "Fotoğraf, video veya ekran görüntüsü", dev, Field("kind", "Ne zaman", FieldKind.CHOICE, "photo", listOf("photo" to "Fotoğraf çekilince", "video" to "Video çekilince", "screenshot" to "Ekran görüntüsü alınınca")),
            Field("contains", "Ekranda şu yazı varsa (yalnız ekran görüntüsü)", required = false, access = Access.ACCESSIBILITY), access = Access.MEDIA, hint = "{file_name} ve {file_uri} değerlerini kullanabilirsin."),
        trigger("camera", "Kamera kullanımı", dev, onOff("Kamera açılınca", "Kamera kapanınca")),
        trigger("torch", "El feneri", dev, onOff("Açılınca", "Kapanınca")),
        trigger("mic", "Mikrofon kullanımı", dev, onOff("Kayıt başlayınca", "Kayıt bitince")),
        trigger("media_button", "Kulaklık düğmesi", dev, Field("count", "Basış", FieldKind.CHOICE, "1", listOf("1" to "Bir kez", "2" to "İki kez", "3" to "Üç kez")),
            hint = "Bu makro açıkken düğme müziği denetlemez. Başka bir uygulama müzik çalıyorsa düğme ona gider."),
        trigger("track", "Şarkı değişince", dev, contains("Şarkı veya sanatçı şunu içersin (boş: hepsi)"), access = Access.NOTIFICATION_LISTENER, hint = "{track_title}, {track_artist} ve {app_name} değerlerini kullanabilirsin."),

        trigger("activity", "Yürüme, koşma veya araç", "Hareket", state("walking" to "Yürümeye başlayınca", "running" to "Koşmaya başlayınca", "vehicle" to "Araca binince", "still" to "Durunca"), access = Access.ACTIVITY,
            hint = "Adım ve hızdan tahmin edilir, yanılabilir. Araç için konum izni gerekir ve GPS kullanıldığından pil harcar."),
        trigger("sleep", "Uyku tahmini", "Hareket", onOff("Uyuyunca", "Uyanınca"), number("minutes", "Ekran kaç dakika kapalı kalsın", "45", 5L..240L),
            Field("from", "Şu saatten sonra (SS:DD)", FieldKind.TIME, "22:00"), Field("to", "Şu saate kadar (SS:DD)", FieldKind.TIME, "08:00"), hint = "Ekranın uzun süre kapalı kalmasından tahmin edilir."),
        trigger("sensor", "Algılayıcı değeri", "Hareket", sensor, crossing, number("level", "Değer", "50", -1000L..200_000L)),
        trigger("weather", "Hava durumu", "Hareket", Field("what", "Ne zaman", FieldKind.CHOICE, "rain", listOf("rain" to "Yağmur başlayınca", "snow" to "Kar başlayınca", "storm" to "Fırtına başlayınca", "clear" to "Hava açınca",
            "above" to "Sıcaklık şunun üstüne çıkınca", "below" to "Sıcaklık şunun altına düşünce")), number("level", "Sıcaklık (°C, yalnız sıcaklık için)", "25", -50L..60L), place,
            hint = "Yarım saatte bir open-meteo.com sorulur; yer, yaklaşık bir kilometreye yuvarlanarak gönderilir."),

        trigger("cell", "Baz istasyonu", net, onOff("Yakınına gelince", "Uzaklaşınca"), Field("cells", "İstasyon numaraları (virgülle)", FieldKind.CELL), access = Access.LOCATION, hint = "GPS'ten az pil harcar, daha kabadır. $SLOW"),
        trigger("network_type", "Mobil ağ türü değişince", net, Field("state", "Ağ", FieldKind.CHOICE, "4g", networkTypes), access = Access.PHONE_STATE, hint = "$SLOW Bazı telefonlar 5G'yi 4G gösterir."),
        trigger("signal", "Mobil sinyal", net, onOff("Gelince", "Kesilince"), hint = SLOW),
        trigger("sim", "SIM kart", net, onOff("Takılınca", "Çıkarılınca"), hint = SLOW),
        trigger("roaming", "Dolaşım (yurt dışı ağı)", net, onOff("Başlayınca", "Bitince"), hint = SLOW),
        trigger("data", "Mobil veri anahtarı", net, onOff("Açılınca", "Kapanınca"), hint = SLOW),
        trigger("data_used", "Mobil veri kullanımı", net, period, number("level", "Şu kadar MB geçince", "1000", 1L..10_000_000L), access = Access.USAGE, hint = SLOW),
        trigger("ip", "IP adresi değişince", net, hint = "$SLOW Yeni adres: {ip}"),
        trigger("usb_tether", "USB ile internet paylaşımı", net, onOff("Açılınca", "Kapanınca"), hint = SLOW),
        trigger("beacon", "Bluetooth yayını (beacon)", net, onOff("Yakına gelince", "Uzaklaşınca"), beaconName, access = Access.BEACON, hint = "Eşleşmemiş Bluetooth LE cihazları. Bir dakika duyulmazsa uzaklaşmış sayılır."),
        trigger("auto_rotate", "Otomatik döndürme", dev, onOff("Açılınca", "Kapanınca"), hint = SLOW),
        trigger("sync", "Otomatik eşitleme", dev, onOff("Açılınca", "Kapanınca"), hint = SLOW),
        trigger("a11y_service", "Erişilebilirlik servisi", dev, onOff("Açılınca", "Kapanınca"), text("name", "Servis adı şunu içersin"), hint = SLOW),
        trigger("system_setting", "Sistem ayarı değişince", dev, table, text("key", "Ayarın adı, ör. screen_brightness"), text("value", "Yeni değer (boş: fark etmez)", required = false), hint = "$SLOW Yeni değer: {setting_value}"),
    )
}

internal fun Catalog.deviceActions(): List<Def> {
    val comm = "Uygulama ve iletişim"
    val media = "Kamera, ses ve görüntü"
    val phone = text("number", "Telefon numarası")
    val camera = Field("camera", "Kamera", FieldKind.CHOICE, "back", listOf("back" to "Arka", "front" to "Ön"))
    val uri = variable(label = "Dosyanın adresini şu değişkene yaz", required = false)
    return listOf(
        action("sms_forward", "Gelen SMS'i ilet", comm, phone, access = listOf(Access.SMS_SEND), hint = "SMS tetikleyicisiyle kullanılır. Ücretli olabilir."),
        action("sms_data_send", "Veri SMS'i gönder", comm, phone, number("port", "Port", "8901", 1L..65_535L), text("text", "Metin"), access = listOf(Access.SMS_SEND), hint = "Ücretli olabilir."),
        action("contact_app", "Uygulamada sohbet aç", comm, Field("app", "Uygulama", FieldKind.CHOICE, "whatsapp", listOf("whatsapp" to "WhatsApp", "telegram" to "Telegram", "signal" to "Signal", "sms" to "Mesajlar")),
            phone, text("text", "Hazır metin", required = false), access = overlay, hint = "Numarayı ülke koduyla yaz, ör. +905551112233."),
        action("whatsapp", "WhatsApp mesajı gönder", comm, phone, text("text", "Mesaj"), access = listOf(Access.OVERLAY, Access.ACCESSIBILITY), hint = "Sohbeti açıp gönder düğmesine basar; ekran açık ve kilitsiz olmalı. Numarayı ülke koduyla yaz."),
        action("call_log_clear", "Arama kaydını sil", comm, text("number", "Yalnız şu numara (boş: hepsi)", required = false), access = listOf(Access.CALL_LOG), hint = "Geri alınamaz."),
        action("call_log_open", "Arama kaydını aç", comm, access = overlay),
        action("speakerphone", "Hoparlör", comm, onOff("Aç", "Kapat"), hint = "Görüşme sırasında denenir; bazı telefonlar yalnız arama uygulamasına izin verir."),
        action("notifications_get", "Bildirimleri oku", "Bildirimler", app("Uygulama (boş: hepsi)", required = false), variable(), access = listOf(Access.NOTIFICATION_LISTENER), hint = "$LIST_HINT Her satırda uygulama, baslik ve metin bulunur."),
        action("notification_snooze", "Gelen bildirimi ertele", "Bildirimler", number("minutes", "Kaç dakika", "30", 1L..1440L), access = listOf(Access.NOTIFICATION_LISTENER), hint = "Makroyu başlatan bildirimi gizler, süre dolunca geri getirir."),
        action("notifications_restore", "Ertelenen bildirimleri göster", "Bildirimler", access = listOf(Access.NOTIFICATION_LISTENER),
            hint = "Android ertelenen bildirimi erken geri getirmeye izin vermiyor; başlığı ve metni mustafadroid bildirimi olarak gösterilir."),
        action("apps_get", "Kurulu uygulamaları listele", comm, variable(), hint = "$LIST_HINT Her satırda ad ve paket bulunur."),
        action("launch_activity", "Uygulamanın belirli ekranını aç", comm, app(), text("class", "Ekran sınıfının tam adı"), access = overlay),
        action("system_app", "Telefonun hazır ekranını aç", comm, Field("app", "Ekran", FieldKind.CHOICE, "camera", listOf("camera" to "Kamera", "video" to "Video kamera", "assistant" to "Sesli asistan", "search" to "Web araması",
            "contacts" to "Kişiler", "dialer" to "Telefon", "calendar" to "Takvim", "alarms" to "Alarmlar")), access = overlay),
        action("shortcut", "Uygulama kısayolu çalıştır", comm, Field("intent", "Kısayol", FieldKind.SHORTCUT), access = overlay),
        action("share_location", "Konumumu paylaş", comm, Field("via", "Nasıl", FieldKind.CHOICE, "share", listOf("share" to "Paylaş penceresi", "sms" to "SMS", "clipboard" to "Panoya kopyala")),
            text("number", "SMS için telefon numarası", required = false), access = listOf(Access.LOCATION), hint = "Harita bağlantısı gönderir."),
        action("sync_account", "Hesapları şimdi eşitle", comm, Field("what", "Neyi", FieldKind.CHOICE, "com.android.calendar", listOf("com.android.calendar" to "Takvim", "com.android.contacts" to "Kişiler", "gmail-ls" to "Gmail"))),

        action("photo_take", "Fotoğraf çek", media, camera, uri, access = listOf(Access.CAMERA, Access.OVERLAY), hint = MEDIA_HINT),
        action("video_record", "Video çek", media, camera, number("seconds", "Süre (saniye)", "10", 1L..300L), uri, access = listOf(Access.CAMERA, Access.MICROPHONE, Access.OVERLAY), hint = MEDIA_HINT),
        action("audio_record", "Ses kaydet", media, number("seconds", "Süre, en fazla (saniye)", "30", 1L..10_800L),
            Field("until", "Ne zaman dursun", FieldKind.CHOICE, "time", listOf("time" to "Süre dolunca", "call" to "Görüşme bitince"), required = false),
            Field("source", "Ses kaynağı", FieldKind.CHOICE, "mic", listOf("mic" to "Mikrofon", "voice" to "Sesli komut (görüşme için)", "comm" to "İnternet görüşmesi", "line" to "Telefon hattı"), required = false),
            text("name", "Dosya adı (sonuna tarih eklenir)", required = false), uri, variable("level_var", "En yüksek ses düzeyini (0-100) şu değişkene yaz", required = false),
            access = listOf(Access.MICROPHONE, Access.OVERLAY), hint = "Küçük bir ekran açılıp kapanır, kayıt arka planda sürer. Kayıt boyunca bildirim ve mikrofon işareti görünür. Dosyalar Müzik/mustafadroid klasöründedir. Android 10 ve sonrası gerekir.\nAndroid görüşme sırasında mikrofonu çoğu uygulamaya kapatır; \"Sesli komut\" kaynağı erişilebilirlik izniyle dener. \"Telefon hattı\" çoğu telefonda açılmaz. Görüşmeyi kaydedeceğini karşı tarafa söyle."),
        action("sound_level", "Ortam ses düzeyini ölç", media, variable(label = "Sonucu (0-100) şu değişkene yaz"), access = listOf(Access.MICROPHONE, Access.OVERLAY), hint = "Ses kaydedilmez, yalnız düzeyi ölçülür. Kısa süre bir ekran açılır."),
        action("photo_open_last", "Son fotoğrafı aç", media, access = listOf(Access.MEDIA, Access.OVERLAY)),
        action("wallpaper", "Duvar kâğıdını değiştir", media, Field("image", "Resim", FieldKind.IMAGE), Field("where", "Nerede", FieldKind.CHOICE, "both", listOf("both" to "İkisi de", "home" to "Ana ekran", "lock" to "Kilit ekranı"))),
        action("ringtone_set", "Zil veya bildirim sesini değiştir", media, Field("type", "Hangisi", FieldKind.CHOICE, "ringtone", listOf("ringtone" to "Zil sesi", "notification" to "Bildirim sesi", "alarm" to "Alarm sesi")),
            Field("sound", "Ses", FieldKind.SOUND), access = listOf(Access.WRITE_SETTINGS)),
        action("mic_mute", "Mikrofonu sustur", "Ses", onOff("Sustur", "Aç")),
        action("vibrate_ring", "Çalarken titreşim", "Ses", onOff("Aç", "Kapat"), access = listOf(Access.WRITE_SETTINGS)),
        action("volume_show", "Ses penceresini göster", "Ses", stream),

        action("sensor_read", "Algılayıcıyı oku", "Cihaz bilgisi", sensor, variable()),
        action("weather_get", "Hava durumunu al", "Cihaz bilgisi", place, variable(), hint = "open-meteo.com sorulur; yer yuvarlanarak gönderilir. Sonuçta derece, durum, nem, ruzgar ve yagis bulunur; \"JSON'dan değer oku\" ile alırsın."),
        action("data_used_get", "Mobil veri kullanımını al", "Cihaz bilgisi", period, variable(label = "Sonucu (MB) şu değişkene yaz"), access = listOf(Access.USAGE)),
        action("wifi_scan", "Yakındaki Wi-Fi ağlarını listele", "Cihaz bilgisi", variable(), access = listOf(Access.LOCATION), hint = LIST_HINT),
        action("location_rate", "Konum denetleme sıklığı", "Cihaz ayarları", number("seconds", "Kaç saniyede bir", "120", 30L..3600L), hint = "Yere göre çalışan makrolar için. Sık denetim daha çok pil harcar."),
    )
}

internal fun Catalog.deviceConstraints(): List<Def> {
    val net = "Bağlantı"
    val dev = "Cihaz"
    return listOf(
        constraint("ringing", "Telefon çalıyor", "Uygulama ve değişken", onOff("Çalıyor", "Çalmıyor")),
        constraint("speakerphone", "Hoparlör", "Uygulama ve değişken", onOff()),
        constraint("app_installed", "Uygulama kurulu mu", "Uygulama ve değişken", app(), onOff("Kurulu", "Kurulu değil")),
        constraint("launcher", "Ana ekrandayım", "Uygulama ve değişken", onOff("Evet", "Hayır"), access = Access.USAGE),
        constraint("camera", "Kamera kullanımı", dev, onOff("Kullanılıyor", "Kullanılmıyor")),
        constraint("mic", "Mikrofon kullanımı", dev, onOff("Kullanılıyor", "Kullanılmıyor")),
        constraint("torch", "El feneri", dev, onOff()),
        constraint("speaking", "Sesli okuma sürüyor", dev, onOff("Sürüyor", "Sürmüyor")),
        constraint("sensor", "Algılayıcı değeri", dev, sensor, levelOp, number("level", "Değer", "50", -1000L..200_000L)),
        constraint("proximity", "Yakınlık algılayıcısı", dev, state("near" to "Önünde bir şey var", "far" to "Önü açık")),
        constraint("flip", "Telefonun duruşu", dev, state("down" to "Ekran aşağı bakıyor", "up" to "Ekran yukarı bakıyor")),
        constraint("brightness", "Ekran parlaklığı", dev, levelOp, percent("level", "Seviye (%)", "50")),
        constraint("usb", "USB aygıtı", net, onOff("Takılı", "Takılı değil")),
        constraint("a11y_service", "Erişilebilirlik servisi", dev, text("name", "Servis adı şunu içersin"), onOff()),
        constraint("system_setting", "Sistem ayarının değeri", dev, table, text("key", "Ayarın adı"), Field("op", "Karşılaştırma", FieldKind.CHOICE, "=", compareOps), text("value", "Değer", required = false)),
        constraint("cell", "Baz istasyonu", net, onOff("Yakındayım", "Yakında değilim"), Field("cells", "İstasyon numaraları (virgülle)", FieldKind.CELL), access = Access.LOCATION),
        constraint("network_type", "Mobil ağ türü", net, Field("state", "Ağ", FieldKind.CHOICE, "4g", networkTypes), access = Access.PHONE_STATE),
        constraint("signal", "Mobil sinyal", net, onOff("Var", "Yok")),
        constraint("roaming", "Dolaşımdayım", net, onOff("Evet", "Hayır")),
        constraint("roaming_allowed", "Dolaşımda veri izni", net, onOff()),
        constraint("data", "Mobil veri anahtarı", net, onOff()),
        constraint("data_used", "Mobil veri kullanımı", net, period, levelOp, number("level", "MB", "1000", 0L..10_000_000L), access = Access.USAGE),
        constraint("ip", "IP adresi", net, text("address", "Adres şununla başlasın, ör. 192.168.1."), onOff("Evet", "Hayır")),
        constraint("usb_tether", "USB ile internet paylaşımı", net, onOff()),
        constraint("hotspot", "Kişisel erişim noktası", net, onOff()),
        constraint("location_mode", "Konum kipi", net, state("high" to "Yüksek doğruluk", "battery" to "Pil tasarrufu", "device" to "Yalnız GPS", "off" to "Kapalı")),
    )
}
