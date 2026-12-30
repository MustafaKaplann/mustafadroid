package com.mustafadroid.app.engine

import android.app.Notification
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.mustafadroid.app.core.Event
import com.mustafadroid.app.core.Lists
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val planned = intent.getStringExtra(Engine.EXTRA_TIME)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        Engine.refresh()
        planned?.let(Engine::onAlarm)
        intent.getLongExtra(Engine.EXTRA_WATCH, 0).takeIf { it > 0 }?.let(Engine::onStopwatch)
    }
}

class BootReceiver : BroadcastReceiver() {
    private val expected = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in expected) return
        Engine.refresh()
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Engine.fire(Event("boot"))
    }
}

class MacroTile : TileService() {
    override fun onStartListening() {
        val set = Engine.store.settings.value
        qsTile?.apply { state = if (set["tile_state"] == "on") Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = set["tile_text"] ?: "mustafadroid"; updateTile() }
    }

    override fun onClick() {
        // Kilitli telefonda başkası makro çalıştıramasın.
        if (isLocked) unlockAndRun { Engine.fire(Event("tile")) } else Engine.fire(Event("tile"))
    }
}

class NotificationWatcher : NotificationListenerService() {
    private val seen = ConcurrentHashMap<String, Pair<String, Long>>()
    private val replied = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() { live = this }
    override fun onListenerDisconnected() { if (live === this) live = null }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Kendi bildirimimiz sonsuz döngü kurmasın; sürekli ve grup özeti bildirimleri de olay sayılmaz.
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val now = SystemClock.elapsedRealtime()
        // Mesajlaşma uygulamaları aynı bildirimi art arda, yanıtımızdan sonra da yeniden yayımlıyor.
        val previous = seen.put(sbn.key, "$title\n$text" to now)
        if (previous != null && previous.first == "$title\n$text" && now - previous.second < 1500) return
        if (replied[sbn.key]?.let { now - it < 5000 } == true) return
        val data = mapOf("app_package" to sbn.packageName, "app_name" to Engine.appName(sbn.packageName), "not_title" to title, "not_text" to text, "not_key" to sbn.key)
        Engine.fire(Event("notification", data))
        if (sbn.packageName in mailApps || n.category == Notification.CATEGORY_EMAIL) Engine.fire(Event("email", data))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seen.remove(sbn.key)
        if (sbn.packageName != packageName && !sbn.isOngoing && sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0)
            Engine.fire(Event("notification_removed", mapOf("app_package" to sbn.packageName, "app_name" to Engine.appName(sbn.packageName),
                "not_title" to sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                "not_text" to sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())))
        replied.entries.removeIf { SystemClock.elapsedRealtime() - it.value > 60_000 }
    }

    fun reply(key: String, text: String) {
        val sbn = activeNotifications.orEmpty().firstOrNull { it.key == key } ?: error("bildirim artık yok")
        val action = sbn.notification.actions.orEmpty().firstOrNull { a -> a.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
            ?: error("bu bildirimde yanıt kutusu yok")
        val inputs = action.remoteInputs
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, text) } })
        replied[key] = SystemClock.elapsedRealtime()
        action.actionIntent.send(this, 0, intent)
    }

    /** Her satır bir bildirim: paket, sekme, başlık ve metin. */
    fun present(): String = activeNotifications.orEmpty().filter { it.packageName != packageName }.joinToString("\n") {
        val e = it.notification.extras
        it.packageName + "\t" + "${e.getCharSequence(Notification.EXTRA_TITLE) ?: ""} ${e.getCharSequence(Notification.EXTRA_TEXT) ?: ""}".replace('\n', ' ')
    }

    private fun title(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    private fun text(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    fun list(pkg: String): String = Lists.of(activeNotifications.orEmpty().filter { it.packageName != packageName && (pkg.isBlank() || it.packageName == pkg) && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .map { mapOf("uygulama" to Engine.appName(it.packageName), "baslik" to title(it.notification), "metin" to text(it.notification)) })
    fun snoozed(): List<Pair<String, String>> = snoozedNotifications.orEmpty().map { title(it.notification) to text(it.notification) }

    fun dismiss(key: String) = cancelNotification(key)

    fun clear(pkg: String) = activeNotifications.orEmpty().filter { it.isClearable && (pkg.isBlank() || it.packageName == pkg) }.forEach { cancelNotification(it.key) }

    companion object {
        private val mailApps = setOf("com.google.android.gm", "com.samsung.android.email.provider", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail", "com.yandex.mail",
            "ch.protonmail.android", "com.fsck.k9", "net.thunderbird.android", "org.kman.AquaMail", "me.bluemail.mail", "eu.faircode.email")
        @Volatile var live: NotificationWatcher? = null
            private set
    }
}
