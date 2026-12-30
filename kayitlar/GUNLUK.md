# Proje günlüğü

Yapılan her iş buraya tarih sırasıyla yazılır: ne yapıldı, neden, sonuç ne oldu. Başarısız denemeler de yazılır. En yeni kayıt en alttadır.

Diğer kayıtlar: [KARARLAR](KARARLAR.md) · [GUVENLIK](GUVENLIK.md) · [INCELEMELER](INCELEMELER.md)

## 2026-12-22

### Ön araştırma (02:22 öncesi ve sonrası)
- MacroDroid'in ne olduğu araştırıldı. Ayrıntı: INCELEMELER, I-001.
- Play Store sayfası okunamadı (boş geldi, Chrome eklentisi bağlı değildi). Resmî wiki otomatik erişimi reddetti (HTTP 403), zorlanmadı.

### Proje başlangıcı (02:29 sonrası)
- Masaüstünde `mustafadroid` klasörü açıldı.
- `macrodroidAPK/MacroDroid.apk` dosyasının yalnızca içerik listesine bakıldı. Ayrıntı: INCELEMELER, I-002.
- REA deposunun belgeleri okundu; kurulum öncesi gereksinimler çıkarıldı. Ayrıntı: INCELEMELER, I-003.
- Mustafa, Kotlin'i, indirme listesini ve Android SDK lisansının kabulünü onayladı (02:35).

### Araç kurulumu (02:35 sonrası)
Hepsi `C:\Users\Mustafa\mustafadroid-tools` altında; bilgisayardaki mevcut Node ve Java kurulumuna dokunulmadı.

| Araç | Sürüm | Doğrulama | Durum |
|---|---|---|---|
| Node | 24.24.0 | SHA-256 tuttu | açıldı, çalışıyor |
| JDK (Adoptium) | 21.0.13.1 | SHA-256 tuttu | açıldı, çalışıyor |
| JADX eklentisi | 0.8.0 | SHA-256, REA belgesindeki değerle tuttu | indirildi |
| Android komut satırı araçları | 17093898 | SHA-1 tuttu | açıldı |
| REA (`rea-agents`) | 7.2.0 | npm | kuruldu |
| Android SDK (platform 36, build-tools 36.0.0, platform-tools) | - | sdkmanager | kuruldu |

- REA, `--ignore-scripts` ile kuruluyor: paketlerin kurulum betikleri otomatik çalışmıyor.
- `rea setup` çalıştırılmadı; Claude Code ayarları değiştirilmedi.

### Kayıt düzeni (02:38)
- Mustafa'nın isteğiyle `kayitlar` klasörü kuruldu; önceki adımlar geriye dönük eklendi.

### Kurulumun tamamlanması (02:38 sonrası)
- İlk SDK denemesinde platform ve build-tools kurulmadı: Windows komut satırı paket adındaki `;` işaretini ayraç saydı. Adlar dosyadan okutularak çözüldü.
- Gradle 9.9.4 indirildi, SHA-256 tuttu.
- GitHub'da gizli repo açıldı. Commit'lerde kişisel e-posta yerine GitHub'ın noreply adresi kullanılıyor.

### APK incelemesi
- Manifest REA ile, imza `apksigner` ile, sınıf adları dex dosyalarından okundu. Ayrıntı: INCELEMELER, I-004 ve OZELLIK-ENVANTERI.

### Sürüm 0.1.0
- **Çekirdek** (`core`): makro modeli, özellik kataloğu, zaman/kısıt kuralları, eylem yürütücüsü (eğer/değilse, tekrar, bekleme, değişken), sihirli metin.
- **Cihaz tarafı** (`engine`): ön plan servisi, kesin alarm, bildirim dinleyici, uygulama açılışı takibi, eylemler, kayıt dosyaları.
- **Ekranlar** (`ui`): makro listesi, düzenleyici, günlük, izinler.
- **Kapsam:** 8 tetikleyici, 20 eylem (akış kontrolü dahil), 5 kısıt.

