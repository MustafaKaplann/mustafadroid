package com.mustafadroid.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.R
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.RunActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) page.value = intent.getIntExtra(EXTRA_TAB, -1)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT))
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

internal fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

private val tabs = listOf("Makrolar" to Glyph.MACROS, "Değişken" to Glyph.VARIABLE, "Günlük" to Glyph.LOG, "İzinler" to Glyph.SHIELD)

@Composable
private fun Root(page: MutableState<Int>) {
    val c = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(page.value) { if (page.value in 0..3) { tab = page.value; page.value = -1 } }
    // Düzenlenen makronun açılış hâli; kaydedilmemiş taslaklar da buradan açılır.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var templates by rememberSaveable { mutableStateOf(false) }
    var settingUp by rememberSaveable { mutableStateOf(false) }
    fun edit(m: Macro) { editing = Json.encodeToString(m) }
    editing?.let { json ->
        EditorScreen(initial = remember(json) { Json.decodeFromString<Macro>(json) }, onClose = { editing = null })
        return
    }
    BackHandler(tab != 0) { tab = 0 }
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    val resumed = resumeCount()
    val missing = remember(macros, resumed, tab) { macros.filter { it.enabled }.flatMap { Catalog.accesses(it) }.toSet().count { !Accesses.granted(c, it) } }
    Scaffold(
        containerColor = palette.ground, contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = palette.surface) {
                tabs.forEachIndexed { i, (title, glyph) ->
                    NavigationBarItem(tab == i, { tab = i }, {
                        BadgedBox({ if (i == 3 && missing > 0) Badge(containerColor = palette.error, contentColor = palette.onKind) { Text("$missing") } }) { Icon(glyph.vector, null, Modifier.size(24.dp)) }
                    }, label = { Text(title, maxLines = 1, softWrap = false) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = palette.onLamp, selectedTextColor = palette.ink, indicatorColor = palette.lamp, unselectedIconColor = palette.muted, unselectedTextColor = palette.muted))
                }
            }
        },
        floatingActionButton = {
            // Liste uzayınca yazısı kalkar; altındaki kartın anahtarını daha az örter.
            val lift = FloatingActionButtonDefaults.elevation(3.dp)
            if (tab == 0 && macros.size > 2) FloatingActionButton({ edit(Macro()) }, shape = MaterialTheme.shapes.large, containerColor = palette.ink, contentColor = palette.ground, elevation = lift) { Icon(Glyph.PLUS.vector, "Makro ekle", Modifier.size(24.dp)) }
            else if (tab == 0) ExtendedFloatingActionButton({ edit(Macro()) }, shape = MaterialTheme.shapes.large, containerColor = palette.ink, contentColor = palette.ground, elevation = lift) {
                Icon(Glyph.PLUS.vector, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)); Text("Makro ekle", style = MaterialTheme.typography.titleSmall)
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> MacroList(macros, missing, onEdit = ::edit, onTemplates = { templates = true }, onSettings = { settingUp = true }, onAccess = { tab = 3 })
                1 -> VariableScreen()
                2 -> LogScreen()
                else -> AccessScreen()
            }
        }
    }
    if (templates) TemplateScreen({ templates = false }) { templates = false; edit(it) }
    if (settingUp) SettingsScreen { settingUp = false }
}

