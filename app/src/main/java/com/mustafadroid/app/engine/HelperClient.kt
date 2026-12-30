package com.mustafadroid.app.engine

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.mustafadroid.app.core.Helper
import kotlinx.coroutines.*
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Yardımcının uygulama tarafı. */
object HelperClient {
    /** Son yoklamanın sonucu; ana iş parçacığında da okunabilir. */
    @Volatile var live = false; private set

    private fun key() = Engine.store.settings.value["helper_key"].orEmpty()

    suspend fun run(command: String, seconds: Int = 15): String {
        val k = key().ifEmpty { error("bilgisayar yardımcısı kurulmamış; İzinler ekranından kur") }
        val r = withContext(Dispatchers.IO) { runCatching { Helper.call(k, command, seconds) } }
        live = r.isSuccess
        val reply = r.getOrThrow()
        if (reply.code != 0) error(reply.text.trim().take(300).ifEmpty { "komut ${reply.code} koduyla bitti" })
        return reply.text.trim()
    }

    suspend fun check(): Boolean = (key().isNotEmpty() && runCatching { run(Helper.PING, 3) }.isSuccess).also { live = it }

    /** Betiği hazırlar ve bilgisayara yazılacak komutu döndürür. */
    fun prepare(c: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "" // Daha eskisinde başka uygulamalar bu klasöre yazabiliyor.
        if (key().isEmpty()) Engine.store.set("helper_key", Helper.newKey())
        val dir = c.getExternalFilesDir(null) ?: return ""
        val main = HelperMain::class.java.name
        File(dir, "yardimci.sh").writeText("""
            |P=${c.packageName}
            |for x in WRITE_SECURE_SETTINGS READ_LOGS DUMP; do pm grant ${'$'}P android.permission.${'$'}x && echo "Izin verildi: ${'$'}x"; done
            |pkill -f $main
            |export CLASSPATH="${'$'}(pm path ${'$'}P | head -n 1 | cut -d: -f2)"
            |setsid app_process /system/bin $main "${'$'}1" </dev/null >/dev/null 2>&1 &
            |sleep 2
            |if pgrep -f $main >/dev/null; then echo "Yardimci calisiyor"; else echo "Yardimci baslamadi"; fi
            |""".trimMargin())
        return "adb shell sh /sdcard/Android/data/${c.packageName}/files/yardimci.sh ${key()}"
    }
}

/** Bilgisayardan (adb) başlatılır ve kabuk yetkisiyle ayrı bir süreçte çalışır; telefon yeniden başlayınca kapanır. */
object HelperMain {
    @JvmStatic fun main(args: Array<String>) {
        val key = args.firstOrNull().orEmpty()
        if (key.length < 32) exitProcess(2)
        Helper.serve(Helper.loopback(), key, ::handle)
        exitProcess(0)
    }

    private fun handle(command: String, seconds: Int): Helper.Reply = when {
        command == Helper.PING -> Helper.Reply(0, "tamam")
        command.startsWith("@locale ") -> { locale(command.removePrefix("@locale ").trim()); Helper.Reply(0, "") }
        else -> shell(command, seconds)
    }

    private fun shell(command: String, seconds: Int): Helper.Reply {
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val stop = Thread { if (!runCatching { p.waitFor(seconds.toLong(), TimeUnit.SECONDS) }.getOrDefault(true)) p.destroyForcibly() }.apply { isDaemon = true; start() }
        val text = runCatching { p.inputStream.readNBytesCompat(64 * 1024).decodeToString() }.getOrDefault("")
        if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly()
        stop.join(500)
        return Helper.Reply(runCatching { p.exitValue() }.getOrDefault(0), text)
    }

    /** Sistem dili yalnız gizli bir çağrıyla değişiyor; kabuk yetkisindeki süreç bunu yapabiliyor. */
    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
    private fun locale(tag: String) {
        val l = Locale.forLanguageTag(tag)
        if (l.language.isEmpty()) error("dil kodu geçersiz: $tag")
        val service = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val type = Class.forName("android.app.IActivityManager")
        val conf = type.getMethod("getConfiguration").invoke(service) as Configuration
        val old = conf.locales
        conf.setLocales(LocaleList(l, *(0 until old.size()).map { old[it] }.filter { it != l }.toTypedArray()))
        runCatching { Configuration::class.java.getField("userSetLocale").setBoolean(conf, true) }
        try { type.getMethod("updatePersistentConfiguration", Configuration::class.java).invoke(service, conf) }
        catch (e: java.lang.reflect.InvocationTargetException) { error(e.targetException.message ?: "dil değiştirilemedi") }
    }
}