### Derleme ve kontroller
1. İlk derleme: 14/14 test geçti; lint 1 hata, 13 uyarı verdi. Hata yalnızca yerel `local.properties` dosyasındaki yol yazımıydı.
2. Kod yeniden okununca üç sorun bulundu ve düzeltildi:
   - Servisi dışarıdan durdurmak, başlatmayla yarışıp çökmeye yol açabilirdi. Servis artık kendini kapatıyor.
   - Çalışan makro durdurulamıyordu. Makroyu kapatmak veya silmek artık onu durduruyor.
   - Bildirim metni adresin yapısını değiştirebilirdi (GUVENLIK, G-006).
3. Son derleme: 15/15 test geçti, lint hatası yok. Kalan 8 uyarı "daha yeni sürüm var" türünden; SDK 36 ile uyum için sürümler bilerek sabit.

- **Çıktı:** `cikti/mustafadroid-0.1.0.apk` (repoya yüklenmez), SHA-256 `0ffd5504b238dfbe67dadb7f21f9ed3cfecd60ad7a977e7a061d51ffc4a070db`
- **Yapılmadı:** Uygulama henüz hiçbir telefonda veya emülatörde çalıştırılmadı. Testler yalnızca çekirdeği kapsıyor; servis, eylemler ve ekranlar cihazda denenmeli.

### Telefona kurulum denemesi (03:02)
- Mustafa APK'yı kuramadı: telefon zararlı yazılım uyarısı verdi, "yine de yükle" seçeneği çıkmadı.
- APK'nın izinleri yeniden okundu: SMS ve erişilebilirlik yok, bildirim okuma servisi var. Ayrıntı: GUVENLIK, G-009.
- Sıradaki deneme: telefonu kabloyla bağlayıp `adb` ile kurmak. Şu an bağlı cihaz yok.

### Kabloyla kurulum denemesi (03:47 sonrası)
- Cihaz: Samsung Galaxy M31s (SM-M317F), Android 12 (API 31).
- İlk iki denemede telefon USB iznini vermemişti; izin sonra geldi.
- İki kurulum denemesi de zaman aşımına uğradı (100 sn ve 45 sn). Play Protect izin verdi; iki oturum da telefonun kurulum servisinde %90'da kaldı.
- Aynı anda ölçülen: sistem yükü 17-22, sistem sürecinin belleği 157/159 MB, depolama %99 dolu (1,9 GB boş). Takılmanın nedeni büyük olasılıkla bu; kanıtlanmadı.
- Sıradaki adım: telefonu yeniden başlatıp tekrar denemek.

## 2026-12-30

### Kurulum
- Mustafa 0.1.0'ı telefonuna kurduğunu ve çok eksik bulduğunu söyledi. Hangi yolla kurduğu ve %90'da takılmanın nedeni kaydedilmedi.

### Sürüm 0.2.0 (02:46'de derlendi)
- **Sayılar:** tetikleyici 8'den 29'a, eylem 20'den 56'ya, kısıt 5'ten 22'ye çıktı.
- **Tetikleyiciler:** Wi-Fi, internet, Bluetooth cihazı, uçak modu, konum, pil tasarrufu, telefon açılışı, koyu tema, ekran yönü, zil modu, Rahatsız Etmeyin, müzik, sallama, çevirme, yakınlık, uygulamadan çıkış, uygulama kurma/silme, arama, elle/kısayol, hızlı ayar kutucuğu, değişken.
- **Eylemler:** pencere (mesaj, evet/hayır, metin, liste), müzik denetimi, ses çalma, Rahatsız Etmeyin, ekran ayarları, Bluetooth, arama, e-posta, paylaşma, alarm, geri sayım, bildirime yanıt, hesaplama, metin işleme, JSON, rastgele sayı, "değilse eğer", şartlı tekrar, tekrardan çıkma, başka makroyu çalıştırma.
- **Kısıtlar:** 17 yeni kısıt; "hepsi" veya "biri yeter" seçimi.
- **Ekranlar:** gruplu ve aranabilir parça listesi, Değişkenler sekmesi, 9 hazır makro, yedekleme ve geri yükleme, ana anahtar, eksik izin uyarısı, araya ekleme, tek eylemi deneme, ana ekran kısayolu.
- **Düzeltilen hata:** "0 kez tekrarla" içeriği bir kez çalıştırıyordu.

