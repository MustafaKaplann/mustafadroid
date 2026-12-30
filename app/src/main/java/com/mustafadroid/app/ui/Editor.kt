package com.mustafadroid.app.ui

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.Plugins
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID

private val macroSaver = Saver<MutableState<Macro>, String>({ Json.encodeToString(it.value) }, { mutableStateOf(Json.decodeFromString<Macro>(it)) })

private fun Macro.list(k: Kind) = when (k) { Kind.TRIGGER -> triggers; Kind.ACTION -> actions; Kind.CONSTRAINT -> constraints; Kind.ELEMENT -> emptyList() }
private fun Macro.with(k: Kind, l: List<Item>) = when (k) {
    Kind.TRIGGER -> copy(triggers = l); Kind.ACTION -> copy(actions = l); Kind.CONSTRAINT -> copy(constraints = l); Kind.ELEMENT -> this
}

/** Blok açan eylem eklenince sonu da birlikte gelir. */
private val closers = mapOf("if" to "endif", "loop" to "endloop", "while" to "endloop", "foreach" to "endloop", "group" to "endgroup")

/** Yeni parçanın yeri: [after] boşsa listenin sonu. */
private data class Target(val kind: Kind, val after: String? = null)
private data class Editing(val target: Target, val item: Item)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(initial: Macro, onClose: () -> Unit) {
    val c = LocalContext.current
    val apps = rememberApps()
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    var draft by rememberSaveable(saver = macroSaver) { mutableStateOf(initial) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<Target?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val exists = remember { Engine.store.macros.value.any { it.id == initial.id } }
    val leave = { if (draft != initial) confirmLeave = true else onClose() }
    BackHandler { leave() }

    fun put(target: Target, item: Item) {
        val l = draft.list(target.kind)
        draft = draft.with(target.kind, if (l.any { it.id == item.id }) l.map { if (it.id == item.id) item else it } else {
            val new = listOfNotNull(item, if (target.kind == Kind.ACTION) closers[item.type]?.let { Item(it) } else null)
            val at = l.indexOfFirst { it.id == target.after }.let { if (it < 0) l.size else it + 1 }
            l.take(at) + new + l.drop(at)
        })
        error = null
    }
    fun valid(m: Macro): Boolean { error = Catalog.validate(m); return error == null }
    fun run(m: Macro) {
        if (!valid(m)) return
        Engine.test(m)
        Toast.makeText(c, "Başlatıldı. Sonuç Günlük sekmesinde.", Toast.LENGTH_SHORT).show()
    }
    val names: (FieldKind, String) -> String = { kind, v -> if (kind == FieldKind.APP) apps[v] ?: v else macros.firstOrNull { it.id == v }?.name ?: "silinmiş makro" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (exists) "Düzenle" else "Yeni makro") },
                navigationIcon = { TextButton(onClick = { leave() }) { Text("Geri") } },
                actions = {
                    TextButton(onClick = { run(draft) }) { Text("Dene") }
                    Button(onClick = { if (valid(draft)) { Engine.store.save(draft); onClose() } }, Modifier.padding(end = 8.dp)) { Text("Kaydet") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(draft.name, { draft = draft.copy(name = it); error = null }, Modifier.fillMaxWidth(), label = { Text("Makro adı") }, singleLine = true)
            OutlinedTextField(draft.category, { draft = draft.copy(category = it) }, Modifier.fillMaxWidth(), label = { Text("Grup (isteğe bağlı), ör. Ev") }, singleLine = true)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            listOf(Kind.TRIGGER, Kind.ACTION, Kind.CONSTRAINT).forEach { kind ->
                Section(kind, draft, names,
                    onAdd = { picking = Target(kind, it) }, onEdit = { editing = Editing(Target(kind), it) },
                    onChange = { draft = draft.with(kind, it); error = null },
                    onMode = { draft = draft.copy(anyConstraint = it) },
                    onTry = { item -> run(Macro("${draft.name.ifBlank { "Makro" }} (deneme)", triggers = listOf(Item("manual")), actions = listOf(item))) })
            }
            if (exists) OutlinedButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth()) { Text("Makroyu sil", color = MaterialTheme.colorScheme.error) }
        }
    }

    picking?.let { target ->
        ListDialog("${target.kind.title}: seç", Catalog.all.filter { it.kind == target.kind }, { it.title }, { picking = null }, group = { it.group }) { def ->
            picking = null
            val item = Catalog.create(def)
            if (def.fields.isEmpty() && def.accesses.isEmpty() && def.hint.isEmpty()) put(target, item) else editing = Editing(target, item)
        }
    }
    editing?.let { e -> key(e.item.id) { ItemDialog(e.target.kind, e.item, apps, macros.filter { it.id != draft.id }, { editing = null }) { put(e.target, it); editing = null } } }
    if (confirmDelete) Confirm("\"${initial.name}\" silinsin mi? Geri alınamaz.", "Sil", { confirmDelete = false }) { Engine.delete(initial.id); onClose() }
    if (confirmLeave) Confirm("Kaydedilmemiş değişiklikler silinsin mi?", "Kaydetmeden çık", { confirmLeave = false }, onClose)
}

