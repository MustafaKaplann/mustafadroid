package com.mustafadroid.app.ui

import kotlinx.coroutines.launch
import com.mustafadroid.app.engine.HelperClient
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val light = lightColorScheme(
    primary = Color(0xFF2C4A7C), secondaryContainer = Color(0xFFD9E3F6), onSecondaryContainer = Color(0xFF12233F),
    primaryContainer = Color(0xFFD9E3F6), onPrimaryContainer = Color(0xFF12233F), background = Color(0xFFF6F7FA), surface = Color(0xFFF6F7FA))
private val dark = darkColorScheme(
    primary = Color(0xFFA9C4F5), secondaryContainer = Color(0xFF2A3B5C), onSecondaryContainer = Color(0xFFDCE6FA),
    primaryContainer = Color(0xFF2A3B5C), onPrimaryContainer = Color(0xFFDCE6FA), background = Color(0xFF10141C), surface = Color(0xFF10141C))

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(if (isDark()) dark else light) {
    Surface(color = MaterialTheme.colorScheme.background, content = content)
}

/** Uygulama ayarındaki tema; seçilmemişse telefonunki. */
@Composable
fun isDark(): Boolean {
    val settings by Engine.store.settings.collectAsStateWithLifecycle()
    return when (settings["theme"]) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
}

@Composable
fun Kind.color(): Color {
    val dark = isDark()
    return when (this) {
        Kind.TRIGGER -> if (dark) Color(0xFFFF9C91) else Color(0xFFB3261E)
        Kind.ACTION -> if (dark) Color(0xFF9CC5FF) else Color(0xFF1B5FAE)
        Kind.ELEMENT -> MaterialTheme.colorScheme.primary
        Kind.CONSTRAINT -> if (dark) Color(0xFF8FDBAE) else Color(0xFF1E6B3C)
    }
}

fun Context.open(i: Intent) {
    runCatching { startActivity(i) }.onFailure { Engine.store.addLog("Ekran açılamadı: ${it.message}") }
}

/** Ekrana her dönüşte artar; izin durumu yeniden okunsun diye. */
@Composable
fun resumeCount(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    return tick
}

/** İzni sistem penceresiyle ister; reddedilirse veya izin türü gerektiriyorsa ayar ekranını açar. */
@Composable
fun rememberAccessRequest(onResult: () -> Unit): (Access) -> Unit {
    val c = LocalContext.current
    var asked by remember { mutableStateOf<Access?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val ok = result.values.any { it }
        onResult()
        asked?.takeUnless { ok }?.let { c.open(Accesses.settings(c, it)) }
    }
    var computer by remember { mutableStateOf(false) }
    if (computer) ComputerDialog { computer = false; onResult() }
    return { a ->
        val permissions = Accesses.runtime(c, a)
        if (a in Accesses.computer) computer = true else if (permissions.isEmpty()) c.open(Accesses.settings(c, a)) else { asked = a; launcher.launch(permissions.toTypedArray()) }
    }
}

/** Bilgisayardan tek komutla verilen izinler ve yardımcının başlatılması. */
@Composable
private fun ComputerDialog(onDismiss: () -> Unit) {
    val c = LocalContext.current
    val command = remember { HelperClient.prepare(c) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bilgisayardan kur") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (command.isEmpty()) Text("Android 11 ve sonrası gerekir.") else {
                    Text("1. Telefonda Geliştirici seçenekleri > USB hata ayıklama'yı aç.\n2. Telefonu USB ile bilgisayara bağla, çıkan soruya izin ver.\n3. Bilgisayarda şu komutu çalıştır:")
                    SelectionContainer { Text(command, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                    Text("Bu komut gizli ayar, sistem günlüğü ve tanıtım kipi izinlerini verir ve yardımcıyı başlatır. İzinler kalıcıdır. Yardımcı telefon yeniden başlayınca kapanır; o zaman komutu yeniden çalıştırırsın.")
                    Text("Komutun sonundaki anahtar yalnız sana aittir, kimseyle paylaşma.", style = MaterialTheme.typography.bodySmall)
                    if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = { TextButton(onClick = { scope.launch { status = if (HelperClient.check()) "Yardımcı çalışıyor." else "Yardımcıya ulaşılamadı." } }, enabled = command.isNotEmpty()) { Text("Denetle") } },
        dismissButton = {
            Row {
                TextButton(onClick = { c.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, command), null)) }, enabled = command.isNotEmpty()) { Text("Gönder") }
                TextButton(onDismiss) { Text("Kapat") }
            }
        },
    )
}

/** Kurulu uygulamalar: paket adı → görünen ad. */
@Composable
fun rememberApps(): Map<String, String> {
    val pm = LocalContext.current.packageManager
    val apps by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.IO) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        }
    }
    return apps
}

@Composable
fun <T> ListDialog(
    title: String, list: List<T>, label: (T) -> String, onDismiss: () -> Unit,
    group: (T) -> String = { "" }, detail: (T) -> String = { "" }, onPick: (T) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = list.filter { label(it).contains(query.trim(), ignoreCase = true) || group(it).contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Ara") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    shown.groupBy(group).forEach { (name, members) ->
                        if (name.isNotEmpty()) item {
                            Text(name, Modifier.padding(top = 16.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        items(members) {
                            Column(Modifier.fillMaxWidth().clickable { onPick(it) }.padding(vertical = 12.dp)) {
                                Text(label(it), style = MaterialTheme.typography.bodyLarge)
                                detail(it).takeIf { d -> d.isNotEmpty() }?.let { d -> Text(d, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                    if (shown.isEmpty()) item { Text("Sonuç yok.", Modifier.padding(vertical = 16.dp)) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
fun Confirm(text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, text = { Text(text) },
        confirmButton = { TextButton(onYes) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Vazgeç") } })
}

/** Üç noktalı menü. */
@Composable
fun MoreMenu(entries: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
        DropdownMenu(open, { open = false }) {
            entries.forEach { (title, run) -> DropdownMenuItem({ Text(title) }, { open = false; run() }) }
        }
    }
}
