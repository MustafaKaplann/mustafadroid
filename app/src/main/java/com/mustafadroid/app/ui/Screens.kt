package com.mustafadroid.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.BuildConfig
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.HelperClient
import com.mustafadroid.app.engine.KeyBox
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val screenPadding = PaddingValues(16.dp, 14.dp, 16.dp, 24.dp)

@Composable
private fun footPadding() = PaddingValues(16.dp, 14.dp, 16.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp)

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(4.dp, 10.dp, 4.dp, 2.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** Hazır makrolar: her biri kendi hattıyla. */
@Composable
fun TemplateScreen(onClose: () -> Unit, onPick: (Macro) -> Unit) = FullScreen(onClose) {
    val all = remember { Templates.all.map { it to it.macro }.groupBy { it.first.group } }
    Column {
        SignBar("Hazır makrolar", onClose)
        LazyColumn(contentPadding = footPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Birini seç, kendine göre değiştir. Kaydedene kadar çalışmaz.", Modifier.padding(horizontal = 4.dp), color = palette.muted) }
            all.forEach { (group, list) ->
                item { Heading(group) }
                items(list) { (t, m) ->
                    Panel(onClick = { onPick(t.macro) }) {
                        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
                            Text(m.name, style = MaterialTheme.typography.titleMedium)
                            RouteStrip(m)
                            Text(t.description, color = palette.muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(onClose: () -> Unit) = FullScreen(onClose) {
    val settings by Engine.store.settings.collectAsStateWithLifecycle()
    @Composable fun choice(key: String, default: String, options: List<Pair<String, String>>) =
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (k, t) -> Chip(t, (settings[key] ?: default) == k) { Engine.store.set(key, k) } } }
    @Composable fun part(title: String, content: @Composable () -> Unit) { Heading(title); Panel { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { content() } } }
    Column(Modifier.fillMaxSize().imePadding()) {
        SignBar("Ayarlar", onClose)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(footPadding()), Arrangement.spacedBy(8.dp)) {
            part("Tema") { choice("theme", "system", listOf("system" to "Telefona uy", "light" to "Açık", "dark" to "Koyu")) }
            part("Günlükte tutulacak satır") { choice("log", "300", listOf("100" to "100", "300" to "300", "1000" to "1000")) }
            part("Yapay zekâ") { AiSettings(settings) }
            Text("mustafadroid ${BuildConfig.VERSION_NAME}. Yazı tipleri National Park ve Barlow, SIL Open Font License ile.", Modifier.padding(4.dp, 12.dp), color = palette.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Yapay zekâ hizmeti: adres, anahtar ve model kullanıcının. */
@Composable
private fun AiSettings(settings: Map<String, String>) {
    var format by remember { mutableStateOf(settings["ai_format"] ?: "claude") }
    var address by remember { mutableStateOf(settings["ai_address"] ?: Ai.CLAUDE) }
    var model by remember { mutableStateOf(settings["ai_model"] ?: Ai.CLAUDE_MODEL) }
    var audio by remember { mutableStateOf(settings["ai_audio"].orEmpty()) }
    var key by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val stored = settings["ai_key"] != null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Kendi hesabının anahtarını kullanır; ücreti hizmet sana yazar. Kazara çok harcanmasın diye dakikada en çok 10, günde en çok 200 istek gönderilir.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Claude", format == "claude") { if (format != "claude") { format = "claude"; address = Ai.CLAUDE; model = Ai.CLAUDE_MODEL } }
            Chip("OpenAI uyumlu", format == "openai") { if (format != "openai") { format = "openai"; address = ""; model = "" } }
        }
        Input(address, { address = it }, if (format == "claude") "Adres" else "Adres (çoğunda /v1 ile biter)")
        Input(model, { model = it }, "Model")
        if (format == "openai") Input(audio, { audio = it }, "Ses modeli (isteğe bağlı)")
        Input(key, { key = it }, if (stored) "Anahtar kayıtlı (değiştirmek için yaz)" else "Anahtar", hide = PasswordVisualTransformation(), keyboard = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val problem = if (address.isBlank() || model.isBlank()) "Adres ve model boş olamaz" else UrlPolicy.error(address)
                if (problem != null) { status = problem; return@Button }
                // Eski anahtar yeni adrese gitmesin.
                val moved = address.trim() != settings["ai_address"]
                runCatching {
                    if (key.isNotBlank()) Engine.store.set("ai_key", KeyBox.seal(key.trim())) else if (moved) Engine.store.set("ai_key", "")
                    mapOf("ai_format" to format, "ai_address" to address.trim(), "ai_model" to model.trim(), "ai_audio" to audio.trim()).forEach { (k, v) -> Engine.store.set(k, v) }
                }.onSuccess { status = if (key.isBlank() && moved && stored) "Kaydedildi. Adres değiştiği için anahtarı yeniden gir." else "Kaydedildi."; key = "" }.onFailure { status = "Anahtar şifrelenemedi, kaydedilmedi." }
            }) { Text("Kaydet") }
            if (stored) TextButton(onClick = { Engine.store.set("ai_key", ""); status = "Anahtar silindi." }) { Text("Anahtarı sil") }
        }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun VariableScreen() {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    Column {
        SignBar("Değişkenler") { GlyphButton(Glyph.PLUS, "Değişken ekle") { editing = "" to "" } }
        LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (vars.isEmpty()) item { Empty(Glyph.VARIABLE, "Henüz değişken yok", "Makrolar burada not tutar. Bir metinde {v=ad} yazarak kullanırsın.") { Button({ editing = "" to "" }) { Text("Değişken ekle") } } }
            else item { Text("Bir metinde {v=ad} yazarak kullanırsın. Şifre yazma, burada açık durur.", Modifier.padding(4.dp, 0.dp, 4.dp, 4.dp), color = palette.muted) }
            items(vars.toSortedMap().toList(), key = { it.first }) { (name, value) ->
                Panel(onClick = { editing = name to value }) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                            Text(name, color = palette.muted, style = MaterialTheme.typography.labelLarge)
                            Text(value.ifEmpty { "(boş)" }, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        }
                        CompositionLocalProvider(LocalContentColor provides palette.muted) { GlyphButton(Glyph.TRASH, "$name değişkenini sil") { deleting = name } }
                    }
                }
            }
        }
    }
    deleting?.let { name -> Confirm("\"$name\" değişkeni silinsin mi?", "Sil", { deleting = null }) { Engine.store.removeVar(name); deleting = null } }
    editing?.let { (oldName, oldValue) ->
        var name by remember { mutableStateOf(oldName) }
        var value by remember { mutableStateOf(oldValue) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (oldName.isEmpty()) "Yeni değişken" else "Değişkeni düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Input(name, { name = it }, "Ad", enabled = oldName.isEmpty())
                    Input(value, { value = it }, "Değer", singleLine = false, maxLines = 8)
                }
            },
            confirmButton = { TextButton(onClick = { Engine.store.setVar(name.trim(), value); editing = null }, enabled = name.isNotBlank() && name.none { it in "{}" }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Vazgeç") } },
        )
    }
}

private class Line(val day: String, val time: String, val who: String, val text: String, val bad: Boolean)
private val lineForm = Regex("""(\d\d)\.(\d\d) (\d\d:\d\d):\d\d {2}(.*)""", RegexOption.DOT_MATCHES_ALL)

private fun line(raw: String, names: Set<String>, today: LocalDate): Line {
    val (d, m, time, text) = lineForm.matchEntire(raw)?.destructured ?: return Line("", "", "", raw, "hata" in raw.lowercase())
    val day = when ("$d.$m") {
        "%02d.%02d".format(today.dayOfMonth, today.monthValue) -> "Bugün"
        today.minusDays(1).let { "%02d.%02d".format(it.dayOfMonth, it.monthValue) } -> "Dün"
        else -> runCatching { LocalDate.of(2024, m.toInt(), d.toInt()).format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("tr"))) }.getOrDefault("$d.$m")
    }
    val who = names.firstOrNull { text.startsWith("$it: ") }.orEmpty()
    return Line(day, time, who, if (who.isEmpty()) text else text.drop(who.length + 2).replaceFirstChar { it.titlecase(Locale.forLanguageTag("tr")) }, "hata" in text.lowercase())
}

@Composable
fun LogScreen() {
    val log by Engine.store.log.collectAsStateWithLifecycle()
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var onlyBad by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val lines = remember(log, macros, query, onlyBad) {
        val names = macros.map { it.name }.filter { it.isNotBlank() }.sortedByDescending { it.length }.toSet(); val today = LocalDate.now()
        log.filter { it.contains(query.trim(), ignoreCase = true) }.map { line(it, names, today) }.filter { !onlyBad || it.bad }
    }
    Column {
        SignBar("Çalışma günlüğü", below = { SearchField(query, "Günlükte ara") { query = it } }) {
            if (log.isNotEmpty()) GlyphButton(Glyph.TRASH, "Günlüğü temizle") { clearing = true }
        }
        LazyColumn(contentPadding = screenPadding) {
            if (log.isNotEmpty()) item { Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) { Chip("Hepsi", !onlyBad) { onlyBad = false }; Chip("Hatalar", onlyBad) { onlyBad = true } } }
            if (log.isEmpty()) item { Empty(Glyph.LOG, "Henüz kayıt yok", "Bir makro çalışınca ne yaptığı burada görünür.") }
            else if (lines.isEmpty()) item { Empty(Glyph.CHECK, "Sonuç yok", if (onlyBad) "Bu aramada hata kaydı yok." else "Başka bir sözcükle dene.") }
            itemsIndexed(lines) { i, l ->
                Column {
                    if (l.day.isNotEmpty() && l.day != lines.getOrNull(i - 1)?.day) Heading(l.day, Modifier.padding(top = 4.dp, bottom = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(4.dp, 7.dp), Arrangement.spacedBy(12.dp)) {
                        Text(l.time, Modifier.width(44.dp).alignByBaseline(), color = palette.muted, style = MaterialTheme.typography.labelLarge)
                        if (l.bad) Icon(Glyph.WARNING.vector, "Hata", Modifier.padding(top = 1.dp).size(18.dp), tint = palette.error)
                        else Box(Modifier.padding(5.dp, 6.dp, 5.dp, 0.dp).size(8.dp).background(if (l.who.isEmpty()) palette.off else palette.action, CircleShape))
                        Text(buildAnnotatedString {
                            if (l.who.isNotEmpty()) { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(l.who) }; append("  ") }
                            withStyle(SpanStyle(color = if (l.bad) palette.error else if (l.who.isEmpty()) palette.ink else palette.muted)) { append(l.text) }
                        }, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    if (clearing) Confirm("Bütün günlük silinsin mi?", "Temizle", { clearing = false }) { Engine.store.clearLog(); clearing = false }
}

private class Permit(val title: String, val reason: String, val glyph: Glyph, val granted: Boolean, val needed: Boolean, val ask: () -> Unit)

@SuppressLint("BatteryLife") // Otomasyonun ekran kapalıyken çalışması için; kullanıcı isterse verir.
@Composable
fun AccessScreen() {
    val c = LocalContext.current
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    val tick = resumeCount() + refresh
    val request = rememberAccessRequest { refresh++ }
    LaunchedEffect(Unit) { if (HelperClient.check()) refresh++ }
    val needed = remember(macros) { macros.filter { it.enabled }.flatMap { Catalog.accesses(it) }.toSet() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refresh++
        if (!ok) c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    }
    val permits = remember(tick, needed) {
        listOf(
            Permit("Bildirim gösterme", "Makro bildirimleri için.", Glyph.BELL, NotificationManagerCompat.from(c).areNotificationsEnabled(), false) {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
            },
            Permit("Pil kısıtlaması olmadan çalışma", "Telefonun uygulamayı arka planda kapatmasını azaltır.", Glyph.BATTERY, c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName), false) {
                c.open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${c.packageName}".toUri()))
            },
        ) + Access.entries.map { a -> Permit(Accesses.title(a), Accesses.reason(a), a.glyph(), Accesses.granted(c, a), a in needed) { request(a) } }
    }
    val (granted, rest) = permits.partition { it.granted }
    val (waiting, others) = rest.partition { it.needed }
    Column {
        SignBar("İzinler")
        LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Yalnız kullandığın özelliklerin iznini ver. Hiçbiri zorunlu değil.", Modifier.padding(horizontal = 4.dp), color = palette.muted) }
            listOf("Açık makroların bunları bekliyor" to waiting, "Verilmeyenler" to others, "Verilenler" to granted).forEach { (title, list) ->
                if (list.isNotEmpty()) item { Heading(title) }
                items(list, key = { it.title }) { PermitRow(it) }
            }
        }
    }
}

@Composable
private fun PermitRow(p: Permit) = Panel {
    Column(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(4.dp)) {
        Row(Modifier.heightIn(min = 40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(p.glyph.vector, null, Modifier.size(24.dp), tint = if (p.granted) palette.constraint else if (p.needed) palette.error else palette.muted)
            Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (p.granted) Icon(Glyph.CHECK.vector, "Verildi", Modifier.size(24.dp), tint = palette.constraint)
            else if (p.needed) Button(p.ask) { Text("Ver") }
            else SideButton(p.ask) { Text("Ver") }
        }
        Text(p.reason, color = palette.muted, style = MaterialTheme.typography.bodySmall)
    }
}
