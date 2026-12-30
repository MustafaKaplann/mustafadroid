package com.mustafadroid.app.engine

import android.app.Activity
import android.app.PendingIntent
import android.app.SearchManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.view.View
import android.widget.RemoteViews
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Event

/** Bildirim düğmesi ve ana ekran aracından gelen istekler. Dışarıya kapalıdır. */
class RunReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WIDGET -> Engine.fire(Event("widget"))
            Asks.ACTION -> Asks.answered(intent)
            BUTTON -> intent.getStringExtra("macro")?.let { Engine.fire(Event("notification_button", mapOf("text" to it))) }
            MACRO -> intent.getStringExtra("macro")?.let { Engine.runNow(it, Event("button")) }
        }
    }

    companion object {
        const val WIDGET = "com.mustafadroid.app.WIDGET"
        const val BUTTON = "com.mustafadroid.app.BUTTON"
        const val MACRO = "com.mustafadroid.app.MACRO"
        fun pending(c: Context, action: String, macro: String = ""): PendingIntent = PendingIntent.getBroadcast(c, macro.hashCode(),
            Intent(c, RunReceiver::class.java).setAction(action).putExtra("macro", macro), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class MacroWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setOnClickPendingIntent(R.id.widget, RunReceiver.pending(context, RunReceiver.WIDGET))
        val text = Engine.store.settings.value["widget_text"].orEmpty()
        views.setTextViewText(R.id.widget_text, text)
        views.setViewVisibility(R.id.widget_text, if (text.isEmpty()) View.GONE else View.VISIBLE)
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            MacroWidget().onUpdate(c, m, m.getAppWidgetIds(ComponentName(c, MacroWidget::class.java)))
        }
    }
}

/** Yalnız sistem gönderebilir (BROADCAST_SMS). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION && intent.action != Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty().filterNotNull()
        if (parts.isEmpty()) return
        if (intent.action == Telephony.Sms.Intents.DATA_SMS_RECEIVED_ACTION) {
            val text = parts.joinToString("") { it.userData?.decodeToString().orEmpty() }
            Engine.fire(Event("sms_data", mapOf("sms_from" to parts[0].displayOriginatingAddress.orEmpty(), "sms_text" to text, "sms_port" to "${intent.data?.port ?: ""}")))
            return
        }
        Engine.fire(Event("sms", mapOf("sms_from" to parts[0].displayOriginatingAddress.orEmpty(), "sms_text" to parts.joinToString("") { it.displayMessageBody.orEmpty() })))
    }
}

/** Aşağıdaki iki ekran yalnız kullanan makro varken etkindir; bkz. [Entrances]. */
class NfcActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getByteArrayExtra(NfcAdapter.EXTRA_ID)?.takeIf { it.size <= 32 }?.joinToString("") { "%02X".format(it) }
        if (id != null) {
            Engine.store.addLog("NFC etiketi okundu: $id")
            Engine.fire(Event("nfc_tag", mapOf("tag" to id)))
        }
        finish()
    }
}

class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == Intent.ACTION_SEND) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(100_000)
            ?.let { Engine.fire(Event("share_text", mapOf("shared_text" to it))) }
        finish()
    }
}

/** Sesli asistanın "uygulamada ara / çal" isteği. */
class VoiceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(SearchManager.QUERY)?.trim()?.take(500)
        if (!text.isNullOrEmpty()) { Engine.store.addLog("Asistan komutu: $text"); Engine.fire(Event("voice_command", mapOf("voice_text" to text))) }
        finish()
    }
}

object Entrances {
    fun update(c: Context) {
        for ((cls, type) in listOf("NfcActivity" to "nfc_tag", "ShareActivity" to "share_text", "AssistActivity" to "assistant", "MacroControls" to "power_menu",
            "OpenFileActivity" to "file_opened", "ShareFileActivity" to "share_file", "LinkActivity" to "link_opened", "VoiceActivity" to "voice_command")) {
            if (cls == "MacroControls" && Build.VERSION.SDK_INT < 30) continue
            val state = if (Engine.uses(type)) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val name = ComponentName(c, "com.mustafadroid.app.engine.$cls")
            if (c.packageManager.getComponentEnabledSetting(name) != state) c.packageManager.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
        }
        runCatching { iconShortcuts(c) }.onFailure { Engine.store.addLog("Hata, simge menüsü: ${it.message}") }
    }

    private fun iconShortcuts(c: Context) {
        val sm = c.getSystemService(ShortcutManager::class.java)
        val old = sm.dynamicShortcuts.map { it.id }.filter { it.startsWith("icon:") }.toSet()
        val labels = Engine.items("icon_shortcut").map { it["text"].trim() }.filter { it.isNotEmpty() }.distinct().take(4)
        if (old == labels.map { "icon:$it" }.toSet()) return
        if (old.isNotEmpty()) sm.removeDynamicShortcuts(old.toList())
        if (labels.isNotEmpty()) sm.addDynamicShortcuts(labels.map {
            ShortcutInfo.Builder(c, "icon:$it").setShortLabel(it).setIcon(Icon.createWithResource(c, R.mipmap.ic_launcher))
                .setIntent(Intent(c, RunActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(RunActivity.EXTRA_ICON, it)).build()
        })
    }
}
