# Güvenlik kaydı

Bulunan açıklar, riskler ve alınan önlemler. Kapanan kayıt silinmez, durumu güncellenir. Şifre, anahtar ve jeton buraya yazılmaz.

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-001 | 2026-12-22 | İndirilen araçların güvenilirliği | orta | Dört arşivin sağlama toplamı resmî değerlerle tuttu |
| G-002 | 2026-12-22 | npm paketlerinin kurulum betikleri | orta | Kapandı: REA `--ignore-scripts` ile kuruldu |
| G-003 | 2026-12-22 | MacroDroid.apk'nın kaynağı | orta | Kısmen: v2 imzası geçerli, sertifikada "Jamie Higgins, Arlosoft" yazıyor. Resmî parmak iziyle karşılaştırılmadı |
| G-004 | 2026-12-22 | Uygulamamız hassas izinler istiyor (bildirim okuma, kullanım erişimi, üstte gösterme) | yüksek | Önlem: hiçbiri zorunlu değil, her birinin nedeni İzinler ekranında yazıyor |
| G-005 | 2026-12-22 | Şifresiz `http` trafiği | orta | Önlem: `UrlPolicy` yalnızca yerel ağa izin veriyor, http yönlendirmesi izlenmiyor |
| G-006 | 2026-12-22 | Bildirimden gelen metnin HTTP adresini değiştirmesi | orta | Düzeltildi: adres içine giren değerler kodlanıyor, testi var |
| G-007 | 2026-12-22 | Makrolar, değişkenler ve günlük telefonda şifresiz duruyor | orta | Açık: uygulamanın özel klasöründe, yedeklemeye kapalı. Makroya şifre/anahtar yazma |
| G-008 | 2026-12-22 | APK hata ayıklama (debug) anahtarıyla imzalı | düşük | Açık: kişisel deneme için yeterli, dağıtımdan önce gerçek imza gerekir |
| G-009 | 2026-12-22 | Telefon 0.1.0 APK'sını "zararlı yazılım" diye engelledi | orta | Açık: olası neden, Play Protect'in tarayıcı/mesajlaşma/dosya yöneticisinden kurulan ve bildirim okuma yetkisi tanımlayan uygulamaları engellemesi. Uyarının tam metni görülmeden kesin değil. Play Protect kapatılmayacak. Güncelleme (03:49): kabloyla kurulumda Play Protect uygulamayı taradı ve izin verdi (Verdict 0, ALLOW). İlk uyarının nedeni hâlâ kesin değil |
| G-010 | 2026-12-30 | 0.2.0 yeni izinler istiyor: Bluetooth, telefon durumu, arama yapma | orta | Önlem: hiçbiri zorunlu değil, kullanılınca sorulur. Arayan numara okunmaz (arama kaydı izni yok) |
| G-011 | 2026-12-30 | Bildirim metninden gelen "numara" ile operatör kodu çalıştırılması (`*21*...#`) | yüksek | Önlem: `PhoneNumber` yalnız rakam ve ayraç kabul ediyor, testi var |
| G-012 | 2026-12-30 | Birbirini tetikleyen makrolar veya kendi yanıtına yanıt veren makro sonsuz döngü kurabilir | orta | Önlem: 10 saniyede 20'den çok başlayan makro kapatılıyor (testi var); yanıttan sonra aynı bildirim 5 saniye yok sayılıyor (cihazda denenmedi) |
| G-013 | 2026-12-30 | Başkasından gelen yedek dosyası zararlı makro içerebilir | orta | Önlem: yüklenen makrolar kapalı gelir, var olanın üzerine yazmaz (testi var) |
| G-014 | 2026-12-30 | Yedek dosyası şifresizdir; makronun içindeki adres ve metinleri taşır | orta | Açık: makroya şifre/anahtar yazma, yedeği paylaşırken dikkat et |
| G-015 | 2026-12-30 | Hızlı ayar kutucuğu kilitli telefonda makro başlatabilirdi | düşük | Önlem: kilitliyken önce kilit açtırılıyor (cihazda denenmedi) |

