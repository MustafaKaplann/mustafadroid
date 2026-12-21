package com.mustafadroid.app.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.ui.MainActivity
import kotlinx.coroutines.*

/** Etkin makro varken açık kalır; yalnızca çalışırken alınabilen sistem olaylarını dinler. */
class EngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastBattery: Int? = null
    @Volatile private var lastStartId = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = Engine.batteryPercent(intent)
                    val prev = lastBattery
                    lastBattery = level
                    if (prev != null && prev != level) Engine.fire(Event("battery", mapOf("previous" to "$prev", "level" to "$level")))
                }
                Intent.ACTION_POWER_CONNECTED -> state("power", "on")
                Intent.ACTION_POWER_DISCONNECTED -> state("power", "off")
                Intent.ACTION_SCREEN_ON -> state("screen", "on")
                Intent.ACTION_SCREEN_OFF -> state("screen", "off")
                Intent.ACTION_USER_PRESENT -> state("screen", "unlocked")
                // Kayıt anında gelen eski durum yeni bir olay değildir.
                Intent.ACTION_HEADSET_PLUG -> if (!isInitialStickyBroadcast) state("headset", if (intent.getIntExtra("state", 0) == 1) "on" else "off")
            }
        }
    }

    private fun state(type: String, value: String) = Engine.fire(Event(type, mapOf("state" to value)))

    override fun onCreate() {
        super.onCreate()
        showForeground()
        registerReceiver(receiver, IntentFilter().apply {
            listOf(Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_SCREEN_ON,
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_HEADSET_PLUG).forEach(::addAction)
        })
        scope.launch { watchApps() }
        scope.launch { Engine.store.macros.collect { stopIfIdle() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        showForeground()
        stopIfIdle()
        return START_STICKY
    }

    /** Kimlikli durdurma: sırada yeni bir başlatma varsa sistem servisi kapatmaz. */
    private fun stopIfIdle() {
        if (lastStartId != 0 && Engine.store.macros.value.none { it.enabled }) stopSelf(lastStartId)
    }

    private fun showForeground() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Arka plan servisi", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("mustafadroid çalışıyor").setContentText("Makrolar olayları bekliyor").setContentIntent(open).setOngoing(true).build()
        ServiceCompat.startForeground(this, 1, n, if (android.os.Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    /** Uygulama geçişlerini, yalnızca bunu kullanan makro varsa ve ekran açıksa okur. */
    private suspend fun watchApps() {
        val usage = getSystemService(UsageStatsManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        var from = System.currentTimeMillis()
        var current = ""
        while (currentCoroutineContext().isActive) {
            delay(1500)
            val needed = Engine.store.macros.value.any { m -> m.enabled && m.triggers.any { it.enabled && it.type == "app_opened" } }
            if (!needed || !power.isInteractive || !Accesses.granted(this, Access.USAGE)) {
                from = System.currentTimeMillis()
                current = ""
                continue
            }
            val events = usage.queryEvents(from, System.currentTimeMillis()) ?: continue
            val e = UsageEvents.Event()
            while (events.getNextEvent(e)) {
                from = maxOf(from, e.timeStamp + 1)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName != current) {
                    current = e.packageName
                    Engine.fire(Event("app_opened", mapOf("app_package" to current)))
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(receiver)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object { const val CHANNEL = "service" }
}