### Kontroller
- 30/30 test geçti, lint hatası yok (8 sürüm uyarısı, bilerek sabit). Kataloğun her tetikleyici ve kısıtı testle, her eylemi kod taramasıyla karşılıklı bulundu.
- İmza 0.1.0 ile aynı; üstüne kurulabilir. SHA-256 `7ab8b4c7ddde94d8fa9761cef5b2427a4f8acdf73d6b963e7cbbe917dfea6821`
- **Yapılmadı:** 0.2.0 hiçbir cihazda çalıştırılmadı. Yeni ekranlar, algılayıcılar, pencereler ve bildirim yanıtı telefonda denenmeli.
- APK Drive'daki `mustafadroid` klasörüne kopyalandı (K-009).

### 0.2.0 cihaz denemesi (02:52-02:53)
- Mustafa 0.2.0'ı kurup denedi, sorun olmadığını söyledi. Gönderdiği günlükte "Sallayınca fener" 02:52:53'ten itibaren art arda çalışıp hatasız bitiyor; 0.1.0'ın kayıtları da duruyor (üstüne kurulum veriyi korudu).
- Görüntüde "Değişkenler" sekmesinin adı kesiliyordu; "Değişken" yapıldı.

### Sürüm 0.3.0 (03:04'de tamamlandı)
- **Sayılar:** tetikleyici 29'dan 52'ye, eylem 56'dan 75'e, kısıt 22'den 39'a çıktı.
- **Tetikleyiciler:** SMS, yere varma/ayrılma, gün doğumu/batımı, ayın günü, tek tarih, Wi-Fi adı, NFC ve NFC etiketi, USB, erişim noktası, VPN, pil sıcaklığı, ışık, ses tuşu, güç tuşuna art arda basma, ekranda metin, ekran koruyucu, bildirim kapanması, metin paylaşma, başka uygulamadan yayın, ana ekran aracı, yüzen düğme, makro bitince, makro açılıp kapanınca, giden arama.
- **Eylemler:** ekrana dokunma, kaydırma, yazıya dokunma, kutuya yazma, ekranı okuma, yazı bekleme, sistem tuşları ve ekran görüntüsü, SMS, aramayı açma/kapatma, dosya yazma/okuma/silme, ekran üstü yazı, konum, eşitleme, Intent, uygulama kapatma; bildirime düğme; başka makronun bitmesini bekleme.
- **Kontroller:** 38/38 test, lint hatası yok (9 uyarı). Her eylemin, tetikleyici olayının ve kısıt durumunun kod karşılığı taramayla doğrulandı. Gün doğumu hesabı İstanbul için 5 dakika payla sınandı.
- **Yapılmadı:** 0.3.0 cihazda çalıştırılmadı.
- SHA-256 `1a6fe3b34e2b0663e691f516eccab75b84a9b1e784639460d47384087a3e0828`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### 0.3.0 cihaz denemesi (03:20'de bildirildi)
- Mustafa 0.3.0'ı kurup denedi: çalışıyor, sorun yok. Hangi parçaları denediğini tek tek belirtmedi.
- Kalan 326 envanter satırı gruplandı: `KALANLAR.md`.