@Composable
private fun Section(
    kind: Kind, macro: Macro, names: (FieldKind, String) -> String, onAdd: (String?) -> Unit, onEdit: (Item) -> Unit,
    onChange: (List<Item>) -> Unit, onMode: (Boolean) -> Unit, onTry: (Item) -> Unit,
) {
    val list = macro.list(kind)
    val onHeader = if (isDark()) Color(0xFF10141C) else Color.White
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().background(kind.color()).padding(start = 16.dp, end = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(kind.title, style = MaterialTheme.typography.titleMedium, color = onHeader)
            TextButton({ onAdd(null) }) { Text("+ Ekle", color = onHeader) }
        }
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
            if (list.isEmpty()) Text(when (kind) {
                Kind.TRIGGER -> "Makroyu ne başlatsın? Birden çok eklersen herhangi biri yeter."
                Kind.ACTION -> "Ne yapılsın? Sırayla çalışır."
                else -> "İsteğe bağlı: hangi şartla çalışsın?"
            }, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            if (kind == Kind.CONSTRAINT && list.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!macro.anyConstraint, { onMode(false) }, { Text("Hepsi sağlansın") })
                FilterChip(macro.anyConstraint, { onMode(true) }, { Text("Biri yeter") })
            }
            var depth = 0
            var folded by remember { mutableStateOf(emptySet<String>()) }
            var hidden = 0 // Katlanmış grubun içindeyken açık grup sayısı
            list.forEachIndexed { i, item ->
                if (hidden > 0) { if (item.type == "group") hidden++ else if (item.type == "endgroup") hidden--; return@forEachIndexed }
                val fold = kind == Kind.ACTION && item.type == "group" && item.id in folded
                if (fold) hidden = 1
                if (item.type in setOf("else", "elseif", "endif", "endloop", "endgroup")) depth = maxOf(0, depth - 1)
                if (i > 0) HorizontalDivider()
                fun move(to: Int) = onChange(list.toMutableList().apply { add(to, removeAt(i)) })
                ItemRow(kind, item, depth, names, { onEdit(item) }, buildList {
                    if (kind == Kind.ACTION) {
                        add("Altına ekle" to { onAdd(item.id) })
                        if (item.type !in Catalog.flow) add("Yalnız bunu dene" to { onTry(item.copy(enabled = true)) })
                    }
                    if (item.type == "group") add((if (fold) "Grubu aç" else "Grubu katla") to { folded = if (fold) folded - item.id else folded + item.id })
                    if (i > 0) add("Yukarı taşı" to { move(i - 1) })
                    if (i < list.lastIndex) add("Aşağı taşı" to { move(i + 1) })
                    add("Kopyala" to { onChange(list.take(i + 1) + item.copy(id = UUID.randomUUID().toString()) + list.drop(i + 1)) })
                    add((if (item.enabled) "Devre dışı bırak" else "Etkinleştir") to { onChange(list.map { if (it.id == item.id) it.copy(enabled = !it.enabled) else it }) })
                    add("Kaldır" to { onChange(list.filterNot { it.id == item.id }) })
                })
                if (!fold && item.type in setOf("if", "else", "elseif", "loop", "while", "foreach", "group")) depth++
            }
        }
    }
}

