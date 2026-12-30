package com.mustafadroid.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.R
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.HelperClient
import com.mustafadroid.app.engine.KeyBox
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.RunActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) page.value = intent.getIntExtra(EXTRA_TAB, -1)
        enableEdgeToEdge()
        setContent { AppTheme { Root(page) } }
    }

    override fun onStart() {
        super.onStart()
        Engine.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        page.value = intent.getIntExtra(EXTRA_TAB, -1)
    }

    /** "mustafadroid'i aç" eyleminin istediği sekme; -1 ise istek yok. */
    private val page = mutableStateOf(-1)

    companion object { const val EXTRA_TAB = "tab" }
}

private fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

@Composable
private fun Root(page: MutableState<Int>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(page.value) { if (page.value in 0..3) { tab = page.value; page.value = -1 } }
    // Düzenlenen makronun açılış hâli; kaydedilmemiş taslaklar da buradan açılır.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var templates by rememberSaveable { mutableStateOf(false) }
    fun edit(m: Macro) { editing = Json.encodeToString(m) }
    editing?.let { json ->
        EditorScreen(initial = remember(json) { Json.decodeFromString<Macro>(json) }, onClose = { editing = null })
        return
    }
    BackHandler(tab != 0) { tab = 0 }
    Scaffold(
        bottomBar = {
            PrimaryTabRow(tab, Modifier.navigationBarsPadding()) {
                listOf("Makrolar", "Değişken", "Günlük", "İzinler").forEachIndexed { i, t ->
                    Tab(tab == i, { tab = i }, text = { Text(t, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) })
                }
            }
        },
        floatingActionButton = { if (tab == 0) ExtendedFloatingActionButton(onClick = { edit(Macro()) }) { Text("+ Makro ekle") } },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> MacroList(onEdit = ::edit, onTemplates = { templates = true }, onAccess = { tab = 3 })
                1 -> VariableScreen()
                2 -> LogScreen()
                else -> AccessScreen()
            }
        }
    }
    if (templates) ListDialog("Hazır makrolar", Templates.all, { it.macro.name }, { templates = false }, group = { it.group }, detail = { it.description }) { templates = false; edit(it.macro) }
}

@Composable
private fun MacroList(onEdit: (Macro) -> Unit, onTemplates: () -> Unit, onAccess: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    val paused by Engine.store.paused.collectAsStateWithLifecycle()
    val settings by Engine.store.settings.collectAsStateWithLifecycle()
    var choosingMode by remember { mutableStateOf(false) }
    var settingUp by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Macro?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    val resumed = resumeCount()
    val missing = remember(macros, resumed) { macros.filter { it.enabled }.flatMap { Catalog.accesses(it) }.toSet().count { !Accesses.granted(c, it) } }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = exporting
        exporting = null
        if (uri != null && text != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }.isSuccess }
            c.say(if (ok) "Yedek kaydedildi" else "Yedek yazılamadı")
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = c.contentResolver.openInputStream(uri)!!.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > 4_000_000) error("Dosya çok büyük") }
                        out.toByteArray()
                    }
                    Backup.decode(bytes.decodeToString()).also { Engine.store.saveAll(it) }.size
                }
            }
            c.say(result.fold({ "$it makro eklendi. Hepsi kapalı; kontrol edip aç." }, { it.message ?: "Dosya okunamadı" }))
        }
    }
    fun export(list: List<Macro>, name: String) { exporting = Backup.encode(list); save.launch(name) }

    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("mustafadroid", style = MaterialTheme.typography.headlineSmall)
                    Text((if (paused) "Durduruldu" else "${macros.count { it.enabled }} makro açık") + settings["mode"]?.let { " · Mod: $it" }.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                }
                Switch(!paused, { Engine.setPaused(!it) })
                MoreMenu(listOf(
                    "Hazır makrolar" to onTemplates,
                    "Mod seç" to { choosingMode = true },
                    "Ayarlar" to { settingUp = true },
                    "Yedekle" to { if (macros.isEmpty()) c.say("Yedeklenecek makro yok") else export(macros, "mustafadroid-yedek.json") },
                    "Yedekten yükle" to { load.launch(arrayOf("*/*")) }))
            }
        }
        if (missing > 0) item {
            Card(Modifier.fillMaxWidth().clickable(onClick = onAccess), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer)) {
                Text("Açık makroların için $missing izin eksik. Vermek için dokun.", Modifier.padding(16.dp))
            }
        }
        if (macros.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Text("Henüz makro yok", style = MaterialTheme.typography.titleLarge)
                Text("Bir makro üç parçadan oluşur: ne zaman çalışacağı, ne yapacağı ve hangi şartla çalışacağı.")
                Button(onTemplates) { Text("Hazır makrolara bak") }
            }
        }
        if (macros.size > 5) item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Makro ara") }, singleLine = true) }
        val shown = macros.filter { macros.size <= 5 || it.name.contains(query.trim(), ignoreCase = true) }
        shown.groupBy { it.category.trim() }.toSortedMap().forEach { (group, members) ->
            if (group.isNotEmpty()) item(key = "g:$group") {
                val on = remember(settings) { Engine.categoryEnabled(group) }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (on) group else "$group (kapalı)", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    Switch(on, { Engine.setCategory(group, it) })
                }
            }
            items(members, key = { it.id }) { m ->
                MacroCard(m, onEdit = { onEdit(m) }, menu = listOf(
                    "Şimdi çalıştır" to { Engine.runNow(m.id, Event("manual")) },
                    "Ana ekrana kısayol koy" to { c.pinShortcut(m) },
                    "Kopyasını oluştur" to { Engine.store.save(m.duplicate("${m.name} (kopya)", enabled = false)) },
                    "Dosyaya aktar" to { export(listOf(m), "${m.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").ifBlank { "makro" }}.json") },
                    "Sil" to { deleting = m }))
            }
        }
    }
    if (choosingMode) ModeDialog(macros) { choosingMode = false }
    if (settingUp) SettingsDialog(settings) { settingUp = false }
    deleting?.let { m -> Confirm("\"${m.name}\" silinsin mi? Geri alınamaz.", "Sil", { deleting = null }) { Engine.delete(m.id); deleting = null } }
}

