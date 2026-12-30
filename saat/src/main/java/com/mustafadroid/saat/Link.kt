package com.mustafadroid.saat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.tts.TextToSpeech
import com.mustafadroid.ortak.WatchLink
import java.util.Locale
import kotlin.concurrent.thread

private val main = Handler(Looper.getMainLooper())

/** Süre dolunca bağlantı kapatılır; Bluetooth okuması başka türlü durdurulamıyor. */
private fun <T> BluetoothSocket.limited(ms: Long, f: (BluetoothSocket) -> T): T {
    val close = Runnable { runCatching { close() } }
    main.postDelayed(close, ms)
    try { return f(this) } finally { main.removeCallbacks(close); runCatching { close() } }
}

@SuppressLint("MissingPermission")
object Phone {
    fun allowed(c: Context) = Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    fun isPhone(d: BluetoothDevice) = d.bondState == BluetoothDevice.BOND_BONDED && d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE

    /** Telefona bir istek gönderir. Ana iş parçacığında çağrılmaz. */
    fun ask(c: Context, m: WatchLink.Message): WatchLink.Message {
        val adapter = c.getSystemService(BluetoothManager::class.java).adapter?.takeIf { it.isEnabled } ?: error("Bluetooth kapalı")
        for (d in adapter.bondedDevices.filter(::isPhone).ifEmpty { error("Eşleşmiş telefon yok") }) {
            runCatching { d.createRfcommSocketToServiceRecord(WatchLink.PHONE).limited(15_000) { it.connect(); WatchLink.write(it.outputStream, m); WatchLink.read(it.inputStream) } }.onSuccess { return it }
        }
        error("Telefona ulaşılamadı. Telefonda \"Saatteki düğme\" kullanan açık bir makro olmalı.")
    }
}

/** Telefondan gelen işleri yapar. */
@SuppressLint("MissingPermission")
class LinkService : Service() {
    @Volatile private var closed = false
    @Volatile private var server: BluetoothServerSocket? = null
    private var tts: TextToSpeech? = null
    private var ringing: Ringtone? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("link", "Telefon bağlantısı", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "link").setSmallIcon(R.drawable.ic_stat).setContentTitle("Telefonu dinliyor").setContentIntent(open).setOngoing(true).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        thread(name = "dinle", isDaemon = true) { listen() }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onDestroy() { closed = true; runCatching { server?.close() }; tts?.shutdown(); ringing?.stop(); super.onDestroy() }

    private fun listen() {
        while (!closed) {
            runCatching {
                val adapter = getSystemService(BluetoothManager::class.java).adapter
                if (adapter?.isEnabled == true) adapter.listenUsingRfcommWithServiceRecord("mustafadroid", WatchLink.WATCH).use { s ->
                    server = s
                    while (!closed) { val c = s.accept(); thread(isDaemon = true) { runCatching { c.limited(10_000, ::answer) } } }
                }
            }
            if (!closed) runCatching { Thread.sleep(30_000) }
        }
    }

    private fun answer(c: BluetoothSocket) {
        if (!Phone.isPhone(c.remoteDevice)) return
        val m = WatchLink.read(c.inputStream)
        WatchLink.write(c.outputStream, runCatching { perform(m); WatchLink.Message("ok") }.getOrElse { WatchLink.Message("error", it.message.orEmpty().take(300)) })
        Thread.sleep(300) // Hemen kapatılırsa son baytlar ulaşmayabilir.
    }

    private fun perform(m: WatchLink.Message) {
        when (m.what) {
            "vibrate" -> buzz(m.number.coerceIn(1, 10))
            "find" -> { wake(); ring(RingtoneManager.TYPE_ALARM, AudioAttributes.USAGE_ALARM, 20_000); buzz(20) }
            "sound" -> ring(RingtoneManager.TYPE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION, 10_000)
            "speak" -> speak(m.text)
            "wake" -> wake()
            "open" -> start(packageManager.getLaunchIntentForPackage(m.text) ?: error("bu uygulama saatte yok: ${m.text}"))
            "home" -> start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            "brightness" -> { setting(Settings.System.SCREEN_BRIGHTNESS_MODE, 0); setting(Settings.System.SCREEN_BRIGHTNESS, (m.number.coerceIn(1, 100) * 255 / 100).coerceAtLeast(1)) }
            "auto_on" -> setting(Settings.System.SCREEN_BRIGHTNESS_MODE, 1)
            "auto_off" -> setting(Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
            else -> error("saat uygulaması bunu bilmiyor; güncelle")
        }
    }

    private fun buzz(times: Int) = getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(LongArray(times * 2) { if (it % 2 == 0) 0L.takeIf { _ -> it == 0 } ?: 300L else 500L }, -1))

    private fun ring(type: Int, usage: Int, ms: Long) {
        val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(type)) ?: error("saatte ses yok")
        main.post {
            ringing?.stop(); ringing = r
            r.audioAttributes = AudioAttributes.Builder().setUsage(usage).build(); r.play()
            main.postDelayed({ r.stop() }, ms)
        }
    }

    private fun speak(text: String) {
        main.post {
            tts?.shutdown()
            tts = TextToSpeech(this) { status -> if (status == TextToSpeech.SUCCESS) tts?.run { language = Locale.getDefault(); speak(text, TextToSpeech.QUEUE_FLUSH, null, "telefon") } }
        }
    }

    @Suppress("DEPRECATION") // Etkinlik açmadan ekranı uyandırmanın başka yolu yok.
    private fun wake() = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "mustafadroid:uyandir").acquire(5_000)

    private fun start(i: Intent) {
        if (!Settings.canDrawOverlays(this)) error("saatte \"diğer uygulamaların üzerinde göster\" izni yok")
        wake(); startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private fun setting(key: String, value: Int) {
        if (!Settings.System.canWrite(this)) error("saatte \"sistem ayarlarını değiştir\" izni yok")
        if (!Settings.System.putInt(contentResolver, key, value)) error("ayar yazılamadı")
    }

    companion object {
        fun start(c: Context) { if (Phone.allowed(c)) c.startForegroundService(Intent(c, LinkService::class.java)) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) LinkService.start(context)
    }
}
