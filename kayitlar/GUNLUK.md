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
