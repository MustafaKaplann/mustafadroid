# Kalan özellikler

MacroDroid 6.3.6 envanterinde karşılığı işaretlenmemiş satırların gruplanmış hâli (2026-12-30, 0.10.0 sonrası). Adlar APK'daki sınıf adlarıdır; bazıları aynı özelliğin birden çok parçasıdır. Gruplama sınıf adına bakılarak yapıldı, her biri tek tek denenmedi.

| Grup | Tetikleyici | Eylem | Kısıt | Toplam |
|---|---|---|---|---|
| Ek cihaz, başka uygulama veya sunucu isteyenler | 3 | 2 | 0 | 5 |
| Eklenmesi uygun olmayanlar | 2 | 5 | 2 | 9 |
| Karşılığı zaten olanlar veya iç sınıflar | 3 | 11 | 0 | 14 |
| **Toplam** | 8 | 18 | 2 | 28 |

## Ek cihaz, başka uygulama veya sunucu isteyenler

**Kapsam dışı (Mustafa, 2026-12-30, K-016):** Wear OS saati yok, bu beşi yapılmayacak. İleride saat alınırsa Google'ın kütüphaneleri gerekir: kadran bilgisi için `androidx.wear.watchface`, saat panosu için `androidx.wear.tiles`, uyku ve egzersiz için `androidx.health`. Düşme algılamanın hangi kütüphaneyle geldiği okunan belgelerde yazmıyor.

- **Tetikleyici:** WearOSComplicationClick, WearOsActivity, WearOsFallDetected
- **Eylem:** WearOsComplication, WearOsDashboard

## Eklenmesi uygun olmayanlar

Pebble artık yaşamıyor; diğerleri root, varsayılan SMS uygulaması veya cihaz yöneticisi yetkisi ister ya da ekran kilidini zayıflatır.

- **Tetikleyici:** Pebble, FailedLogin
- **Eylem:** Pebble, PinUnlock, SetKeyguard, DisableCamera, DeleteSMS
- **Kısıt:** Pebble, IsRooted

## Karşılığı zaten olanlar veya iç sınıflar

Bizde başka adla ya da mevcut parçaların birleşimiyle yapılıyor; veya MacroDroid'in menüde görünmeyen parçası.

- **Tetikleyici:** InvokedByQuickRun, InvokedByTestActions, InvokedByTestMacro
- **Eylem:** Condition, ConfirmNext, IfConfirmedThen, ElseIfConfirmedThen, ElseParent, EndParent, Parent, Empty, FileOperation, ExpandCollapseStatusBar, SayTime