G-003 için SHA-256: `61c4a11e74ae8b812a066ab922297bcdf24d3cd44916dc87fc0d9791d0d4bc2c`

### 0.3.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-016 | 2026-12-30 | Erişilebilirlik bütün ekranı görebilir ve ekrana dokunabilir | yüksek | Önlem: isteğe bağlı; olay dinleme yalnız ilgili tetikleyici varken açık, şifre kutuları okunmuyor, okunan metin günlüğe yazılmıyor. Kalan risk: makro okuduğunu HTTP ile gönderebilir |
| G-017 | 2026-12-30 | Makro ücretli SMS yağdırabilir | yüksek | Önlem: bütün makrolar toplam dakikada en çok 5 SMS (sınır testli), numara yalnız rakam |
| G-018 | 2026-12-30 | Gelen SMS (doğrulama kodları dahil) makroya veri olur | yüksek | Açık: yalnız kullanıcının makrosu kullanır; başkasından gelen makro açılmadan önce okunmalı (G-013) |
| G-019 | 2026-12-30 | "Başka uygulamadan yayın", NFC ve metin paylaşma girişleri dışarıya açık | orta | Önlem: NFC ve paylaşma ekranı yalnız kullanan makro varken etkin; yayından veri alınmıyor. Kalan risk: yayın adını bilen uygulama makroyu başlatabilir |
| G-020 | 2026-12-30 | Dosya eylemi klasör dışına yazabilir | orta | Önlem: ad temizleniyor, yalnız İndirilenler/mustafadroid ve yalnız kendi dosyaları (cihazda denenmedi) |
| G-021 | 2026-12-30 | Yeni izinler Play Protect'in kurulumu engelleme olasılığını artırır (G-009) | orta | 0.3.0 kuruldu, Mustafa sorun bildirmedi. Sonraki sürümlerde engellenirse telefondaki sürüm bozulmaz; Play Protect kapatılmayacak |

### 0.4.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-022 | 2026-12-30 | İç içe parçaların JSON metnine dışarıdan gelen değer karışıp yapıyı bozabilir | orta | Önlem: bu alanlara sihirli metin doldurulmuyor, içteki parça kendi metnini dolduruyor (testli) |
| G-023 | 2026-12-30 | Şifreleme parolası makroda ve yedekte açık durur | orta | Açık: ekranda uyarılıyor, parolayı "Metin iste" ile sormak öneriliyor |
| G-024 | 2026-12-30 | Takvim ve kişiler makro verisi olur, HTTP ile gönderilebilir | orta | Önlem: izin isteğe bağlı, yalnız kullanan makro varken okunuyor |
| G-025 | 2026-12-30 | Makro başka makroyu silebilir veya yükleyebilir | orta | Önlem: yüklenen makrolar kapalı gelir. Silme geri alınamaz; ekranda yazıyor |

### 0.5.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-026 | 2026-12-30 | Kamera ve mikrofonla gizlice kayıt alınabilir | yüksek | Önlem: kayıt görünen bir ekrandan başlar, ses kaydında "Durdur" düğmeli bildirim ve sistemin mikrofon işareti görünür |
| G-027 | 2026-12-30 | SMS okuma ve arama kaydı izinleri çok hassas; Play Protect kurulumda uyarabilir | yüksek | Önlem: izinler yalnız kullanan makro için istenir, içerik günlüğe yazılmaz. Play Protect kapatılmaz (G-009) |
| G-028 | 2026-12-30 | Yedekten gelen uygulama kısayolu uygulamanın kapalı ekranlarını açabilir | orta | Önlem: kendi paketimize giden ve seçicili kısayollar reddediliyor |
| G-029 | 2026-12-30 | Hava durumu sorgusu konumu dışarı verir | orta | Önlem: yer yaklaşık bir kilometreye yuvarlanıyor (testli), ekranda yazıyor |
| G-030 | 2026-12-30 | SMS iletme döngüye girip ücret yazabilir | orta | Önlem: geldiği numaraya iletilmez, toplam dakikada 5 SMS sınırı geçerli |

