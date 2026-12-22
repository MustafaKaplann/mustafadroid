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

G-003 için SHA-256: `61c4a11e74ae8b812a066ab922297bcdf24d3cd44916dc87fc0d9791d0d4bc2c`
