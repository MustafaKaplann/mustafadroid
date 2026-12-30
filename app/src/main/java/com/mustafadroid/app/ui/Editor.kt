package com.mustafadroid.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Engine
import kotlinx.serialization.json.Json
import java.util.UUID

private val macroSaver = Saver<MutableState<Macro>, String>({ Json.encodeToString(it.value) }, { mutableStateOf(Json.decodeFromString<Macro>(it)) })

private fun Macro.list(k: Kind) = when (k) { Kind.TRIGGER -> triggers; Kind.ACTION -> actions; Kind.CONSTRAINT -> constraints; Kind.ELEMENT -> emptyList() }
private fun Macro.with(k: Kind, l: List<Item>) = when (k) {
    Kind.TRIGGER -> copy(triggers = l); Kind.ACTION -> copy(actions = l); Kind.CONSTRAINT -> copy(constraints = l); Kind.ELEMENT -> this
}

/** Blok açan eylem eklenince sonu da birlikte gelir. */
private val closers = mapOf("if" to "endif", "loop" to "endloop", "while" to "endloop", "foreach" to "endloop", "group" to "endgroup")

private val closing = setOf("else", "elseif", "endif", "endloop", "endgroup")
private val opening = setOf("if", "else", "elseif", "loop", "while", "foreach", "group")

/** Yeni parçanın yeri: [after] boşsa listenin sonu. */
private data class Target(val kind: Kind, val after: String? = null)
private data class Editing(val target: Target, val item: Item)

@Composable
fun EditorScreen(initial: Macro, onClose: () -> Unit) {
    val c = LocalContext.current
    val apps = rememberApps()
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    var draft by rememberSaveable(saver = macroSaver) { mutableStateOf(initial) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<Target?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var folded by remember { mutableStateOf(emptySet<String>()) }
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

    Column(Modifier.fillMaxSize().imePadding()) {
        SignBar(if (exists) "Düzenle" else "Yeni makro", leave) {
            TextButton({ run(draft) }, colors = ButtonDefaults.textButtonColors(contentColor = palette.onPanel)) { Text("Dene") }
            Button({ if (valid(draft)) { Engine.store.save(draft); onClose() } }, Modifier.padding(end = 8.dp), colors = ButtonDefaults.buttonColors(palette.onPanel, palette.panel)) { Text("Kaydet") }
        }
        // Liste neresinde olursa olsun görünsün diye tabelanın altında durur.
        error?.let { Row(Modifier.fillMaxWidth().background(palette.surface).padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp)) { Icon(Glyph.WARNING.vector, null, Modifier.size(20.dp), tint = palette.error); Text(it, color = palette.error, style = MaterialTheme.typography.labelLarge) } }
        val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = foot)) {
            item {
                Column(Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), Arrangement.spacedBy(8.dp)) {
                    Input(draft.name, { draft = draft.copy(name = it); error = null }, "Makro adı")
                    Input(draft.category, { draft = draft.copy(category = it) }, "Grup (isteğe bağlı), ör. Ev")
                }
            }
            // Çalışma sırası: tetikleyici, kısıt, eylem.
            listOf(Kind.TRIGGER, Kind.CONSTRAINT, Kind.ACTION).forEach { kind ->
                section(kind, draft, names, folded, { folded = it },
                    onAdd = { picking = Target(kind, it) }, onEdit = { editing = Editing(Target(kind), it) },
                    onChange = { draft = draft.with(kind, it); error = null },
                    onMode = { draft = draft.copy(anyConstraint = it) },
                    onTry = { item -> run(Macro("${draft.name.ifBlank { "Makro" }} (deneme)", triggers = listOf(Item("manual")), actions = listOf(item))) })
            }
            if (exists) item {
                TextButton({ confirmDelete = true }, Modifier.padding(16.dp, 24.dp, 16.dp, 0.dp).fillMaxWidth()) {
                    Icon(Glyph.TRASH.vector, null, Modifier.size(20.dp), tint = palette.error); Spacer(Modifier.width(8.dp)); Text("Makroyu sil", color = palette.error)
                }
            }
        }
    }

    picking?.let { target ->
        PartPicker(target.kind, Catalog.all.filter { it.kind == target.kind }, { picking = null }) { def ->
            picking = null
            val item = Catalog.create(def)
            if (def.fields.isEmpty() && def.accesses.isEmpty() && def.hint.isEmpty()) put(target, item) else editing = Editing(target, item)
        }
    }
    editing?.let { e -> key(e.item.id) { ItemForm(e.target.kind, e.item, apps, macros.filter { it.id != draft.id }, { editing = null }) { put(e.target, it); editing = null } } }
    if (confirmDelete) Confirm("\"${initial.name}\" silinsin mi? Geri alınamaz.", "Sil", { confirmDelete = false }) { Engine.delete(initial.id); onClose() }
    if (confirmLeave) Confirm("Kaydedilmemiş değişiklikler silinsin mi?", "Kaydetmeden çık", { confirmLeave = false }, onClose)
}