### 0.6.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-031 | 2026-12-30 | Erişilebilirlik servisi artık ekran görüntüsü alabiliyor | yüksek | Önlem: yalnız "nokta rengi" ve "resim ara" eylemlerinde alınır, bellekte kalır, kaydedilmez ve gönderilmez |
| G-032 | 2026-12-30 | Tam ekran katman veya dokunma engeli telefonu kullanılmaz yapabilir | orta | Önlem: geri tuşu ve kapatma düğmesi, engelde süre sınırı (en çok 10 dakika) ve beş hızlı dokunuşla kaldırma |
| G-033 | 2026-12-30 | Dokunulan öğelerin yazısı okunuyor | orta | Önlem: yalnız ilgili tetikleyici varken dinlenir, şifre kutuları atlanır, günlüğe yazılmaz |
| G-034 | 2026-12-30 | Cihaz denetimleri düğmesi kilit ekranından çalışabilir | orta | Önlem: Android'in varsayılan kilit açma isteği değiştirilmedi. Cihazda sınanmadı |

### 0.7.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-035 | 2026-12-30 | Bilgisayar yardımcısı kabuk yetkisiyle komut çalıştırıyor | yüksek | Önlem: yalnız kullanıcı bilgisayardan başlatırsa çalışır, telefon yeniden başlayınca kapanır, yalnız telefonun içinden bağlanılır, her istek 192 bitlik anahtarla imzalanır ve anahtar hiç gönderilmez |
| G-036 | 2026-12-30 | HTTP sunucusu ev ağına açık ve şifresiz | orta | Önlem: yalnız tetikleyici varken açık, yerel ağ dışını reddeder, en az 8 karakterlik anahtar ister, yanlış denemeyi yavaşlatır, gövde 256 KB ile sınırlı. Aynı ağı dinleyen biri anahtarı görebilir |
| G-037 | 2026-12-30 | Web sayfası `mustafadroid://` bağlantısıyla makro başlatabilir | orta | Önlem: kodu bilmeyen başlatamaz; tahmin edilemeyecek kod uyarısı var |
| G-038 | 2026-12-30 | Bütün dosyalara erişim, silme ve taşıma | yüksek | Önlem: üzerine yazmaz, dolu klasörü silmez, depo dışına çıkamaz; izin ayrıca istenir |
| G-039 | 2026-12-30 | Pano ve sistem günlüğü okunuyor | orta | Önlem: yalnız ilgili tetikleyici varken; gizli işaretli pano metni atlanır; metin kaydedilmez, yalnız bellekte tutulur |
| G-040 | 2026-12-30 | Dışarıdan gelen metin kabuk komutuna girebilir | orta | Önlem: eylemde uyarı var; paket adları denetleniyor. Kullanıcı kendi komutuna dış metin koyarsa engellenmez |

### 0.8.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-041 | 2026-12-30 | Yapay zekâ anahtarı telefonda duruyor | yüksek | Önlem: Android'in güvenli deposundaki anahtarla şifreli; yedeğe, makroya ve günlüğe girmez; adres değişince silinir; hata iletisinde gizlenir; yönlendirme izlenmez |
| G-042 | 2026-12-30 | Metin, resim ve ekran görüntüsü yapay zekâ hizmetine gidiyor | yüksek | Önlem: yalnız kullanıcı adres ve anahtar girip eylemi eklerse; eylemde uyarı var. Ekran okunurken görünen her şey gider |
| G-043 | 2026-12-30 | Döngüye giren makro yapay zekâ faturasını şişirebilir | orta | Önlem: dakikada 10, günde 200 istek. Günlük sayaç uygulama yeniden başlayınca sıfırlanır |
| G-044 | 2026-12-30 | İnternetten tetiklemede konu adını bilen herkes makroyu başlatır | yüksek | Önlem: en az 16 karakterlik ad, eski mesajları atlama, uyarı. Sunucuyu işleten mesajı okuyabilir. Gelen metin kabuk komutuna konmamalı |
| G-045 | 2026-12-30 | Yapay zekâ asistanı telefonda makro çalıştırabilir (MCP) | yüksek | Önlem: yalnız eklenen makrolar araç olur, anahtar şart, yalnız yerel ağ, tarayıcıdan gelen istek reddedilir. Bağlantı şifresiz; aynı ağı dinleyen anahtarı görebilir |
| G-046 | 2026-12-30 | Kullanıcının JavaScript kodu | orta | Önlem: ağ, dosya ve içerik erişimi kapalı, süre sınırlı, telefona erişemez |
| G-047 | 2026-12-30 | Tasker/Locale eklentileri başka uygulamaların kodu | orta | Önlem: yalnız seçilen eklentiye gönderilir; gelen haberde durum yine o eklentiye sorulur. Eklentinin ne yaptığı denetlenemez |

