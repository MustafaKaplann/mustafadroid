package com.mustafadroid.app.engine

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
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

    override fun onDestroy() {
        // Cevap verildiyse bu çağrı etkisizdir.
        if (isFinishing) Prompts.answer(id, "")
        super.onDestroy()
    }
}

/** Ana ekran kısayolu. Ekran göstermeden makroyu başlatıp kapanır. */
class RunActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_MACRO)?.let { Engine.runNow(it, Event("shortcut")) }
        finish()
    }

    companion object { const val EXTRA_MACRO = "macro" }
}
