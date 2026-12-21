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
| REA (`rea-agents`) | 7.2.0 | npm | kuruluyor |
| Android SDK (platform 36, build-tools 36.0.0, platform-tools) | - | sdkmanager | kuruluyor |

- REA, `--ignore-scripts` ile kuruluyor: paketlerin kurulum betikleri otomatik çalışmıyor.
- `rea setup` çalıştırılmadı; Claude Code ayarları değiştirilmedi.

### Kayıt düzeni (02:38)
- Mustafa'nın isteğiyle `kayitlar` klasörü kuruldu; önceki adımlar geriye dönük eklendi.