### 0.9.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-048 | 2026-12-30 | Java kodu uygulamanın bütün izinleriyle çalışır | yüksek | Önlem: eylemde uyarı var; süre sınırlı; kodun içindeki sihirli metin doldurulmaz, dış metin yalnız `girdi` olarak gelir; dosyadan yüklenen makro kapalı eklenir. Kötü niyetli kod yine SMS okuyabilir, dosya silebilir; yalnız güvenilen kod yapıştırılmalı |
| G-049 | 2026-12-30 | Asistan komutu ekranı dışarıya açık | orta | Önlem: yalnız kullanan makro varken etkin. O sırada telefondaki başka bir uygulama da aynı isteği gönderebilir; önemli işler bağlanmamalı |
| G-050 | 2026-12-30 | Samsung rutin izinleri eklendi | düşük | Yalnız rutin listesini okumak ve elle başlatılan rutini çalıştırmak için kullanılır |

### 0.10.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-051 | 2026-12-30 | Telefon ve saat Bluetooth'tan istek kabul ediyor | orta | Önlem: yalnız eşleşmiş ve kendini saat (telefonda) ya da telefon (saatte) olarak tanıtan cihaz; bağlantı şifreli; ileti en çok 64 KB; 10 saniye sınırı. Telefon yalnız makroda adı geçen düğmeyi kabul eder ve yalnız böyle bir makro varken dinler. Eşleşmiş saatteki başka bir uygulama da düğmeye basabilir |
| G-052 | 2026-12-30 | Saat uygulaması ek izin istiyor | düşük | Üste çizme ve ayar yazma izni yalnız uygulama açma ve parlaklık için; verilmezse diğer işler çalışır |

### 0.11.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-053 | 2026-12-30 | Hazır makro doğrulama kodunu panoya koyuyor | orta | Kullanıcı ekler. Kod günlüğe yazılmaz, değişkeni silinir; ama panoda kalır ve ekrandaki uygulama okuyabilir |
| G-054 | 2026-12-30 | "Telefonumu bul" gizli sözünü bilen telefonu çaldırabilir | düşük | Yalnız ses ve fener; konum gönderilmez. Açıklamada sözün değiştirilmesi isteniyor |
| G-055 | 2026-12-30 | "Arayana kısa mesaj" SMS gönderir | düşük | Yalnız bildirimdeki mesaja dokununca; dakikada en çok 5 SMS sınırı geçerli |

### 0.13.0 ile eklenenler

| No | Tarih | Konu | Önem | Durum |
|---|---|---|---|---|
| G-056 | 2026-12-30 | Görüşme kaydı karşı tarafın rızası olmadan alınabilir | yüksek | Hazır makro başlarken ekranda hatırlatır, kayıt boyunca bildirim ve mikrofon işareti görünür. Kayıt telefonda kalır, gönderilmez. Mağazada yayınlanırsa Google Play kuralları yeniden okunmalı |
| G-057 | 2026-12-30 | Kilit ekranında erişilebilirlik penceresi | düşük | Yalnız kullanan makro varken, yalnız kilitliyken ve kenardaki dar şeritte; ekran içeriği okunmaz |
