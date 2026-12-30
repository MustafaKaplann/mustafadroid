package com.mustafadroid.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine
import com.mustafadroid.app.engine.HelperClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tam ekran katman. Ayrı pencere değildir; klavye ve çentik payları ana ekranla aynıdır. */
private class Layer(val content: @Composable () -> Unit) { val shown = MutableTransitionState(false).apply { targetState = true } }
private val LocalLayers = staticCompositionLocalOf<SnapshotStateList<Layer>> { error("katman yok") }

@Composable
internal fun LayerHost(content: @Composable () -> Unit) {
    val layers = remember { mutableStateListOf<Layer>() }
    // Alttaki ekran okuyuculara kapanır; yoksa görünmeyen düğmeler okunur.
    fun under(i: Int) = if (i < layers.size) Modifier.clearAndSetSemantics {} else Modifier
    CompositionLocalProvider(LocalLayers provides layers) {
        Box(Modifier.fillMaxSize()) {
            Box(under(0)) { content() }
            layers.forEachIndexed { i, layer ->
                key(i) { AnimatedVisibility(layer.shown, under(i + 1), enter = fadeIn() + slideInVertically { it / 8 }) { Surface(Modifier.fillMaxSize(), color = palette.ground) { layer.content() } } }
            }
        }
    }
}

@Composable
fun FullScreen(onBack: () -> Unit, content: @Composable () -> Unit) {
    val layers = LocalLayers.current
    val latest by rememberUpdatedState(content)
    val back by rememberUpdatedState(onBack)
    val focus = LocalFocusManager.current
    DisposableEffect(Unit) {
        focus.clearFocus() // Alttaki yazı kutusunun klavyesi üstte açık kalmasın.
        val layer = Layer { BackHandler { back() }; latest() }
        layers += layer
        onDispose { layers -= layer }
    }
}

/** Her ekranın üstündeki koyu tabela. */
@Composable
fun SignBar(title: String, onBack: (() -> Unit)? = null, below: (@Composable ColumnScope.() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    CompositionLocalProvider(LocalContentColor provides palette.onPanel) {
        Column(Modifier.fillMaxWidth().background(palette.panel).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack != null) 6.dp else 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) GlyphButton(Glyph.BACK, "Geri", onBack)
                Text(title, Modifier.weight(1f).padding(vertical = 10.dp).semantics { heading() }, style = if (onBack == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                actions()
            }
            below?.invoke(this)
        }
    }
}

@Composable
fun GlyphButton(glyph: Glyph, label: String, onClick: () -> Unit) = IconButton(onClick) { Icon(glyph.vector, label, Modifier.size(24.dp)) }

/** Sarı lamba: açıkken yanar. */
@Composable
fun Lamp(on: Boolean, lit: Boolean = true, onChange: (Boolean) -> Unit) = Switch(on, onChange, colors = SwitchDefaults.colors(
    checkedTrackColor = if (lit) palette.lamp else palette.off, checkedThumbColor = if (lit) palette.onLamp else palette.surface, uncheckedTrackColor = palette.sunken, uncheckedThumbColor = palette.muted, uncheckedBorderColor = palette.off))

/** Beyaz yüzey; dokunulabilir satırların zemini. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, radius: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(palette.surface).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), content = content)

@Composable
fun Input(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, singleLine: Boolean = true, maxLines: Int = if (singleLine) 1 else 12, enabled: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default, hide: VisualTransformation = VisualTransformation.None, trailing: (@Composable () -> Unit)? = null,
) = OutlinedTextField(value, onChange, modifier.fillMaxWidth(), enabled, label = { Text(label) }, singleLine = singleLine, maxLines = maxLines, keyboardOptions = keyboard, visualTransformation = hide, trailingIcon = trailing,
    shape = MaterialTheme.shapes.medium, colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, focusedBorderColor = palette.ink, unfocusedBorderColor = palette.off))

/** Arama kutusu; [onSign] tabelanın içindeyken doğrudur. */
@Composable
fun SearchField(query: String, hint: String, modifier: Modifier = Modifier, onSign: Boolean = true, onChange: (String) -> Unit) = TextField(query, onChange, modifier.then(if (onSign) Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp) else Modifier).fillMaxWidth(),
    placeholder = { Text(hint) }, singleLine = true, shape = MaterialTheme.shapes.medium,
    leadingIcon = { Icon(Glyph.SEARCH.vector, null, Modifier.size(22.dp)) },
    trailingIcon = if (query.isEmpty()) null else ({ GlyphButton(Glyph.CLOSE, "Aramayı temizle") { onChange("") } }),
    colors = searchColors(if (onSign) palette.onPanel.copy(alpha = 0.12f) else palette.sunken, if (onSign) palette.onPanel else palette.ink, if (onSign) palette.onPanelMuted else palette.muted))

@Composable
private fun searchColors(box: Color, ink: Color, faint: Color) = TextFieldDefaults.colors(
    focusedContainerColor = box, unfocusedContainerColor = box, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    focusedTextColor = ink, unfocusedTextColor = ink, cursorColor = ink, focusedPlaceholderColor = faint, unfocusedPlaceholderColor = faint,
    focusedLeadingIconColor = faint, unfocusedLeadingIconColor = faint, focusedTrailingIconColor = ink, unfocusedTrailingIconColor = ink)