@Composable
private fun MacroList(macros: List<Macro>, missing: Int, onEdit: (Macro) -> Unit, onTemplates: () -> Unit, onSettings: () -> Unit, onAccess: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val paused by Engine.store.paused.collectAsStateWithLifecycle()
    val settings by Engine.store.settings.collectAsStateWithLifecycle()
    val live by Engine.live.collectAsStateWithLifecycle()
    var choosingMode by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Macro?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }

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

    Column {
        // Liste kayarken durum çubuğunun arkası tabela renginde kalır.
        Spacer(Modifier.fillMaxWidth().background(palette.panel).windowInsetsTopHeight(WindowInsets.safeDrawing))
        LazyColumn(contentPadding = PaddingValues(bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Board(macros, live, paused, settings, onTemplates, { choosingMode = true }, listOf(
                    Entry("Ayarlar", Glyph.SETTINGS, onSettings),
                    Entry("Mod seç", Glyph.MODE) { choosingMode = true },
                    Entry("Yedekle", Glyph.BACKUP) { if (macros.isEmpty()) c.say("Yedeklenecek makro yok") else export(macros, "mustafadroid-yedek.json") },
                    Entry("Yedekten yükle", Glyph.RESTORE) { load.launch(arrayOf("*/*")) }))
            }
            if (missing > 0) item {
                Panel(Modifier.padding(horizontal = 16.dp), onAccess) {
                    Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Icon(Glyph.WARNING.vector, null, Modifier.size(24.dp), tint = palette.error)
                        Text("Açık makroların için $missing izin eksik", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Icon(Glyph.CHEVRON_RIGHT.vector, null, Modifier.size(20.dp), tint = palette.muted)
                    }
                }
            }
            if (macros.isEmpty()) item {
                Empty(Glyph.MACROS, "Henüz makro yok", "Bir makro üç parçadan oluşur: ne zaman çalışacağı, hangi şartla çalışacağı ve ne yapacağı.") { Button(onTemplates) { Text("Hazır makrolara bak") } }
            }
            if (macros.size > 5) item { SearchField(query, "Makro ara", Modifier.padding(horizontal = 16.dp), onSign = false) { query = it } }
            val shown = macros.filter { macros.size <= 5 || it.name.contains(query.trim(), ignoreCase = true) }
            shown.groupBy { it.category.trim() }.toSortedMap().forEach { (group, members) ->
                val on = group.isEmpty() || Engine.categoryEnabled(group)
                if (group.isNotEmpty()) item(key = "g:$group") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 32.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (on) group else "$group (kapalı)", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = if (on) palette.ink else palette.muted)
                        Lamp(on) { Engine.setCategory(group, it) }
                    }
                }
                items(members, key = { it.id }) { m ->
                    MacroCard(m, m.enabled && on && !paused, m.id in live, { onEdit(m) }, listOf(
                        Entry("Şimdi çalıştır", Glyph.PLAY) { Engine.runNow(m.id, Event("manual")) },
                        Entry("Ana ekrana kısayol koy", Glyph.PIN) { c.pinShortcut(m) },
                        Entry("Kopyasını oluştur", Glyph.COPY) { Engine.store.save(m.duplicate("${m.name} (kopya)", enabled = false)) },
                        Entry("Dosyaya aktar", Glyph.BACKUP) { export(listOf(m), "${m.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").ifBlank { "makro" }}.json") },
                        Entry("Sil", Glyph.TRASH) { deleting = m }))
                }
            }
            if (macros.isNotEmpty() && shown.isEmpty()) item { Empty(Glyph.SEARCH, "Sonuç yok", "Bu adda makro bulunamadı.") }
        }
    }
    if (choosingMode) ModeDialog(macros) { choosingMode = false }
    deleting?.let { m -> Confirm("\"${m.name}\" silinsin mi? Geri alınamaz.", "Sil", { deleting = null }) { Engine.delete(m.id); deleting = null } }
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val dayAndClock = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.forLanguageTag("tr"))