private class Shown(val index: Int, val item: Item, val depth: Int, val folded: Boolean)

/** Görünen satırlar: iç içe blokların derinliği hesaplanır, katlanmış grupların içi atlanır. */
private fun rows(kind: Kind, list: List<Item>, folded: Set<String>): List<Shown> = buildList {
    var depth = 0
    var hidden = 0 // Katlanmış grubun içindeyken açık grup sayısı
    list.forEachIndexed { i, item ->
        if (hidden > 0) { if (item.type == "group") hidden++ else if (item.type == "endgroup") hidden--; return@forEachIndexed }
        val fold = kind == Kind.ACTION && item.type == "group" && item.id in folded
        if (fold) hidden = 1
        if (kind == Kind.ACTION && item.type in closing) depth = maxOf(0, depth - 1)
        add(Shown(i, item, depth, fold))
        if (kind == Kind.ACTION && !fold && item.type in opening) depth++
    }
}

private fun LazyListScope.section(
    kind: Kind, macro: Macro, names: (FieldKind, String) -> String, folded: Set<String>, onFold: (Set<String>) -> Unit, onAdd: (String?) -> Unit, onEdit: (Item) -> Unit,
    onChange: (List<Item>) -> Unit, onMode: (Boolean) -> Unit, onTry: (Item) -> Unit,
) {
    val list = macro.list(kind)
    item(key = "h:$kind") {
        // Hat ilk tetikleyicide başlar; bölümler arasında renk değiştirerek sürer.
        val above = when (kind) { Kind.CONSTRAINT -> palette.trigger; Kind.ACTION -> palette.constraint; else -> null }
        RailRow(kind.color, above = above, below = if (kind == Kind.TRIGGER) null else kind.color) {
            Column(Modifier.padding(top = 22.dp, bottom = 8.dp)) {
                Text(kind.title, Modifier.semantics { heading() }, color = kind.color, style = MaterialTheme.typography.titleLarge)
                Text(when (kind) {
                    Kind.TRIGGER -> if (list.size > 1) "Herhangi biri makroyu başlatır." else "Makroyu ne başlatsın?"
                    Kind.ACTION -> "Yukarıdan aşağıya sırayla çalışır."
                    else -> if (list.isEmpty()) "İsteğe bağlı: hangi şartla çalışsın?" else "Sağlanmazsa makro burada durur."
                }, color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                if (kind == Kind.CONSTRAINT && list.size > 1) FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                    Chip("Hepsi sağlansın", !macro.anyConstraint) { onMode(false) }
                    Chip("Biri yeter", macro.anyConstraint) { onMode(true) }
                }
            }
        }
    }
    val rows = rows(kind, list, folded)
    itemsIndexed(rows, key = { _, r -> "$kind:${r.item.id}" }) { n, r ->
        val i = r.index; val item = r.item
        fun move(to: Int) = onChange(list.toMutableList().apply { add(to, removeAt(i)) })
        PartRow(kind, item, r.depth, first = kind == Kind.TRIGGER && n == 0, opens = kind == Kind.ACTION && !r.folded && item.type in opening, closes = kind == Kind.ACTION && item.type in closing, names, { onEdit(item) }, buildList {
            if (kind == Kind.ACTION) {
                add(Entry("Altına ekle", Glyph.PLUS) { onAdd(item.id) })
                if (item.type !in Catalog.flow) add(Entry("Yalnız bunu dene", Glyph.PLAY) { onTry(item.copy(enabled = true)) })
            }
            if (item.type == "group") add(if (r.folded) Entry("Grubu aç", Glyph.UNFOLD) { onFold(folded - item.id) } else Entry("Grubu katla", Glyph.FOLD) { onFold(folded + item.id) })
            if (i > 0) add(Entry("Yukarı taşı", Glyph.UP) { move(i - 1) })
            if (i < list.lastIndex) add(Entry("Aşağı taşı", Glyph.DOWN) { move(i + 1) })
            add(Entry("Kopyala", Glyph.COPY) { onChange(list.take(i + 1) + item.copy(id = UUID.randomUUID().toString()) + list.drop(i + 1)) })
            add(Entry(if (item.enabled) "Devre dışı bırak" else "Etkinleştir", Glyph.POWER) { onChange(list.map { if (it.id == item.id) it.copy(enabled = !it.enabled) else it }) })
            add(Entry("Kaldır", Glyph.TRASH) { onChange(list.filterNot { it.id == item.id }) })
        })
    }
    item(key = "a:$kind") {
        RailRow(kind.color, above = if (kind == Kind.TRIGGER && list.isEmpty()) null else kind.color, below = if (kind == Kind.ACTION) null else kind.color, station = { AddStop(kind) }) {
            TextButton({ onAdd(null) }, Modifier.padding(vertical = 4.dp), contentPadding = PaddingValues(12.dp, 10.dp)) {
                Text(when (kind) { Kind.TRIGGER -> "Tetikleyici ekle"; Kind.CONSTRAINT -> "Kısıt ekle"; else -> "Eylem ekle" }, color = kind.color, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** Boş durak: buraya yeni parça eklenir. */
@Composable
private fun AddStop(kind: Kind) = Surface(Modifier.size(28.dp), if (kind == Kind.ACTION) RoundedCornerShape(9.dp) else CircleShape, palette.ground, border = BorderStroke(3.dp, kind.color)) {
    Box(contentAlignment = Alignment.Center) { Icon(Glyph.PLUS.vector, null, Modifier.size(16.dp), tint = kind.color) }
}

@Composable
private fun PartRow(kind: Kind, item: Item, depth: Int, first: Boolean, opens: Boolean, closes: Boolean, names: (FieldKind, String) -> String, onEdit: () -> Unit, menu: List<Entry>) {
    val def = Catalog.find(kind, item.type)
    val editable = def != null && (def.fields.isNotEmpty() || def.hint.isNotEmpty())
    RailRow(kind.color, depth = depth, opens = opens, closes = closes, above = if (first) null else kind.color, station = { Station(kind, glyph(kind, item.type), on = item.enabled) }) {
        Panel(Modifier.padding(vertical = 4.dp), if (editable) onEdit else null, 16.dp) {
            Row(Modifier.padding(start = 14.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp).alpha(if (item.enabled) 1f else 0.6f)) {
                    Text((def?.title ?: "Bilinmeyen parça: ${item.type}") + if (item.enabled) "" else " (devre dışı)", style = MaterialTheme.typography.labelLarge)
                    Catalog.summary(kind, item, names).takeIf { it.isNotEmpty() }?.let { Text(it, color = palette.muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
                MoreMenu(menu)
            }
        }
    }
}