/** Makrolarda geçen modlar ve yazılan yeni ad. */
@Composable
private fun ModeDialog(macros: List<Macro>, onClose: () -> Unit) {
    val known = remember(macros) {
        fun List<Item>.modes(type: String) = filter { it.type == type }.map { it["name"].trim() }
        macros.flatMap { it.triggers.modes("mode") + it.actions.modes("mode_set") + it.constraints.modes("mode") }.filter { it.isNotEmpty() && '{' !in it }.distinctBy { it.lowercase() }.sorted()
    }
    var name by remember { mutableStateOf(Engine.mode()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Mod seç") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Makrolar moda göre çalışabilir, ör. Ev, İş, Araba. Aynı anda tek mod etkindir.", style = MaterialTheme.typography.bodyMedium)
                known.forEach { FilterChip(it.equals(name, ignoreCase = true), { name = it }, { Text(it) }) }
                OutlinedTextField(name, { name = it }, label = { Text("Mod adı (boş: hiçbiri)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { Engine.setMode(name.trim()); onClose() }) { Text("Tamam") } },
        dismissButton = { TextButton(onClose) { Text("Vazgeç") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(settings: Map<String, String>, onClose: () -> Unit) {
    @Composable fun choice(title: String, key: String, default: String, options: List<Pair<String, String>>) = Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (k, t) -> FilterChip((settings[key] ?: default) == k, { Engine.store.set(key, k) }, { Text(t) }) } }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ayarlar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                choice("Tema", "theme", "system", listOf("system" to "Telefona uy", "light" to "Açık", "dark" to "Koyu"))
                choice("Günlükte tutulacak satır", "log", "300", listOf("100" to "100", "300" to "300", "1000" to "1000"))
                AiSettings(settings)
            }
        },
        confirmButton = { TextButton(onClose) { Text("Kapat") } },
    )
}

/** Yapay zekâ hizmeti: adres, anahtar ve model kullanıcının. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettings(settings: Map<String, String>) {
    var format by remember { mutableStateOf(settings["ai_format"] ?: "claude") }
    var address by remember { mutableStateOf(settings["ai_address"] ?: Ai.CLAUDE) }
    var model by remember { mutableStateOf(settings["ai_model"] ?: Ai.CLAUDE_MODEL) }
    var audio by remember { mutableStateOf(settings["ai_audio"].orEmpty()) }
    var key by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val stored = settings["ai_key"] != null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Yapay zekâ", style = MaterialTheme.typography.labelLarge)
        Text("Kendi hesabının anahtarını kullanır; ücreti hizmet sana yazar. Kazara çok harcanmasın diye dakikada en çok 10, günde en çok 200 istek gönderilir.", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(format == "claude", { if (format != "claude") { format = "claude"; address = Ai.CLAUDE; model = Ai.CLAUDE_MODEL } }, { Text("Claude") })
            FilterChip(format == "openai", { if (format != "openai") { format = "openai"; address = ""; model = "" } }, { Text("OpenAI uyumlu") })
        }
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text(if (format == "claude") "Adres" else "Adres (çoğunda /v1 ile biter)") }, singleLine = true)
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
        if (format == "openai") OutlinedTextField(audio, { audio = it }, Modifier.fillMaxWidth(), label = { Text("Ses modeli (isteğe bağlı)") }, singleLine = true)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(if (stored) "Anahtar kayıtlı (değiştirmek için yaz)" else "Anahtar") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val problem = if (address.isBlank() || model.isBlank()) "Adres ve model boş olamaz" else UrlPolicy.error(address)
                if (problem != null) { status = problem; return@OutlinedButton }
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

private fun Context.pinShortcut(m: Macro) {
    val info = ShortcutInfoCompat.Builder(this, m.id).setShortLabel(m.name).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
        .setIntent(Intent(this, RunActivity::class.java).setAction(Intent.ACTION_RUN).putExtra(RunActivity.EXTRA_MACRO, m.id)).build()
    if (!runCatching { ShortcutManagerCompat.requestPinShortcut(this, info, null) }.getOrDefault(false)) say("Ana ekran uygulaman kısayol eklemeyi desteklemiyor")
}

@Composable
private fun MacroCard(m: Macro, onEdit: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
    fun titles(kind: Kind, list: List<Item>) = list.mapNotNull { Catalog.find(kind, it.type)?.title }.joinToString(", ")
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                Text(titles(Kind.TRIGGER, m.triggers), color = Kind.TRIGGER.color(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Text(titles(Kind.ACTION, m.actions), color = Kind.ACTION.color(), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                if (m.constraints.isNotEmpty()) Text(titles(Kind.CONSTRAINT, m.constraints), color = Kind.CONSTRAINT.color(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            Switch(m.enabled, { Engine.setEnabled(m.id, it) })
            MoreMenu(menu)
        }
    }
}

@Composable
private fun VariableScreen() {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Değişkenler", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = { editing = "" to "" }) { Text("+ Ekle") }
            }
            Text("Makroların not tuttuğu yer. Bir metinde {v=ad} yazarak kullanırsın. Şifre yazma, burada açık durur.", style = MaterialTheme.typography.bodyMedium)
        }
        items(vars.toSortedMap().toList(), key = { it.first }) { (name, value) ->
            Card(Modifier.fillMaxWidth().clickable { editing = name to value }) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(value.ifEmpty { "(boş)" }, maxLines = 4, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { Engine.store.removeVar(name) }) { Text("Sil") }
                }
            }
        }
    }
    editing?.let { (oldName, oldValue) ->
        var name by remember { mutableStateOf(oldName) }
        var value by remember { mutableStateOf(oldValue) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (oldName.isEmpty()) "Yeni değişken" else "Değişkeni düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Ad") }, singleLine = true, enabled = oldName.isEmpty())
                    OutlinedTextField(value, { value = it }, label = { Text("Değer") }, maxLines = 8)
                }
            },
            confirmButton = { TextButton(onClick = { Engine.store.setVar(name.trim(), value); editing = null }, enabled = name.isNotBlank() && name.none { it in "{}" }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun LogScreen() {
    val log by Engine.store.log.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Çalışma günlüğü", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = { Engine.store.clearLog() }, enabled = log.isNotEmpty()) { Text("Temizle") }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Günlükte ara, ör. hata") }, singleLine = true)
        Spacer(Modifier.height(8.dp))
        if (log.isEmpty()) Text("Henüz kayıt yok.", Modifier.padding(vertical = 16.dp))
        LazyColumn {
            items(log.filter { it.contains(query.trim(), ignoreCase = true) }) {
                Text(it, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium,
                    color = if ("hata" in it.lowercase()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                HorizontalDivider()
            }
        }
    }
}

@SuppressLint("BatteryLife") // Otomasyonun ekran kapalıyken çalışması için; kullanıcı isterse verir.
@Composable
private fun AccessScreen() {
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
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("İzinler", style = MaterialTheme.typography.headlineSmall)
            Text("Yalnızca kullandığın özelliklerin iznini ver.", style = MaterialTheme.typography.bodyMedium)
        }
        item {
            val ok = remember(tick) { NotificationManagerCompat.from(c).areNotificationsEnabled() }
            AccessRow("Bildirim gösterme", "Makro bildirimleri için.", ok, false) {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
            }
        }
        item {
            val ok = remember(tick) { c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName) }
            AccessRow("Pil kısıtlaması olmadan çalışma", "Telefonun uygulamayı arka planda kapatmasını azaltır.", ok, false) {
                c.open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${c.packageName}".toUri()))
            }
        }
        items(Access.entries.sortedByDescending { it in needed }) { a ->
            AccessRow(Accesses.title(a), Accesses.reason(a), remember(tick) { Accesses.granted(c, a) }, a in needed) { request(a) }
        }
    }
}

@Composable
private fun AccessRow(title: String, reason: String, granted: Boolean, needed: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                if (needed && !granted) Text("Açık makroların bunu kullanıyor", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (granted) Text("Verildi", color = Kind.CONSTRAINT.color()) else Button(onClick) { Text("Ver") }
        }
    }
}