/** Çerçeveli ikinci düğme; Material varsayılanı soluk olduğundan kapalı sanılıyordu. */
@Composable
fun SideButton(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = OutlinedButton(onClick, border = androidx.compose.foundation.BorderStroke(1.5.dp, palette.off), colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.ink), content = content)

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) = FilterChip(selected, onClick, { Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge) }, shape = MaterialTheme.shapes.small,
    colors = FilterChipDefaults.filterChipColors(containerColor = palette.surface, labelColor = palette.ink, selectedContainerColor = palette.lamp, selectedLabelColor = palette.onLamp),
    border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = palette.off, selectedBorderColor = Color.Transparent))

/** Boş ekran: ne olduğu ve ne yapılacağı. */
@Composable
fun Empty(glyph: Glyph, title: String, text: String, action: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().padding(24.dp, 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Icon(glyph.vector, null, Modifier.size(44.dp), tint = palette.off)
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Text(text, color = palette.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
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

/** Uygulamanın kendi simgesi. */
@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp) {
    val pm = LocalContext.current.packageManager
    val icon by produceState<ImageBitmap?>(null, pkg) { value = withContext(Dispatchers.IO) { runCatching { pm.getApplicationIcon(pkg).toBitmap(120, 120).asImageBitmap() }.getOrNull() } }
    Box(Modifier.size(size)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } ?: Icon(Glyph.APP.vector, null, Modifier.fillMaxSize().padding(6.dp), tint = palette.off) }
}

/** Listeden seçme ekranı. [tiles] doğruysa önce gruplar kutucuk olarak gelir; arama hepsinde birden arar. */
@Composable
fun <T> PickScreen(
    title: String, list: List<T>, label: (T) -> String, onDismiss: () -> Unit,
    group: (T) -> String = { "" }, detail: (T) -> String = { "" }, icon: (@Composable (T) -> Unit)? = null, kind: Kind = Kind.ACTION, tiles: Boolean = false, onPick: (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val back = { if (opened != null && query.isBlank()) opened = null else onDismiss() }
    FullScreen(back) {
        Column(Modifier.fillMaxSize().imePadding()) {
            SignBar(if (query.isBlank()) opened ?: title else title, back, { SearchField(query, if (opened == null) "${list.size} seçenekte ara" else "Tüm seçeneklerde ara") { query = it } })
            val grouped = remember(list) { list.groupBy(group) }
            val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
            if (tiles && query.isBlank() && opened == null) LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, foot), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(grouped.toList(), key = { it.first }) { (name, members) ->
                    Panel(Modifier.heightIn(min = 118.dp), { opened = name }) {
                        Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Station(kind, groupGlyph(name), 38.dp); Text("${members.size}", color = palette.muted, style = MaterialTheme.typography.labelLarge) }
                            Text(name, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            } else LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, foot), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val q = query.trim()
                val shown = if (q.isEmpty()) opened?.let { grouped[it] } ?: list else list.filter { label(it).contains(q, ignoreCase = true) || group(it).contains(q, ignoreCase = true) }
                shown.groupBy(group).forEach { (name, members) ->
                    if (name.isNotEmpty() && (opened == null || q.isNotEmpty())) item { Text(name, Modifier.padding(4.dp, 14.dp, 4.dp, 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
                    items(members) {
                        Panel(onClick = { onPick(it) }, radius = 16.dp) {
                            Row(Modifier.padding(12.dp).heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                icon?.invoke(it)
                                Column {
                                    Text(label(it), style = MaterialTheme.typography.bodyLarge)
                                    detail(it).takeIf { d -> d.isNotEmpty() }?.let { d -> Text(d, color = palette.muted, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty()) item { Empty(Glyph.SEARCH, "Sonuç yok", if (q.isEmpty()) "Burada seçilecek bir şey bulunamadı." else "Daha kısa bir sözcükle dene.") }
            }
        }
    }
}

/** Tetikleyici, eylem veya kısıt seçme ekranı. */
@Composable
fun PartPicker(kind: Kind, defs: List<Def>, onDismiss: () -> Unit, onPick: (Def) -> Unit) =
    PickScreen(when (kind) { Kind.TRIGGER -> "Tetikleyici seç"; Kind.ACTION -> "Eylem seç"; Kind.CONSTRAINT -> "Kısıt seç"; Kind.ELEMENT -> "Ekran öğesi seç" }, defs, { it.title }, onDismiss,
        group = { it.group }, icon = { Station(kind, glyph(kind, it.type), 36.dp) }, kind = kind, tiles = kind != Kind.ELEMENT, onPick = onPick)

@Composable
fun Confirm(text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onYes) { Text(yes, color = palette.error) } }, dismissButton = { TextButton(onDismiss) { Text("Vazgeç") } })
}

class Entry(val title: String, val glyph: Glyph, val run: () -> Unit)

/** Üç noktalı menü. */
@Composable
fun MoreMenu(entries: List<Entry>) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlyphButton(Glyph.MORE, "Seçenekler") { open = true }
        DropdownMenu(open, { open = false }, shape = MaterialTheme.shapes.medium, containerColor = if (isDark()) palette.sunken else palette.surface) {
            entries.forEach { e -> DropdownMenuItem({ Text(e.title, style = MaterialTheme.typography.bodyLarge) }, { open = false; e.run() }, leadingIcon = { Icon(e.glyph.vector, null, Modifier.size(20.dp)) }) }
        }
    }
}