### Sürüm 0.4.0 (03:55'de tamamlandı)
- **İstek (Mustafa):** kalanlar listesindeki "telefonda yapılabilecekler" (215) ve "ek bir şey isteyenler" (88) yapılacak.
- **Sayılar:** 59 tetikleyici, 108 eylem, 50 kısıt.
- **Akış ve değişken:** tetikleyici grubu, kısıt grubu, "şu olana kadar bekle", eylem grubu, her biri için tekrar, etiket ve etikete git, sonuç döndürme ve değer verme, kilit, liste ve sözlük, parolayla şifreleme, "Eğer" içinde kısıt.
- **Takvim, kişiler, süre:** takvim tetikleyicisi, kısıtı, okuma ve ekleme; kişileri okuma; kronometre.
- **Yönetim:** modlar, makro gruplarını kapatma, tetikleyiciyi kapatma, hata tetikleyicisi, makro yedekleme ve yükleme, günlük dosyası, tema, sabit bildirim yazısı ve simgesi, uygulama simgesi.
- MacroDroid'in "TimerTrigger" sınıfı bizdeki "Belirli saatte" sayıldı (sınıf adından çıkarım).
- Uygulama simgesi değişebilsin diye asıl ekranın adı `HomeActivity` oldu; ana ekrandaki simge silinmesin diye varsayılan takma ad eski adı (`MainActivity`) taşıyor.
- **Kontroller:** 51/51 test, lint hatası yok; her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.4.0 cihazda çalıştırılmadı.
- SHA-256 `bc0da68c8948a0ae54e85eecc1fc024a9e5d527d3cdbb13521ee69e5c1f8ae28`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.5.0 (04:09'de tamamlandı)
- **Sayılar:** 89 tetikleyici, 139 eylem, 76 kısıt.
- **Arama ve mesaj:** arayana göre tetikleme, gönderilen ve veri SMS'i, SMS iletme, WhatsApp mesajı, sohbet açma, arama kaydı, e-posta bildirimi, bildirimleri okuma ve erteleme, sabit bildirime düğme.
- **Kamera ve ses:** fotoğraf, video, ses kaydı, ses düzeyi, duvar kâğıdı, zil sesi; çekilen fotoğraf, ekran görüntüsü, kulaklık düğmesi ve çalan şarkı tetikleyicileri.
- **Algılayıcı ve ağ:** yürüme/koşma/araç ve uyku tahmini, hava durumu, baz istasyonu, mobil ağ, SIM, dolaşım, veri kullanımı, IP, Bluetooth yayını, sistem ayarı.
- **Bilinen sınırlar:** kamera ve mikrofon için kısa süre ekran açılır; ertelenen bildirim yalnız kopya olarak gösterilebilir (Android geri getirmeye izin vermiyor); yoklamayla izlenen durumlar telefon uykudayken geç fark edilir; hareket ve uyku tahmindir.
- Hava durumu için open-meteo.com kullanıldı: anahtar ve hesap istemiyor.
- **Kontroller:** 56/56 test, lint hatası yok; her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.5.0 cihazda çalıştırılmadı.
- SHA-256 `89d7fd8ebe7dea52eb028631e100ca18242d1c0e1e137dd84fb53970038339a3`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.6.0 (04:17'de tamamlandı)
- **Sayılar:** 102 tetikleyici, 165 eylem, 81 kısıt.
- **Ekranı kullanma:** klavye, dokunma, toast, ses tuşuna uzun basma ve kenardan kaydırma tetikleyicileri; nokta rengi, ekranda resim arama, öğe okuma, ekran yapısı, uygulamayı zorla durdurma, ekranı açık tutma, yön zorlama.
- **Kendi ekranları:** yazı, düğme, yazı kutusu, anahtar, kaydırıcı, resim ve ilerleme çubuğundan kurulan ekranlar; çekmece, çubuk, animasyon, balon, karartma, dokunma engeli, grafik, karekod oluşturma, kimlik doğrulama.
- **Başlatma yolları:** cihaz denetimleri, asistan tuşu, simge menüsü; kutucuk ve araç yazısı.
- Karekod üretici kütüphanesiz yazıldı; farklı uzunlukta 5 karekod OpenCV ile okunup metni aynı çıktı.
- **Bekleyen:** OCR, ekran görüntüsünde metin arama ve karekod okuma ek kütüphane istiyor; indirme için Mustafa'nın izni gerekiyor.
- **Kontroller:** 59/59 test, lint hatası yok; her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.6.0 cihazda çalıştırılmadı.
- SHA-256 `f53c1fc22f91b4109f621b65606629a7c26aa7e8645a55a1659f71f88cfca4ae`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.7.0 (04:26'de tamamlandı)
- **Sayılar:** 110 tetikleyici, 190 eylem, 85 kısıt.
- **Dosya ve web:** klasör izleme, dosyayı açınca/paylaşınca, `mustafadroid://calistir/KOD` bağlantısı, ev ağından HTTP isteği ve yanıtı, bütün dosyalarda işlem, dosya yükleme, UDP, bağlantı denetimi.
- **Sistem ayarları:** koyu tema, pil tasarrufu, konum, yazı boyutu, klavye, asistan, tanıtım kipi, herhangi bir gizli ayar; Wi-Fi, mobil veri, NFC, uçak modu ve benzeri anahtarlar.
- **Bilgisayar yardımcısı:** Shizuku yerine kendi yardımcımız. İzinler ekranındaki tek `adb` komutu gizli izinleri verir ve yardımcıyı başlatır. Tuşa basma, ekran yoğunluğu, dil, uygulamayı devre dışı bırakma, veri silme, bildirim kapatma, yeniden başlatma bununla çalışır. Kütüphane indirilmedi.
- **Pano:** kopyalama tetikleyicisi, panoyu okuma ve kısıtı.
- **Yapılamayan:** Tam ekran kipi (ImmersiveMode); Android 11'den beri bu ayar kaldırıldı.
- **Kontroller:** 62/62 test, lint hatası yok; her parçanın kod karşılığı tarandı. Yardımcının imza denetimi testle doğrulandı.
- **Yapılmadı:** 0.7.0 cihazda çalıştırılmadı. Yardımcı, hızlı ayar anahtarları ve gizli ayarlar en çok telefona bağlı parçalar; önce bunlar denenmeli.
- SHA-256 `1b9a5c6ecd3bae0f396e260f1dbf8722e00b40ada253fca34fa4586d1d76b460`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.8.0 (05:48'de tamamlandı)
- **Sayılar:** 119 tetikleyici, 208 eylem, 91 kısıt.
- **Yapay zekâ:** soru sorma, özet, çeviri, yeniden yazma, düzeltme, resmi anlatma, resimdeki ve ekrandaki yazıyı okuma, sesi yazıya dökme, makroyu anlatma. Claude veya OpenAI uyumlu bir adres; anahtar, adres ve model Ayarlar'dan girilir. Hiçbir hesap açılmadı, hiçbir istek gönderilmedi.
- **Karekod okuma:** kendi okuyucumuz, telefonda çalışır. OpenCV ile üretilen 139 resimde (133 karekod: düz, ters renkli, döndürülmüş, eğik ve gürültülü; 6 boş) hepsi doğru. Gerçek fotoğrafla denenmedi.
- **JavaScript:** ağa ve dosyalara kapalı bir sayfada, süre sınırıyla.
- **MCP:** bilgisayardaki yapay zekâ asistanı makroyu araç olarak çağırabilir. Güncel sürüm 2026-07-28 ve eski `initialize` düzeni; ikisi de yalnız birim testle denendi, gerçek bir asistanla denenmedi.
- **İnternetten tetikleme:** ntfy konusu üzerinden, hesapsız; yanıt ayrı konuya yazılır. Satır biçimi ntfy.sh'in gerçek yanıtıyla karşılaştırıldı.
- **Eklentiler:** Tasker/Locale eklentileri tetikleyici ve eylem olarak.
- **Ek cihaz:** Android Auto, dok, iş profili, akıllı saat bağlantısı, Spotify, parmak iziyle kaydırma, katlanır ekran açısı, araba modu, bildirim LED'i, kenar ışığı, kamera halkası, düğmeli soru bildirimi.
- **MacroDroid'den farklı olanlar:** Ekrandan ve resimden yazı okuma (OCR) internetten, kullanıcının anahtarıyla çalışır; çevrimdışısı için kütüphane indirmek gerekir. Saat bildirimi ve sorusu ayrı bir saat uygulamasıyla değil, telefonun bildirimi saatte göründüğü için çalışır.
- **Yapılamayan (11):** Saatte çalışan uygulama isteyenler (AndroidWear tetikleyici ve eylem, WearOSComplicationClick, WearOsActivity, WearOsFallDetected, WearOsComplication, WearOsDashboard); dışarıya açık yolu olmayan GoogleAssistant ve SamsungRoutines; kütüphane isteyen Java; Android 11'de kaldırılan ImmersiveMode.
- **Kontroller:** 70/70 test, lint hatası yok, her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.8.0 cihazda çalıştırılmadı.
- SHA-256 `0e942ad18865872505abc4961a65bf5f7b957305fd2d55324ef5bba06c5a1e7a`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.9.0 (05:59'de tamamlandı)
- **Sayılar:** 120 tetikleyici, 211 eylem, 91 kısıt.
- **Düzeltme:** 0.8.0 kaydında 11 özelliğe "yapılamayan" denmişti. MacroDroid'in kendi şeması okununca dördünün yazılabildiği görüldü ve bu sürümde eklendi. Kalan 7'si de imkânsız değil; saatte çalışan ayrı bir uygulama ve kütüphane indirme izni istiyor.
- **Java kodu:** Kütüphanesiz, kendi yazdığımız yorumlayıcı. Değişken, koşul, döngü, metot, dizi, lambda, arayüzden isimsiz sınıf, try/catch ve Android sınıfları. Sınıf tanımlama ve soyut sınıftan türetme (örneğin BroadcastReceiver) yok. MacroDroid'in BeanShell'iyle birebir aynı değildir.
- **Tam ekran kipi:** Yalnız Android 10 ve öncesinde çalışır; ayar Android 11'de kaldırıldı. Mustafa'nın telefonunda (Android 12) çalışmaz.
- **Samsung rutini:** Belgesiz arayüz. Adlar ve alanlar MacroDroid'in Samsung'a yaptığı çağrılardan öğrenildi, kod kendimizin. Samsung yeni sürümlerde kapattı; Android 12'de çalışıp çalışmadığı denenmeli.
- **Asistan sesli komutu:** Google'ın "uygulamada ara" ve "çal" istekleri dinlenir. MacroDroid'in şeması kendi asistan tetikleyicisinin çoğu yeni cihazda artık çalışmadığını yazıyor; bizimkinin çalıştığı da doğrulanmadı.
- **Kontroller:** 77/77 test (7'si Java yorumlayıcısı için), lint hatası yok, her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.9.0 cihazda çalıştırılmadı.
- SHA-256 `f6c1dc4b4e4b9f6a6174c8cb5a5a0d1d384d08c4a0f1145c3701e73c07c2d1db`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Sürüm 0.10.0 (06:04'de tamamlandı)
- **Sayılar:** 121 tetikleyici, 212 eylem, 91 kısıt; ayrıca Wear OS saat uygulaması (`mustafadroid-saat.apk`).
- **Saat uygulaması:** Telefondaki "Saatteki düğme" makrolarını düğme olarak gösterir. Telefondan gelen işleri yapar: titreşim, saatimi bul, sesli okuma, ses, ekranı uyandırma, uygulama açma, kadrana dönme, parlaklık. Eşleşmiş Bluetooth ile konuşur; Google kütüphanesi kullanmaz, hiçbir şey indirilmedi (derleme `--offline` ile yapıldı).
- **MacroDroid'den eksik:** Düğmelere simge seçme ve saatin uygulama listesindeki kutucuk yok. Saatin Wi-Fi'sini açma, MacroDroid'de de yalnız eski saatlerde çalıştığı için eklenmedi.
- **Kalan 5:** Kadran bilgisi (yazma ve dokunma), saat panosu, adım/uyku/egzersiz olayları, düşme algılama. Okunan resmî belgelerde yalnız kütüphaneli yol anlatılıyor.
- **Kontroller:** 78/78 test, iki uygulamada da lint hatası yok, her parçanın kod karşılığı tarandı.
- **Yapılmadı:** Telefon ve saat uygulaması cihazda çalıştırılmadı; Bluetooth bağlantısı gerçek bir saatle denenmedi.
- SHA-256 `2ea3401c96613b737b0f90666776917fee90add5bd39693da35c49459ed17d7e`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### Hedef listelerin kapanışı (2026-12-30)
- Mustafa'nın saati olmadığı için kalan 5 saat özelliği kapsam dışı bırakıldı (K-016). Kod değişmedi, yeni sürüm çıkmadı.
- Sıradaki: 0.10.0'ın telefonda denenmesi. Telefonda denenen son sürüm hâlâ 0.3.0.

### Sürüm 0.11.0 (06:39'de tamamlandı)
- **İstek (Mustafa):** Uygulamaya işe yarar, mantıklı, yaratıcı makrolar; sayısına Claude karar versin.
- **10 yeni hazır makro** (toplam 19, artık gruplu): Doğrulama kodunu kopyala, Arabam nerede?, Arayana kısa mesaj, Sen karar ver, Unutulan feneri kapat, Şarj bekçisi, Telefonumu bul, Odak 25 + 5, Günlük uygulama süresi, Uyku zamanlayıcısı. Kendiliğinden eklenmez; "Hazır makrolar" listesinden seçilip kaydedilir.
- **Düzeltme:** "Ses çal" eylemindeki alarm sesi zil kanalından çalıyordu, sessizdeki telefonda duyulmazdı. Artık alarm kanalından çalıyor.
- **Düzeltme:** Makroda arayan numara kullanılıyorsa Arama kaydı izni de isteniyor; önceden numara sessizce boş kalırdı.
- **Kontroller:** 85/85 test (7'si yeni makroları sahte olaylarla baştan sona çalıştırıyor), lint hatası yok, her parçanın kod karşılığı tarandı.
- **Yapılmadı:** 0.11.0 cihazda çalıştırılmadı.
- SHA-256 `90e641fefc36a6745a9d21c24bfaa5a5aeb7520b2c86697a1b382142481d73c9`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.

### CLAUDE.md koda göre güncellendi (2026-12-30)
- Dosya 0.3.0 dönemini anlatıyordu. Saat modülü, `ortak/`, eylem sınıflarının sırası, iç içe parçalar, alarm yolu, bilgisayar yardımcısı, dışa açık girişler ve kütüphane izni eklendi; "tek modül" ve K-010 hedefi düzeltildi.
- Kod değişmedi. Tek test komutu çalıştırıldı ve geçti; tam kontrol çalıştırılmadı.

### Sürüm 0.12.0: sıfırdan tasarım (2026-12-30, 07:12'de tamamlandı)
- **İstek (Mustafa):** Uygulamanın tasarımı sıfırdan yapılsın; tasarım ve yaratıcılık tamamen Claude'da. Gemini (Antigravity CLI) ve alt ajan kullanımına izin verdi.
- **Fikir:** Makro bir metro hattı (K-019). Tetikleyici kırmızı daire, kısıt içi boş yeşil daire, eylem mavi köşeli durak. Sarı yalnız açık, seçili veya çalışan şeyde kullanılır; tabeladaki saatler de sarıdır.
- **Ana ekran:** Üstte "kalkış tabelası": kaç makro açık, şu an çalışan ve sıradaki zamanlı makrolar. Her kartta makronun küçük hattı; çalışırken üstünden sarı bir tren geçer. Hepsi durdurulunca kartlar söner.
- **Düzenleyici:** Tetikleyiciler, kısıtlar ve eylemler çalışma sırasıyla tek bir dikey hatta. Eğer, tekrar ve grup içleri yan hatta ayrılır. Hata iletisi üstte sabit durur; önceden liste kaydırılmışken görünmezdi.
- **Seçme ve ayar ekranları:** Parçalar grup kutucuklarında, arama ile. Ayar formu tam ekran; yüzde için kaydırıcı, saat ve tarih için seçici, günler için daireler.
- **Diğer:** Değişkenler ve Günlük temizlemede onay, günlükte güne göre gruplama ve hata süzgeci, izinlerde "makroların bunları bekliyor" bölümü, yeni uygulama simgesi, açık ve koyu tema.
- **İkonlar:** 158 ikon kendimiz çizdik (K-002); kataloğun 431 parçasının hepsinin karşılığı var. İkonları bir alt ajan çizdi, ekranda kontrol edildi.
- **İndirme yok:** Yazı tipleri bilgisayarda zaten vardı; yeni kütüphane eklenmedi, derleme `--offline`.
- **Kod:** `Dialogs` yaklaşımı yerine aynı pencerede tam ekran katmanlar. `Engine.live` çalışan makroları bildirir. Kart özetinde birim yazar ("50 saniye").
- **Yolda düzeltilenler:** Durum çubuğu boşluğunun iki kez eklenmesi, büyük yazı boyutunda saatlerin kırpılması ("07:3"), tek eylemi "Bekle" olan makronun özetinde eylemin görünmemesi, durdurulmuşken anahtarların sarı kalması.
- **Kontroller:** 86/86 test, lint hatası yok. LDPlayer emülatöründe (Android 9) gezildi: bütün sekmeler, seçme ve ayar ekranları, makro kurma, kaydetme, çalıştırma, parça devre dışı bırakma, iki tema, 1,3 kat yazı, yatay ekran. Çökme görülmedi.
- **Denenmedi:** Mustafa'nın telefonu ve Android 10 sonrası. Ekran üstü pencere, metin baloncuğu ve sahne renkleri değişti ama ekranda görülmedi. Tarih seçici, eklenti, resim ve harita alanları tek tek açılmadı. Saat uygulamasının görünümü değişmedi.
- **Not:** LDPlayer, kurulumdan hemen sonra açılan uygulamayı bir kez kendisi kapattı (günlükte "remove task"); uygulama çökmesi değildi.
- SHA-256 `37a6e76f96dace1e6a6e4dd80a9628ee0ce8c187afaad6cb146b59d5b8a0cdb0`. İmza 0.11.0 ile aynı.
- Drive'daki `mustafadroid.apk` bu sürümle değiştirildi; buluta ulaştığı doğrulandı.

### Sürüm 0.13.0: mağazadan gelen ilk fikirler (2026-12-30)
- **İstek (Mustafa):** MacroDroid mağazasında beğendiği makroların aynısı bizde olsun. İlk istekler: telefon görüşmesi kaydı ve kilit ekranında kaydırarak şarkı değiştirme (şablon 393). Telefonunda "Aramaları kaydet" özelliği yok (kendi beyanı).
- **Ses kaydet:** "Görüşme bitince dur", ses kaynağı seçimi (mikrofon, sesli komut, internet görüşmesi, telefon hattı), dosya adı ve en yüksek ses düzeyini değişkene yazma eklendi; süre sınırı 1 saatten 3 saate çıktı. Kayıt tamamen sessizse günlüğe yazılır.
- **Kenardan kaydırınca:** "Yalnız kilit ekranında" seçeneği. Şerit erişilebilirlik penceresidir, kilit açılınca kalkar. Eski kayıtlar değişmeden çalışır.
- **3 yeni hazır makro** (toplam 22, "Müzik ve arama" grubu): Kilit ekranında şarkı değiştir, Arama kaydı denemesi, Görüşmeyi kaydet.
- **Kontroller:** 88/88 test, lint hatası yok. LDPlayer'da (Android 9) şerit kilit ekranında göründü, sağ ve sol kaydırma doğru algılandı, kilit açılınca kalktı; çökme yok. Emülatör eski hâline getirildi.
- **Denenmedi:** Ses kaydı ve görüşme kaydı hiç çalıştırılmadı (Android 10 ister). Şarkının gerçekten değiştiği de müzikle denenmedi. Mustafa'nın telefonunda karşı tarafın duyulup duyulmadığı bilinmiyor; "Arama kaydı denemesi" bunu ölçmek için.
- **Şablon 270 (YouTube indirici):** Videoyu makro indirmiyor; kopyalanan bağlantıyı y2mate.com'da açıyor. O site Ekim 2025'te IFPI tarafından kapatıldı. Bizde yapılmadı.
- SHA-256 `65ba4c54134b7430285e9cad1f4496b2eb83d54fdb584f314e8d6dd258648716`. Drive'daki `mustafadroid.apk` bu sürümle değiştirildi.
