package com.mustafadroid.app.engine

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.EditText
import android.widget.FrameLayout
import com.mustafadroid.app.core.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Makronun kullanıcıya soru sorması: pencereyi açar, cevabı bekler. */
object Prompts {
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<String>>()

    /** Kapatılırsa ya da 10 dakika cevapsız kalırsa boş metin döner. */
    suspend fun show(context: Context, kind: String, title: String, text: String, options: List<String> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        val answer = CompletableDeferred<String>()
        waiting[id] = answer
        try {
            context.startActivity(Intent(context, PromptActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                .putExtra("id", id).putExtra("kind", kind).putExtra("title", title).putExtra("text", text)
                .putExtra("options", options.toTypedArray()))
            return withTimeoutOrNull(10 * 60_000L) { answer.await() }.orEmpty()
        } finally { waiting.remove(id) }
    }

    val open: MutableSet<Activity> = ConcurrentHashMap.newKeySet()
    fun clear() = open.forEach { a -> a.runOnUiThread { a.finish() } }

    fun isWaiting(id: String?) = id != null && waiting.containsKey(id)
    fun answer(id: String?, value: String) { id?.let { waiting[it]?.complete(value) } }
}

class PromptActivity : Activity() {
    private var id: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra("id")
        // Süreç yeniden başladıysa soran makro artık yok.
        if (!Prompts.isWaiting(id)) { finish(); return }
        Prompts.open += this
        when (intent.getStringExtra("kind")) {
            "auth" -> {
                @Suppress("DEPRECATION") // Yerine gelen pencere desen ve PIN'i her sürümde birlikte sunmuyor.
                val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(intent.getStringExtra("title"), intent.getStringExtra("text"))
                if (i == null) finish() else if (savedInstanceState == null) startActivityForResult(i, 1)
                return
            }
            "file" -> {
                if (savedInstanceState == null) runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2) }.onFailure { finish() }
                return
            }
        }
        if (intent.getStringExtra("kind") == "voice") {
            if (savedInstanceState == null) runCatching {
                startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .apply { intent.getStringExtra("text")?.takeIf { it.isNotBlank() }?.let { putExtra(RecognizerIntent.EXTRA_PROMPT, it) } }, 3)
            }.onFailure { finish() }
            return
        }
        val text = intent.getStringExtra("text").orEmpty()
        val title = intent.getStringExtra("title").orEmpty()
        val b = AlertDialog.Builder(this).setOnDismissListener { finish() }
        if (title.isNotEmpty()) b.setTitle(title)
        when (intent.getStringExtra("kind")) {
            "ask" -> b.setMessage(text)
                .setPositiveButton("Evet") { _, _ -> Prompts.answer(id, "evet") }
                .setNegativeButton("Hayır") { _, _ -> Prompts.answer(id, "hayır") }
            "input" -> {
                val edit = EditText(this)
                val pad = (24 * resources.displayMetrics.density).toInt()
                b.setMessage(text).setView(FrameLayout(this).apply { setPadding(pad, 0, pad, 0); addView(edit) })
                    .setPositiveButton("Tamam") { _, _ -> Prompts.answer(id, edit.text.toString()) }
                    .setNegativeButton("Vazgeç", null)
            }
            "choose" -> {
                val options = intent.getStringArrayExtra("options").orEmpty()
                // Liste ve mesaj aynı pencerede birlikte gösterilemiyor; soru başlığa yazılır.
                b.setTitle(text).setItems(options) { _, i -> Prompts.answer(id, options[i]) }.setNegativeButton("Vazgeç", null)
            }
            else -> b.setMessage(text).setPositiveButton("Tamam", null)
        }
        b.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result == RESULT_OK) Prompts.answer(id, if (request == 1) "evet" else if (request == 3) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty() else data?.data?.also { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }?.toString().orEmpty())
        finish()
    }

    override fun onDestroy() {
        Prompts.open -= this
        // Cevap verildiyse bu çağrı etkisizdir.
        if (isFinishing) Prompts.answer(id, "")
        super.onDestroy()
    }
}

/** Ana ekran kısayolu. Ekran göstermeden makroyu başlatıp kapanır. */
class RunActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_ICON)?.let { Engine.fire(Event("icon_shortcut", mapOf("text" to it))) }
        intent.getStringExtra(EXTRA_MACRO)?.let { Engine.runNow(it, Event("shortcut")) }
        finish()
    }

    companion object { const val EXTRA_MACRO = "macro"; const val EXTRA_ICON = "icon_text" }
}
