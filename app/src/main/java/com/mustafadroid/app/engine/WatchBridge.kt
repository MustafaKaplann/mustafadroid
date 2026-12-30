package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Event
import com.mustafadroid.ortak.WatchLink
import kotlinx.coroutines.*

/** Saatteki mustafadroid uygulamasıyla eşleşmiş Bluetooth üzerinden konuşur; internet veya Google hizmeti kullanmaz. */
@SuppressLint("MissingPermission") // İzin her yolda önce denetleniyor.
class WatchBridge(private val context: Context, private val scope: CoroutineScope) {
    private var job: Job? = null
    @Volatile private var server: BluetoothServerSocket? = null

    /** Yalnız "Saatteki düğme" kullanan makro varken dinler. */
    @Synchronized fun update(on: Boolean) {
        if (on == (job != null)) return
        if (on) job = scope.launch(Dispatchers.IO) { listen() } else { job?.cancel(); job = null; runCatching { server?.close() }; server = null }
    }

    private suspend fun listen() {
        while (currentCoroutineContext().isActive) {
            try {
                val adapter = context.getSystemService(BluetoothManager::class.java).adapter
                if (adapter?.isEnabled == true) adapter.listenUsingRfcommWithServiceRecord("mustafadroid", WatchLink.PHONE).use { s ->
                    server = s
                    while (currentCoroutineContext().isActive) { val c = s.accept(); scope.launch(Dispatchers.IO) { answer(c) } }
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Bluetooth kapandı; aşağıda yeniden denenir. */ }
            delay(30_000)
        }
    }

    private suspend fun answer(c: BluetoothSocket) = guarded(c, 10_000) {
        if (!isWatch(c.remoteDevice)) return@guarded
        val m = WatchLink.read(c.inputStream)
        val names = Engine.items("watch_button").map { it["text"].trim() }.filter { it.isNotEmpty() }.distinct()
        WatchLink.write(c.outputStream, when {
            m.what == "list" -> WatchLink.Message("ok", list = names.take(50))
            m.what == "press" && m.text in names -> { Engine.fire(Event("watch_button", mapOf("text" to m.text))); WatchLink.Message("ok") }
            else -> WatchLink.Message("error", "bu düğme artık yok")
        })
        // Hemen kapatılırsa son baytlar saate ulaşmayabilir.
        delay(300)
    }

    companion object {
        private fun isWatch(d: BluetoothDevice) = d.bondState == BluetoothDevice.BOND_BONDED && d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE

        /** Okuma iptal edilemediği için süre dolunca bağlantı kapatılır. */
        private suspend fun guarded(s: BluetoothSocket, ms: Long, f: suspend () -> Unit) = coroutineScope {
            val timer = launch(Dispatchers.IO) { delay(ms); runCatching { s.close() } }
            try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { } finally { timer.cancel(); runCatching { s.close() } }
        }

        suspend fun send(c: Context, m: WatchLink.Message) = withContext(Dispatchers.IO) {
            if (!Accesses.granted(c, Access.BLUETOOTH)) error("Yakındaki cihazlar izni verilmemiş")
            val adapter = c.getSystemService(BluetoothManager::class.java).adapter?.takeIf { it.isEnabled } ?: error("Bluetooth kapalı")
            val watches = adapter.bondedDevices.filter(::isWatch).ifEmpty { error("eşleşmiş bir saat yok") }
            var reply: WatchLink.Message? = null
            for (w in watches) {
                val s = w.createRfcommSocketToServiceRecord(WatchLink.WATCH)
                guarded(s, 15_000) { s.connect(); WatchLink.write(s.outputStream, m); reply = WatchLink.read(s.inputStream) }
                if (reply != null) break
            }
            val r = reply ?: error("saate ulaşılamadı; saatte mustafadroid kurulu ve bir kez açılmış olmalı")
            if (r.what != "ok") error("saat: ${r.text.ifBlank { "yapılamadı" }}")
        }
    }
}