@Composable
private fun ItemRow(kind: Kind, item: Item, depth: Int, names: (FieldKind, String) -> String, onEdit: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
    val def = Catalog.find(kind, item.type)
    Row(Modifier.fillMaxWidth().padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(enabled = def != null && (def.fields.isNotEmpty() || def.hint.isNotEmpty()), onClick = onEdit).padding(vertical = 12.dp)) {
            Text((def?.title ?: "Bilinmeyen parça: ${item.type}") + if (item.enabled) "" else " (devre dışı)",
                color = if (item.enabled) Color.Unspecified else MaterialTheme.colorScheme.outline)
            Catalog.summary(kind, item, names).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3) }
        }
        MoreMenu(menu)
    }
}

@Composable
private fun ItemDialog(kind: Kind, item: Item, apps: Map<String, String>, macros: List<Macro>, onDismiss: () -> Unit, onSave: (Item) -> Unit) {
    val def = Catalog.find(kind, item.type) ?: return onDismiss()
    val c = LocalContext.current
    var params by remember { mutableStateOf(item.params) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val resumed = resumeCount()
    val request = rememberAccessRequest { refresh++ }
    val missing = remember(params, resumed, refresh) { Catalog.accesses(kind, item.copy(params = params)).filterNot { Accesses.granted(c, it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(def.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (def.hint.isNotEmpty()) Text(def.hint, style = MaterialTheme.typography.bodyMedium)
                missing.forEach { a ->
                    Text("Bu izin eksik: ${Accesses.title(a)}", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { request(a) }) { Text("İzin ver") }
                }
                def.fields.forEach { f ->
                    FieldInput(f, params[f.key].orEmpty(), apps, macros, magic = (kind == Kind.ACTION || kind == Kind.ELEMENT) && !f.isName && f.key !in MagicText.raw) { params = params + (f.key to it); error = null }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { error = Catalog.validate(def, params); if (error == null) onSave(item.copy(params = params)) }) { Text("Tamam") } },
        dismissButton = { TextButton(onDismiss) { Text("Vazgeç") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldInput(f: Field, value: String, apps: Map<String, String>, macros: List<Macro>, magic: Boolean, onChange: (String) -> Unit) {
    when (f.kind) {
        FieldKind.CHOICE -> Column {
            Text(f.label, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                f.options.forEach { (k, t) -> FilterChip(value == k, { onChange(k) }, { Text(t) }) }
            }
        }
        FieldKind.DAYS -> Column {
            Text(f.label, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Catalog.dayNames.forEachIndexed { i, t ->
                    val d = '1' + i
                    FilterChip(d in value, { onChange(if (d in value) value.replace("$d", "") else value + d) }, { Text(t) })
                }
            }
        }
        FieldKind.APP -> PickInput(f, value, "Uygulama seç", apps.toList().sortedBy { it.second.lowercase() }, onChange)
        FieldKind.PLACE -> PlaceInput(f, value, onChange)
        FieldKind.CELL -> CellInput(f, value, onChange)
        FieldKind.SOUND, FieldKind.IMAGE, FieldKind.SHORTCUT, FieldKind.FOLDER -> FileInput(f, value, onChange)
        FieldKind.PLUGIN -> PluginInput(f, value, onChange)
        FieldKind.ITEMS -> ItemsInput(f, value, apps, macros, onChange)
        FieldKind.TRIGGER_TYPE -> PickInput(f, value, "Tetikleyici seç", Catalog.all.filter { it.kind == Kind.TRIGGER }.map { it.type to it.title }, onChange)
        FieldKind.MACRO -> PickInput(f, value, "Makro seç", macros.map { it.id to it.name }, onChange)
        else -> Column {
            OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = f.kind != FieldKind.TEXT || f.isName,
                keyboardOptions = if (f.kind == FieldKind.NUMBER) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default)
            if (magic && f.kind != FieldKind.TIME) MagicPicker { onChange(value + it) }
            if (f.isName) VariablePicker(onChange)
        }
    }
}

/** Parçanın içindeki parçalar: grup, beklenen olay veya şart. */
@Composable
private fun ItemsInput(f: Field, value: String, apps: Map<String, String>, macros: List<Macro>, onChange: (String) -> Unit) {
    val list = Nested.decode(value)
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Item?>(null) }
    fun put(i: Item) = onChange(Nested.encode(if (list.any { it.id == i.id }) list.map { if (it.id == i.id) i else it } else list + i))
    val names: (FieldKind, String) -> String = { kind, v -> if (kind == FieldKind.APP) apps[v] ?: v else macros.firstOrNull { it.id == v }?.name ?: v }
    Column {
        Text(f.label, style = MaterialTheme.typography.labelLarge)
        list.forEach { i ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { editing = i }.padding(vertical = 8.dp)) {
                    Text(Catalog.find(f.of, i.type)?.title ?: i.type)
                    Catalog.summary(f.of, i, names).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                }
                TextButton(onClick = { onChange(Nested.encode(list.filterNot { it.id == i.id })) }) { Text("Kaldır") }
            }
        }
        OutlinedButton(onClick = { picking = true }) { Text("+ Ekle") }
    }
    if (picking) ListDialog("${f.of.title}: seç", Catalog.all.filter { it.kind == f.of && it.type !in setOf("trigger_group", "note", "manual") }, { it.title }, { picking = false }, group = { it.group }) { def ->
        picking = false
        val item = Catalog.create(def)
        if (def.fields.isEmpty() && def.accesses.isEmpty() && def.hint.isEmpty()) put(item) else editing = item
    }
    editing?.let { e -> key(e.id) { ItemDialog(f.of, e, apps, macros, { editing = null }) { put(it); editing = null } } }
}

@Composable
private fun CellInput(f: Field, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current
    var status by remember { mutableStateOf("") }
    val request = rememberAccessRequest { status = "" }
    Column {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(f.label) })
        TextButton(onClick = {
            if (!Accesses.foregroundLocation(c)) { request(Access.LOCATION); status = "İzin verdikten sonra yeniden dokun." }
            else {
                val now = Engine.facts.phone.cells()
                val all = (value.split(',').map { it.trim() }.filter { it.isNotEmpty() } + now).distinct()
                status = if (now.isEmpty()) "Baz istasyonu okunamadı. Konum açık olmalı." else "Şu an ${now.size} istasyon görünüyor. Aynı yerde birkaç kez dokunursan daha iyi tanır."
                onChange(all.joinToString(", "))
            }
        }) { Text("Buradaki istasyonları ekle") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

/** Sistemin seçim ekranından alınan zil sesi, resim veya uygulama kısayolu. */
@Composable
private fun FileInput(f: Field, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current
    var status by remember { mutableStateOf("") }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onSuccess { onChange(uri.toString()) }.onFailure { status = "Bu resme kalıcı erişilemiyor, başka birini seç." }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onSuccess { onChange(uri.toString()) }.onFailure { status = "Bu klasöre kalıcı erişilemiyor, başka birini seç." }
    }
    val other = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data ?: return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION") val picked = if (f.kind == FieldKind.SOUND) IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)?.toString()
            else IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)?.toUri(Intent.URI_INTENT_SCHEME)
        if (picked != null) { status = ""; onChange(picked) } else status = "Seçilen öğe kullanılamıyor."
    }
    Column {
        Text(f.label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = {
            runCatching {
                when (f.kind) {
                    FieldKind.IMAGE -> image.launch(arrayOf("image/*"))
                    FieldKind.FOLDER -> folder.launch(null)
                    FieldKind.SOUND -> other.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
                    else -> other.launch(Intent(Intent.ACTION_PICK_ACTIVITY).putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_CREATE_SHORTCUT)))
                }
            }.onFailure { status = "Telefonda seçim ekranı açılamadı." }
        }) { Text(if (value.isBlank()) "Seç" else "Seçildi, değiştir") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

/** Kurulu eklentiler; seçilince eklentinin kendi ayar ekranı açılır. */
@Composable
private fun PluginInput(f: Field, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current
    val list = remember { Plugins.list(c, f.of) }
    var open by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Plugins.Choice?>(null) }
    var status by remember { mutableStateOf("") }
    val edit = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = chosen ?: return@rememberLauncherForActivityResult
        runCatching { Plugins.chosen(c, p, f.of, r.resultCode, r.data) }.onSuccess { if (it != null) { status = ""; onChange(it) } }.onFailure { status = "Olmadı: ${it.message}" }
    }
    Column {
        Text(f.label, style = MaterialTheme.typography.labelLarge)
        if (list.isEmpty()) Text("Telefonda uygun bir eklenti kurulu değil.", style = MaterialTheme.typography.bodyMedium)
        else OutlinedButton(onClick = { open = true }) { Text(if (value.isBlank()) "Eklenti seç" else pluginTitle(value)) }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
    if (open) ListDialog("Eklenti seç", list, { it.name }, { open = false }) { p ->
        open = false; chosen = p
        runCatching { edit.launch(Plugins.edit(p, f.of, value)) }.onFailure { status = "Eklentinin ayar ekranı açılamadı." }
    }
}

@Composable
private fun PlaceInput(f: Field, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val request = rememberAccessRequest { status = "" }
    Column {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = true)
        TextButton(onClick = {
            if (!Accesses.foregroundLocation(c)) { request(Access.LOCATION); status = "İzin verdikten sonra yeniden dokun." }
            else scope.launch {
                status = "Konum alınıyor…"
                status = runCatching { onChange(Engine.facts.places.current().toString()) }.fold({ "" }, { it.message.orEmpty() })
            }
        }) { Text("Şu an bulunduğum yeri kullan") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

/** Pil, saat, bildirim metni veya değişken gibi çalışırken dolan değerler. */
@Composable
private fun MagicPicker(onPick: (String) -> Unit) {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("+ Değer ekle") }
    if (open) ListDialog("Değer ekle", vars.keys.sorted().map { "v=$it" to it } + MagicText.known, { it.second }, { open = false },
        group = { if (it.first.startsWith("v=")) "Değişkenlerin" else "Telefondan ve olaydan" }, detail = { "{${it.first}}" }) { open = false; onPick("{${it.first}}") }
}

@Composable
private fun VariablePicker(onPick: (String) -> Unit) {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    if (vars.isEmpty()) return
    TextButton(onClick = { open = true }) { Text("Var olanlardan seç") }
    if (open) ListDialog("Değişken seç", vars.keys.sorted(), { it }, { open = false }) { open = false; onPick(it) }
}

@Composable
private fun PickInput(f: Field, value: String, title: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(f.label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { open = true }) { Text(if (value.isBlank()) title else options.firstOrNull { it.first == value }?.second ?: value) }
            if (value.isNotBlank() && !f.required) TextButton(onClick = { onChange("") }) { Text("Temizle") }
        }
    }
    if (open) ListDialog(title, options, { it.second }, { open = false }) { open = false; onChange(it.first) }
}
