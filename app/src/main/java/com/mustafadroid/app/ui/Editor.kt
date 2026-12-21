package com.mustafadroid.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Composable
fun Kind.color(): Color {
    val dark = isSystemInDarkTheme()
    return when (this) {
        Kind.TRIGGER -> if (dark) Color(0xFFFF9C91) else Color(0xFFB3261E)
        Kind.ACTION -> if (dark) Color(0xFF9CC5FF) else Color(0xFF1B5FAE)
        Kind.CONSTRAINT -> if (dark) Color(0xFF8FDBAE) else Color(0xFF1E6B3C)
    }
}

fun Context.open(i: Intent) {
    runCatching { startActivity(i) }.onFailure { Engine.store.addLog("Ayar ekranı açılamadı: ${it.message}") }
}

private val macroSaver = Saver<MutableState<Macro>, String>({ Json.encodeToString(it.value) }, { mutableStateOf(Json.decodeFromString<Macro>(it)) })

private fun Macro.list(k: Kind) = when (k) { Kind.TRIGGER -> triggers; Kind.ACTION -> actions; Kind.CONSTRAINT -> constraints }
private fun Macro.with(k: Kind, l: List<Item>) = when (k) {
    Kind.TRIGGER -> copy(triggers = l); Kind.ACTION -> copy(actions = l); Kind.CONSTRAINT -> copy(constraints = l)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(initial: Macro, onClose: () -> Unit) {
    var draft by rememberSaveable(saver = macroSaver) { mutableStateOf(initial) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<Kind?>(null) }
    var editing by remember { mutableStateOf<Pair<Kind, Item>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val exists = remember { Engine.store.macros.value.any { it.id == initial.id } }
    val leave = { if (draft != initial) confirmLeave = true else onClose() }
    BackHandler { leave() }

    fun put(kind: Kind, item: Item) {
        val l = draft.list(kind)
        draft = draft.with(kind, if (l.any { it.id == item.id }) l.map { if (it.id == item.id) item else it } else l + item)
        error = null
    }
    fun valid(): Boolean { error = Catalog.validate(draft); return error == null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (exists) "Makroyu düzenle" else "Yeni makro") },
                navigationIcon = { TextButton(onClick = { leave() }) { Text("Geri") } },
                actions = {
                    TextButton(onClick = { if (valid()) Engine.test(draft) }) { Text("Dene") }
                    TextButton(onClick = { if (valid()) { Engine.store.save(draft); onClose() } }) { Text("Kaydet") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(draft.name, { draft = draft.copy(name = it); error = null }, Modifier.fillMaxWidth(), label = { Text("Makro adı") }, singleLine = true)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Kind.entries.forEach { kind ->
                Section(kind, draft.list(kind), onAdd = { picking = kind }, onEdit = { editing = kind to it }, onChange = { draft = draft.with(kind, it); error = null })
            }
            if (exists) OutlinedButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth()) { Text("Makroyu sil", color = MaterialTheme.colorScheme.error) }
        }
    }

    picking?.let { kind ->
        ListDialog("${kind.title} listesi", Catalog.all.filter { it.kind == kind }, { it.title }, { picking = null }) { def ->
            picking = null
            val item = Catalog.create(def)
            if (def.fields.isEmpty()) put(kind, item) else editing = kind to item
        }
    }
    editing?.let { (kind, item) -> key(item.id) { ItemDialog(kind, item, { editing = null }) { put(kind, it); editing = null } } }
    if (confirmDelete) Confirm("\"${initial.name}\" silinsin mi? Geri alınamaz.", "Sil", { confirmDelete = false }) { Engine.delete(initial.id); onClose() }
    if (confirmLeave) Confirm("Kaydedilmemiş değişiklikler silinsin mi?", "Kaydetmeden çık", { confirmLeave = false }, onClose)
}

