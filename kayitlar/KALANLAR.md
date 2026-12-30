# Kalan özellikler

MacroDroid 6.3.6 envanterinde karşılığı işaretlenmemiş satırların gruplanmış hâli (2026-12-30, 0.3.0 sonrası). Adlar APK'daki sınıf adlarıdır; bazıları aynı özelliğin birden çok parçasıdır. Gruplama sınıf adına bakılarak yapıldı, her biri tek tek denenmedi.

| Grup | Tetikleyici | Eylem | Kısıt | Toplam |
|---|---|---|---|---|
| Akış, değişken ve mantık | 1 | 15 | 5 | 21 |
| Takvim, kişiler ve süre | 3 | 4 | 2 | 9 |
| Arama, mesaj, bildirim ve uygulamalar | 8 | 15 | 4 | 27 |
| Kamera, ses ve medya | 8 | 11 | 5 | 24 |
| Algılayıcı, ağ ve cihaz durumu | 18 | 5 | 18 | 41 |
| Ekranı okuma ve kullanma | 5 | 14 | 0 | 19 |
| Kendi ekranları, menüler ve başlatma yolları | 16 | 15 | 5 | 36 |
| Dosya, web ve bağlantı | 5 | 7 | 0 | 12 |
| Yapay zekâ, çeviri ve betik | 1 | 13 | 0 | 14 |
| Makro ve uygulama yönetimi | 6 | 15 | 5 | 26 |
| Bilgisayardan bir kez izin veya Shizuku isteyenler | 4 | 33 | 4 | 41 |
| Ek cihaz, başka uygulama veya sunucu isteyenler | 15 | 12 | 6 | 33 |
| Eklenmesi uygun olmayanlar | 2 | 5 | 2 | 9 |
| Karşılığı zaten olanlar veya iç sınıflar | 3 | 11 | 0 | 14 |
| **Toplam** | 95 | 175 | 56 | 326 |

## Akış, değişken ve mantık

Telefonda yapılabilir.

- **Tetikleyici:** TriggerGroup
- **Eylem:** ActionBlock, ActionGroup, ActionGroupEnd, ExitActionBlock, ArrayManipulation, IterateDictionary, ClearDictionaryArrayEntry, ClearVariables, JsonOutput, Goto, Mutex, MutexEnd, CancelActiveMacro, WaitUntilTrigger, EncryptDecryptText
- **Kısıt:** ConstraintGroup, CompareValue, TriggerThatInvoked, InvocationMethod, ActionBlockInvocationMethod

## Takvim, kişiler ve süre

Telefonda yapılabilir.

- **Tetikleyici:** Calendar, Stopwatch, Timer
- **Eylem:** AddCalendarEntry, GetCalendarEvents, GetContacts, StopWatch
- **Kısıt:** Calendar, StopWatch

## Arama, mesaj, bildirim ve uygulamalar

Telefonda yapılabilir.

- **Tetikleyici:** CallBased, DialNumber, SMSSent, DataSMSReceived, EmailReceived, NotificationButton, AppActivityLaunched, RecentApps
- **Eylem:** ForwardSMS, SendDataSMS, ContactViaApp, WhatsApp, ClearCallLog, OpenCallLog, SpeakerPhone, GetNotifications, RestoreNotifications, GetInstalledApps, LaunchAppActivity, LaunchShortcut, AndroidShortcuts, ShareLocation, SyncAccount
- **Kısıt:** PhoneRinging, SpeakerPhone, ApplicationInstalled, LauncherIsInForeground

## Kamera, ses ve medya

Telefonda yapılabilir.

- **Tetikleyici:** PhotoTaken, ScreenshotContent, CameraInUse, CameraFlashlight, MicrophoneRecording, MediaButtonPressed, MediaButtonV2, MediaTrackChanged
- **Eylem:** TakePicture, OpenLastPhoto, RecordVideo, RecordMicrophone, ReadSoundLevel, MuteMicrophone, SetRingtone, SetNotificationSound, SetVibrate, SetWallpaper, ShowVolumePopup
- **Kısıt:** CameraInUse, MicrophoneRecording, NotificationVolume, SpeakingText, Torch

## Algılayıcı, ağ ve cihaz durumu

Telefonda yapılabilir.

- **Tetikleyici:** ActivityRecognition, Sleep, Sensor, CellTower, CellConnectionTypeChange, SignalOnOff, SimChange, NetworkRoamingChanged, DataOnOff, DataUsed, IpAddressChange, USBTethering, BluetoothBeacon, AutoRotateChange, AutoSyncChange, AccessibilityServiceState, SystemSetting, Weather
- **Eylem:** SensorRead, GetLightLevel, GetDataUsed, WifiSSIDScan, SetLocationUpdateRate
- **Kısıt:** SensorValue, LightLevel, ProximitySensor, FaceUpDown, CellTower, SignalOnOff, IsRoaming, RoamingOnOff, DataOnOff, DataUsed, IpAddress, USBTethering, UsbDeviceConnected, WifiHotSpot, Brightness, LocationMode, SystemSetting, AccessibilityServiceState

## Ekranı okuma ve kullanma

Telefonda yapılabilir.

- **Tetikleyici:** KeyboardOpenClose, UIClick, Swipe, Toast, VolumeLongPress
- **Eylem:** CaptureNextClickXY, CheckImageOnScreen, CheckPixelColor, CheckTextInScreenshot, ReadScreenshotContents, OCR, ReadQRCode, GenerateQRCode, GetTextByViewId, GetUiLayout, LaunchAndPress, CloseApplication, KeepAwake, ForceScreenRotation

