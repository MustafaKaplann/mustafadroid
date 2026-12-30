package com.mustafadroid.app.ui

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.Plugins
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Composable
private fun Label(f: Field) = Text(f.label, style = MaterialTheme.typography.labelLarge)

/** Bir parçanın ayar ekranı; alanları [Catalog] tanımından gelir. */
@Composable
fun ItemForm(kind: Kind, item: Item, apps: Map<String, String>, macros: List<Macro>, onDismiss: () -> Unit, onSave: (Item) -> Unit) {
    val def = Catalog.find(kind, item.type) ?: return onDismiss()
    val c = LocalContext.current
    var params by remember { mutableStateOf(item.params) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val resumed = resumeCount()
    val request = rememberAccessRequest { refresh++ }
    val missing = remember(params, resumed, refresh) { Catalog.accesses(kind, item.copy(params = params)).filterNot { Accesses.granted(c, it) } }
    FullScreen(onDismiss) {
        Column(Modifier.fillMaxSize().imePadding()) {
            SignBar(def.title, onDismiss)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 18.dp), Arrangement.spacedBy(18.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Station(kind, glyph(kind, item.type), 52.dp)
                    Text(def.hint.ifEmpty { def.group }, Modifier.weight(1f), color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                }
                missing.forEach { a ->
                    Panel(radius = 16.dp) {
                        Row(Modifier.padding(14.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Icon(Glyph.WARNING.vector, null, Modifier.size(22.dp), tint = palette.error)
                            Text("İzin eksik: ${Accesses.title(a)}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            Button({ request(a) }) { Text("Ver") }
                        }
                    }
                }
                def.fields.forEach { f ->
                    FieldInput(f, params[f.key].orEmpty(), apps, macros, magic = (kind == Kind.ACTION || kind == Kind.ELEMENT) && !f.isName && f.key !in MagicText.raw) { params = params + (f.key to it); error = null }
                }
            }
            Column(Modifier.background(palette.surface).navigationBarsPadding().padding(16.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = palette.error, style = MaterialTheme.typography.labelLarge) }
                Button({ error = Catalog.validate(def, params); if (error == null) onSave(item.copy(params = params)) }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Tamam", style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
}

@Composable
private fun FieldInput(f: Field, value: String, apps: Map<String, String>, macros: List<Macro>, magic: Boolean, onChange: (String) -> Unit) {
    when (f.kind) {
        FieldKind.CHOICE -> Column {
            Label(f)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.options.forEach { (k, t) -> Chip(t, value == k) { onChange(k) } } }
        }
        FieldKind.DAYS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(f)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                Catalog.dayNames.forEachIndexed { i, t ->
                    val d = '1' + i; val on = d in value
                    Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(if (on) palette.lamp else palette.surface).toggleable(on) { onChange(if (on) value.replace("$d", "") else value + d) }, Alignment.Center) {
                        Text(t, color = if (on) palette.onLamp else palette.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        FieldKind.TIME -> TimeInput(f, value, onChange)
        FieldKind.DATE -> DateInput(f, value, onChange)
        FieldKind.APP -> PickInput(f, value, "Uygulama seç", apps.toList().sortedBy { it.second.lowercase() }, onChange)
        FieldKind.PLACE -> PlaceInput(f, value, onChange)
        FieldKind.CELL -> CellInput(f, value, onChange)
        FieldKind.SOUND, FieldKind.IMAGE, FieldKind.SHORTCUT, FieldKind.FOLDER -> FileInput(f, value, onChange)
        FieldKind.PLUGIN -> PluginInput(f, value, onChange)
        FieldKind.ITEMS -> ItemsInput(f, value, apps, macros, onChange)
        FieldKind.TRIGGER_TYPE -> PickInput(f, value, "Tetikleyici seç", Catalog.all.filter { it.kind == Kind.TRIGGER }.map { it.type to it.title }, onChange)
        FieldKind.MACRO -> PickInput(f, value, "Makro seç", macros.map { it.id to it.name }, onChange)
        else -> Column {
            Input(value, onChange, f.label, singleLine = f.kind != FieldKind.TEXT || f.isName, keyboard = if (f.kind == FieldKind.NUMBER) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default)
            // Yüzde alanı kaydırıcıyla da ayarlanır; içinde sihirli metin varsa kaydırıcı onu bozmasın diye gizlenir.
            val percent = value.toIntOrNull()?.takeIf { f.kind == FieldKind.NUMBER && f.range == 0L..100L && it in 0..100 }
            if (percent != null) Slider(percent.toFloat(), { onChange("${it.toInt()}") }, valueRange = 0f..100f, colors = SliderDefaults.colors(thumbColor = palette.ink, activeTrackColor = palette.lamp, inactiveTrackColor = palette.sunken))
            if (magic) MagicPicker { onChange(value + it) }
            if (f.isName) VariablePicker(onChange)
        }
    }
}

/** Elle yazılabilir ya da saat kadranından seçilir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeInput(f: Field, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Input(value, onChange, f.label, trailing = { GlyphButton(Glyph.CLOCK, "Saat seç") { open = true } })
    if (open) {
        val (h, m) = Regex("(\\d{1,2}):(\\d{2})").matchEntire(value.trim())?.destructured?.let { (h, m) -> h.toInt() to m.toInt() }?.takeIf { it.first < 24 && it.second < 60 } ?: (8 to 0)
        val state = rememberTimePickerState(h, m, true)
        AlertDialog(onDismissRequest = { open = false }, text = {
            TimePicker(state, colors = TimePickerDefaults.colors(clockDialColor = palette.sunken, selectorColor = palette.lamp, clockDialSelectedContentColor = palette.onLamp, clockDialUnselectedContentColor = palette.ink, timeSelectorSelectedContainerColor = palette.lamp, timeSelectorSelectedContentColor = palette.onLamp, timeSelectorUnselectedContainerColor = palette.sunken, timeSelectorUnselectedContentColor = palette.ink))
        }, confirmButton = { TextButton({ onChange("%02d:%02d".format(state.hour, state.minute)); open = false }) { Text("Tamam") } }, dismissButton = { TextButton({ open = false }) { Text("Vazgeç") } })
    }
}

private val dateForm = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateInput(f: Field, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Input(value, onChange, f.label, trailing = { GlyphButton(Glyph.CALENDAR, "Tarih seç") { open = true } })
    if (open) {
        val start = runCatching { LocalDate.parse(value.trim(), dateForm) }.getOrDefault(LocalDate.now())
        val state = rememberDatePickerState(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ open = false }, { TextButton({ state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().format(dateForm)) }; open = false }) { Text("Tamam") } }, dismissButton = { TextButton({ open = false }) { Text("Vazgeç") } }) {
            DatePicker(state, colors = DatePickerDefaults.colors(selectedDayContainerColor = palette.lamp, selectedDayContentColor = palette.onLamp, todayDateBorderColor = palette.ink, todayContentColor = palette.ink, selectedYearContainerColor = palette.lamp, selectedYearContentColor = palette.onLamp))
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
        Label(f)
        list.forEach { i ->
            Panel(Modifier.padding(vertical = 3.dp), { editing = i }, 14.dp) {
                Row(Modifier.padding(start = 10.dp).heightIn(min = 52.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Station(f.of, glyph(f.of, i.type), 32.dp)
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(Catalog.find(f.of, i.type)?.title ?: i.type, style = MaterialTheme.typography.labelLarge)
                        Catalog.summary(f.of, i, names).takeIf { it.isNotEmpty() }?.let { Text(it, color = palette.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                    GlyphButton(Glyph.TRASH, "Kaldır") { onChange(Nested.encode(list.filterNot { it.id == i.id })) }
                }
            }
        }
        SideButton({ picking = true }) { Icon(Glyph.PLUS.vector, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Ekle") }
    }
    if (picking) PartPicker(f.of, Catalog.all.filter { it.kind == f.of && it.type !in setOf("trigger_group", "note", "manual") }, { picking = false }) { def ->
        picking = false
        val item = Catalog.create(def)
        if (def.fields.isEmpty() && def.accesses.isEmpty() && def.hint.isEmpty()) put(item) else editing = item
    }
    editing?.let { e -> key(e.id) { ItemForm(f.of, e, apps, macros, { editing = null }) { put(it); editing = null } } }
}

@Composable
private fun CellInput(f: Field, value: String, onChange: (String) -> Unit) {
    val c = LocalContext.current
    var status by remember { mutableStateOf("") }
    val request = rememberAccessRequest { status = "" }
    Column {
        Input(value, onChange, f.label, singleLine = false)
        TextButton(onClick = {
            if (!Accesses.foregroundLocation(c)) { request(Access.LOCATION); status = "İzin verdikten sonra yeniden dokun." }
            else {
                val now = Engine.facts.phone.cells()
                val all = (value.split(',').map { it.trim() }.filter { it.isNotEmpty() } + now).distinct()
                status = if (now.isEmpty()) "Baz istasyonu okunamadı. Konum açık olmalı." else "Şu an ${now.size} istasyon görünüyor. Aynı yerde birkaç kez dokunursan daha iyi tanır."
                onChange(all.joinToString(", "))
            }
        }) { Text("Buradaki istasyonları ekle") }
        if (status.isNotEmpty()) Text(status, color = palette.muted, style = MaterialTheme.typography.bodySmall)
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
        Label(f)
        SideButton(onClick = {
            runCatching {
                when (f.kind) {
                    FieldKind.IMAGE -> image.launch(arrayOf("image/*"))
                    FieldKind.FOLDER -> folder.launch(null)
                    FieldKind.SOUND -> other.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
                    else -> other.launch(Intent(Intent.ACTION_PICK_ACTIVITY).putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_CREATE_SHORTCUT)))
                }
            }.onFailure { status = "Telefonda seçim ekranı açılamadı." }
        }) { Text(if (value.isBlank()) "Seç" else "Seçildi, değiştir") }
        if (status.isNotEmpty()) Text(status, color = palette.muted, style = MaterialTheme.typography.bodySmall)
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
        Label(f)
        if (list.isEmpty()) Text("Telefonda uygun bir eklenti kurulu değil.", style = MaterialTheme.typography.bodyMedium)
        else SideButton(onClick = { open = true }) { Text(if (value.isBlank()) "Eklenti seç" else pluginTitle(value)) }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
    if (open) PickScreen("Eklenti seç", list, { it.name }, { open = false }, icon = { Icon(Glyph.PLUGIN.vector, null, Modifier.size(24.dp), tint = palette.muted) }) { p ->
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
        Input(value, onChange, f.label)
        TextButton(onClick = {
            if (!Accesses.foregroundLocation(c)) { request(Access.LOCATION); status = "İzin verdikten sonra yeniden dokun." }
            else scope.launch {
                status = "Konum alınıyor…"
                status = runCatching { onChange(Engine.facts.places.current().toString()) }.fold({ "" }, { it.message.orEmpty() })
            }
        }) { Text("Şu an bulunduğum yeri kullan") }
        if (status.isNotEmpty()) Text(status, color = palette.muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** Pil, saat, bildirim metni veya değişken gibi çalışırken dolan değerler. */
@Composable
private fun MagicPicker(onPick: (String) -> Unit) {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }, contentPadding = PaddingValues(6.dp, 8.dp)) { Icon(Glyph.PLUS.vector, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Değer ekle") }
    if (open) PickScreen("Değer ekle", vars.keys.sorted().map { "v=$it" to it } + MagicText.known, { it.second }, { open = false },
        group = { if (it.first.startsWith("v=")) "Değişkenlerin" else "Telefondan ve olaydan" }, detail = { "{${it.first}}" }) { open = false; onPick("{${it.first}}") }
}

@Composable
private fun VariablePicker(onPick: (String) -> Unit) {
    val vars by Engine.store.vars.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    if (vars.isEmpty()) return
    TextButton(onClick = { open = true }) { Text("Var olanlardan seç") }
    if (open) PickScreen("Değişken seç", vars.keys.sorted(), { it }, { open = false }) { open = false; onPick(it) }
}

@Composable
private fun PickInput(f: Field, value: String, title: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Label(f)
        Panel(Modifier.padding(top = 6.dp), { open = true }, 16.dp) {
            Row(Modifier.heightIn(min = 56.dp).padding(14.dp, 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (f.kind == FieldKind.APP && value.isNotBlank()) AppIcon(value, 32.dp)
                Text(if (value.isBlank()) title else options.firstOrNull { it.first == value }?.second ?: value, Modifier.weight(1f), color = if (value.isBlank()) palette.muted else palette.ink, style = MaterialTheme.typography.bodyLarge)
                if (value.isNotBlank() && !f.required) GlyphButton(Glyph.CLOSE, "Temizle") { onChange("") } else Icon(Glyph.CHEVRON_RIGHT.vector, null, Modifier.size(20.dp), tint = palette.muted)
            }
        }
    }
    if (open) PickScreen(title, options, { it.second }, { open = false }, icon = when (f.kind) { FieldKind.APP -> ({ AppIcon(it.first) }); FieldKind.TRIGGER_TYPE -> ({ Station(Kind.TRIGGER, glyph(Kind.TRIGGER, it.first), 36.dp) }); else -> null }) { open = false; onChange(it.first) }
}