/** Kalkış tabelası: ana anahtar, şu an çalışanlar ve saati belli olan sıradaki makrolar. */
@Composable
private fun Board(macros: List<Macro>, live: Set<String>, paused: Boolean, settings: Map<String, String>, onTemplates: () -> Unit, onMode: () -> Unit, menu: List<Entry>) {
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(60_000L - System.currentTimeMillis() % 60_000L + 200) } }
    val next = remember(macros, paused, settings, now) {
        Engine.active().mapNotNull { m -> Rules.nextTime(m.triggers.flatMap { it.withChildren() }, now)?.let { it to m.name } }.sortedBy { it.first }.take(3)
    }
    val running = macros.filter { it.id in live }
    CompositionLocalProvider(LocalContentColor provides palette.onPanel) {
        Column(Modifier.fillMaxWidth().background(palette.panel).padding(bottom = 18.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("mustafadroid", Modifier.weight(1f), color = palette.onPanelMuted, style = MaterialTheme.typography.labelLarge)
                GlyphButton(Glyph.TEMPLATES, "Hazır makrolar", onTemplates)
                MoreMenu(menu)
            }
            Row(Modifier.padding(start = 20.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (paused) "Hepsi durdu" else "${macros.count { it.enabled }} makro açık", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                Lamp(!paused) { Engine.setPaused(!it) }
            }
            settings["mode"]?.let {
                Row(Modifier.padding(start = 12.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onMode).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(Glyph.MODE.vector, null, Modifier.size(18.dp), tint = palette.lamp)
                    Text("Mod: $it", style = MaterialTheme.typography.labelLarge)
                }
            }
            val wide = next.any { it.first.toLocalDate() != now.toLocalDate() }
            if (running.isNotEmpty() || next.isNotEmpty()) Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp), Arrangement.spacedBy(6.dp)) {
                running.forEach { Departure("Şimdi", it.name, wide, true) }
                next.forEach { (at, name) ->
                    Departure(when (at.toLocalDate()) { now.toLocalDate() -> at.format(clock); now.toLocalDate().plusDays(1) -> "Yarın ${at.format(clock)}"; else -> at.format(dayAndClock) }, name, wide)
                }
            }
        }
    }
}

@Composable
private fun Departure(time: String, name: String, wide: Boolean, live: Boolean = false) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    // Genişlik yazının boyuna bağlı: sabit dp büyük yazıda kırpar, büyük sp değerleri ise doğrusal büyümez.
    val letter = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.fontSize.toDp() }
    Text(time, Modifier.width(letter * if (wide) 6.4f else 3.3f), color = palette.lamp, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (live) Box(Modifier.size(10.dp).background(palette.lamp, CircleShape))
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { known.forEach { Chip(it, it.equals(name, ignoreCase = true)) { name = it } } }
                Input(name, { name = it }, "Mod adı (boş: hiçbiri)")
            }
        },
        confirmButton = { TextButton(onClick = { Engine.setMode(name.trim()); onClose() }) { Text("Tamam") } },
        dismissButton = { TextButton(onClose) { Text("Vazgeç") } },
    )
}

private fun Context.pinShortcut(m: Macro) {
    val info = ShortcutInfoCompat.Builder(this, m.id).setShortLabel(m.name).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
        .setIntent(Intent(this, RunActivity::class.java).setAction(Intent.ACTION_RUN).putExtra(RunActivity.EXTRA_MACRO, m.id)).build()
    if (!runCatching { ShortcutManagerCompat.requestPinShortcut(this, info, null) }.getOrDefault(false)) say("Ana ekran uygulaman kısayol eklemeyi desteklemiyor")
}

/** Kart özetinde yer kaplamasın: tek başına iş yapmayan düzen parçaları. */
private val blocks = setOf("if", "elseif", "else", "endif", "loop", "while", "foreach", "endloop", "group", "endgroup", "label", "note")

@Composable
private fun MacroCard(m: Macro, on: Boolean, running: Boolean, onEdit: () -> Unit, menu: List<Entry>) {
    fun titles(kind: Kind, list: List<Item>) = list.filterNot { it.type in blocks }.mapNotNull { Catalog.find(kind, it.type)?.title }.distinct()
    val start = titles(Kind.TRIGGER, m.triggers); val actions = titles(Kind.ACTION, m.actions)
    Panel(Modifier.padding(horizontal = 16.dp), onEdit) {
        Row(Modifier.padding(start = 16.dp, top = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(m.name, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = if (on) palette.ink else palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Lamp(m.enabled, lit = on) { Engine.setEnabled(m.id, it) }
            MoreMenu(menu)
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
            RouteStrip(m, on, running)
            Text(start.joinToString(" veya ") + (if (start.isEmpty() || actions.isEmpty()) "" else ": ") + actions.joinToString(", "), color = palette.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