@Composable
private fun Section(kind: Kind, list: List<Item>, onAdd: () -> Unit, onEdit: (Item) -> Unit, onChange: (List<Item>) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(kind.title, style = MaterialTheme.typography.titleMedium, color = kind.color())
                TextButton(onAdd) { Text("+ Ekle") }
            }
            if (list.isEmpty()) Text(if (kind == Kind.CONSTRAINT) "İsteğe bağlı. Hepsi sağlanınca makro çalışır." else "Henüz eklenmedi.", style = MaterialTheme.typography.bodyMedium)
            var depth = 0
            list.forEachIndexed { i, item ->
                if (item.type in setOf("else", "endif", "endloop")) depth = maxOf(0, depth - 1)
                ItemRow(kind, item, depth, canUp = i > 0, onEdit = { onEdit(item) },
                    onUp = { onChange(list.toMutableList().apply { add(i - 1, removeAt(i)) }) },
                    onToggle = { onChange(list.map { if (it.id == item.id) it.copy(enabled = !it.enabled) else it }) },
                    onDelete = { onChange(list.filterNot { it.id == item.id }) })
                if (item.type in setOf("if", "else", "loop")) depth++
            }
        }
    }
}

@Composable
private fun ItemRow(kind: Kind, item: Item, depth: Int, canUp: Boolean, onEdit: () -> Unit, onUp: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val def = Catalog.find(kind, item.type)
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(enabled = def?.fields?.isNotEmpty() == true, onClick = onEdit).padding(vertical = 12.dp)) {
            Text((def?.title ?: item.type) + if (item.enabled) "" else " (kapalı)")
            Catalog.summary(kind, item).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
        }
        Box {
            TextButton(onClick = { menu = true }) { Text("Seçenek") }
            DropdownMenu(menu, { menu = false }) {
                if (canUp) DropdownMenuItem({ Text("Yukarı taşı") }, { menu = false; onUp() })
                DropdownMenuItem({ Text(if (item.enabled) "Kapat" else "Aç") }, { menu = false; onToggle() })
                DropdownMenuItem({ Text("Kaldır") }, { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun ItemDialog(kind: Kind, item: Item, onDismiss: () -> Unit, onSave: (Item) -> Unit) {
    val def = Catalog.find(kind, item.type) ?: return onDismiss()
    val c = LocalContext.current
    var params by remember { mutableStateOf(item.params) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(def.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                def.access?.takeUnless { Accesses.granted(c, it) }?.let { a ->
                    Text("Gerekebilecek izin: ${Accesses.title(a)}", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { c.open(Accesses.settings(c, a)) }) { Text("İzin ekranını aç") }
                }
                def.fields.forEach { f -> FieldInput(f, params[f.key].orEmpty()) { params = params + (f.key to it); error = null } }
                if (kind == Kind.ACTION && def.fields.any { it.kind == FieldKind.TEXT })
                    Text("Kullanabileceklerin: {battery} {time} {date} {not_title} {not_text} {app_package} {v=değişken}", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { error = Catalog.validate(def, params); if (error == null) onSave(item.copy(params = params)) }) { Text("Tamam") } },
        dismissButton = { TextButton(onDismiss) { Text("Vazgeç") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldInput(f: Field, value: String, onChange: (String) -> Unit) {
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
        FieldKind.APP -> AppInput(f, value, onChange)
        else -> OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = f.kind != FieldKind.TEXT,
            keyboardOptions = if (f.kind == FieldKind.NUMBER) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default)
    }
}

@Composable
private fun AppInput(f: Field, value: String, onChange: (String) -> Unit) {
    val pm = LocalContext.current.packageManager
    var open by remember { mutableStateOf(false) }
    val apps by produceState(emptyList<Pair<String, String>>()) {
        this.value = withContext(Dispatchers.IO) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }
    }
    Column {
        Text(f.label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { open = true }) { Text(if (value.isBlank()) "Uygulama seç" else apps.firstOrNull { it.first == value }?.second ?: value) }
            if (value.isNotBlank() && !f.required) TextButton(onClick = { onChange("") }) { Text("Temizle") }
        }
    }
    if (open) ListDialog("Uygulama seç", apps, { it.second }, { open = false }) { open = false; onChange(it.first) }
}

@Composable
private fun <T> ListDialog(title: String, list: List<T>, label: (T) -> String, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Ara") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(list.filter { label(it).contains(query, ignoreCase = true) }) {
                        Text(label(it), Modifier.fillMaxWidth().clickable { onPick(it) }.padding(vertical = 14.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
private fun Confirm(text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, text = { Text(text) },
        confirmButton = { TextButton(onYes) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Vazgeç") } })
}