## Kendi ekranları, menüler ve başlatma yolları

Telefonda yapılabilir; en çok arayüz işi burada.

- **Tetikleyici:** CustomScene, InvokedByScene, DrawerOpenClose, InvokedByDrawer, InvokedByOverlayBar, InvokedByAnimationOverlay, InvokedByOptionDialog, FloatingTextClicked, FloatingTextShownHidden, InvokedByFloatingText, InvokedByFloatingTextLongClick, InvokedByPowerMenu, HomeButtonLongPress, AssistantActivated, PowerButtonLongPress, MacroDroidIconLongPressShortcut
- **Eylem:** CustomScene, HideScene, MacroDroidDrawer, AnimationOverlay, OverlayDialog, ClearDialog, FloatingButtonConfigure, BubbleNotification, DimScreen, BlockTouches, CreateChart, SetQuickSettingsState, ConfigureWidgetButton, RefreshWidget, AuthenticateUser
- **Kısıt:** CustomScene, DrawerState, FloatingButton, FloatingText, QuickTileState

## Dosya, web ve bağlantı

Telefonda yapılabilir.

- **Tetikleyici:** FileChanged, FileOpened, ShareFile, LinkOpened, HttpServer
- **Eylem:** FileOperationAllFiles, FileSelection, OpenFile, UploadPhoto, UDPCommand, HttpServerResponse, ConnectivityCheck

## Yapay zekâ, çeviri ve betik

Bir yapay zekâ servisi veya büyük ek kütüphane ister; ücret ve gizlilik kararı gerekir.

- **Tetikleyici:** Mcp
- **Eylem:** AiLlmQuery, ImageDescription, Proofreading, RewriteText, SummariseText, SummariseMacros, TranslateText, TranscribeAudio, VoiceInput, VoiceSearch, McpResponse, JavaScript, Java

## Makro ve uygulama yönetimi

Telefonda yapılabilir.

- **Tetikleyici:** AppEnabled, MacroDroidEnabled, MacroDroidInitialised, MacroError, ModeEnterExit, Separator
- **Eylem:** DeleteMacro, DisableTrigger, DisableCategory, DisableMacroDroid, ExportMacros, ImportMacros, ExportLog, ClearLog, OpenMacroDroidLog, MacroDroidSetting, MacroDroidNotificationText, SetMacroDroidIcon, SetNotificationBarIcon, SetMode, Separator
- **Kısıt:** AppEnabled, CategoryEnabled, TriggerEnabled, Mode, Separator

## Bilgisayardan bir kez izin veya Shizuku isteyenler

Android normal uygulamaya kapatmış. USB ile bilgisayardan verilen izinle (ADB) ya da Shizuku uygulamasıyla denenebilir; her biri telefonda ayrıca sınanmalı.

- **Tetikleyici:** ClipboardChange, Logcat, SystemLog, ShizukuStopped
- **Eylem:** AccessibilityService, AmbientDisplay, BatterySaver, DarkTheme, DayDream, DemoMode, DisplayDensity, FontScale, InvertColours, ImmersiveMode, HeadsUpNotifications, SecureSettings, SystemSetting, SetGPS, SetLocationMode, SetWifi, SetData, SetNFC, SetAirplaneMode, SetHotspot, USBTethering, BluetoothTethering, SetKeyboard, ChangeKeyboard, SetLanguage, SetDigitalAssistant, ConfigureAppNotifications, InputKeyEvent, UpdateClipboard, ShellScript, DisableApp, ClearAppData, Reboot
- **Kısıt:** AmbientDisplayState, Clipboard, ShizukuState, IsAdbHacked

## Ek cihaz, başka uygulama veya sunucu isteyenler

Akıllı saat, Android Auto, Spotify, Tasker eklentileri, Samsung Rutinler, katlanır ekran, iş profili ya da internetten tetikleme için bizim sunucumuz gerekir.

- **Tetikleyici:** AndroidWear, WearOSComplicationClick, WearOsActivity, WearOsFallDetected, WearOsWatchState, AndroidAuto, Dock, FoldAngle, FingerprintGesture, GoogleAssistant, Spotify, LocalePlugin, WebHook, WebHook2way, WorkProfile
- **Eylem:** AndroidWear, WearOsComplication, WearOsDashboard, WearOsNotification, WearOsPrompt, CarMode, EdgeLighting, CameraNotificationCircle, AllowLEDNotificationLight, SamsungRoutines, LocalePlugin, WebHook2wayResponse
- **Kısıt:** WearOsWatch, AndroidAuto, FoldAngle, WorkProfile, EdgeLightShowing, CameraCircleShowing

## Eklenmesi uygun olmayanlar

Pebble artık yaşamıyor; diğerleri root, varsayılan SMS uygulaması veya cihaz yöneticisi yetkisi ister ya da ekran kilidini zayıflatır.

- **Tetikleyici:** Pebble, FailedLogin
- **Eylem:** Pebble, PinUnlock, SetKeyguard, DisableCamera, DeleteSMS
- **Kısıt:** Pebble, IsRooted

## Karşılığı zaten olanlar veya iç sınıflar

Bizde başka adla ya da mevcut parçaların birleşimiyle yapılıyor; veya MacroDroid'in menüde görünmeyen parçası.

- **Tetikleyici:** InvokedByQuickRun, InvokedByTestActions, InvokedByTestMacro
- **Eylem:** Condition, ConfirmNext, IfConfirmedThen, ElseIfConfirmedThen, ElseParent, EndParent, Parent, Empty, FileOperation, ExpandCollapseStatusBar, SayTime
