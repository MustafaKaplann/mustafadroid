# Kalan özellikler

MacroDroid 6.3.6 envanterinde karşılığı işaretlenmemiş satırların gruplanmış hâli (2026-12-30, 0.8.0 sonrası). Adlar APK'daki sınıf adlarıdır; bazıları aynı özelliğin birden çok parçasıdır. Gruplama sınıf adına bakılarak yapıldı, her biri tek tek denenmedi.

| Grup | Tetikleyici | Eylem | Kısıt | Toplam |
|---|---|---|---|---|
| Yapay zekâ, çeviri ve betik | 0 | 1 | 0 | 1 |
| Bilgisayardan bir kez izin veya Shizuku isteyenler | 0 | 1 | 0 | 1 |
| Ek cihaz, başka uygulama veya sunucu isteyenler | 5 | 4 | 0 | 9 |
| Eklenmesi uygun olmayanlar | 2 | 5 | 2 | 9 |
| Karşılığı zaten olanlar veya iç sınıflar | 3 | 11 | 0 | 14 |
| **Toplam** | 10 | 22 | 2 | 34 |

## Yapay zekâ, çeviri ve betik

Bir yapay zekâ servisi veya büyük ek kütüphane ister; ücret ve gizlilik kararı gerekir.

- **Eylem:** Java

## Bilgisayardan bir kez izin veya Shizuku isteyenler

Android normal uygulamaya kapatmış. USB ile bilgisayardan verilen izinle (ADB) ya da Shizuku uygulamasıyla denenebilir; her biri telefonda ayrıca sınanmalı.

- **Eylem:** ImmersiveMode

## Ek cihaz, başka uygulama veya sunucu isteyenler

Akıllı saat, Android Auto, Spotify, Tasker eklentileri, Samsung Rutinler, katlanır ekran, iş profili ya da internetten tetikleme için bizim sunucumuz gerekir.

- **Tetikleyici:** AndroidWear, WearOSComplicationClick, WearOsActivity, WearOsFallDetected, GoogleAssistant
- **Eylem:** AndroidWear, WearOsComplication, WearOsDashboard, SamsungRoutines

## Eklenmesi uygun olmayanlar

Pebble artık yaşamıyor; diğerleri root, varsayılan SMS uygulaması veya cihaz yöneticisi yetkisi ister ya da ekran kilidini zayıflatır.

- **Tetikleyici:** Pebble, FailedLogin
- **Eylem:** Pebble, PinUnlock, SetKeyguard, DisableCamera, DeleteSMS
- **Kısıt:** Pebble, IsRooted

## Karşılığı zaten olanlar veya iç sınıflar

Bizde başka adla ya da mevcut parçaların birleşimiyle yapılıyor; veya MacroDroid'in menüde görünmeyen parçası.

- **Tetikleyici:** InvokedByQuickRun, InvokedByTestActions, InvokedByTestMacro
- **Eylem:** Condition, ConfirmNext, IfConfirmedThen, ElseIfConfirmedThen, ElseParent, EndParent, Parent, Empty, FileOperation, ExpandCollapseStatusBar, SayTime
