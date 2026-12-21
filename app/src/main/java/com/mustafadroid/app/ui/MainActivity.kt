package com.mustafadroid.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.core.*
import com.mustafadroid.app.engine.Accesses
import com.mustafadroid.app.engine.Engine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) { Root() }
        }
    }

    override fun onStart() {
        super.onStart()
        Engine.refresh()
    }
}

@Composable
private fun Root() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    editing?.let { id ->
        EditorScreen(initial = remember(id) { Engine.store.macros.value.firstOrNull { it.id == id } ?: Macro(id = id) }, onClose = { editing = null })
        return
    }
    BackHandler(tab != 0) { tab = 0 }
    Scaffold(
        bottomBar = {
            PrimaryTabRow(tab, Modifier.navigationBarsPadding()) {
                listOf("Makrolar", "Günlük", "İzinler").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
            }
        },
        floatingActionButton = {
            if (tab == 0) ExtendedFloatingActionButton(onClick = { editing = java.util.UUID.randomUUID().toString() }) { Text("+ Makro ekle") }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) { 0 -> MacroList { editing = it }; 1 -> LogScreen(); else -> AccessScreen() }
        }
    }
}

@Composable
private fun MacroList(onEdit: (String) -> Unit) {
    val macros by Engine.store.macros.collectAsStateWithLifecycle()
    if (macros.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("Henüz makro yok", style = MaterialTheme.typography.titleLarge)
            Text("Bir makro üç parçadan oluşur: ne zaman çalışacağı, ne yapacağı ve hangi şartla çalışacağı.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(macros, key = { it.id }) { m ->
            Card(Modifier.fillMaxWidth().clickable { onEdit(m.id) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        Text(m.triggers.mapNotNull { Catalog.find(Kind.TRIGGER, it.type)?.title }.joinToString(", "), color = Kind.TRIGGER.color())
                        Text(m.actions.mapNotNull { Catalog.find(Kind.ACTION, it.type)?.title }.joinToString(", "), color = Kind.ACTION.color(), maxLines = 2)
                    }
                    Switch(m.enabled, { Engine.setEnabled(m.id, it) })
                }
            }
        }
    }
}

@Composable
private fun LogScreen() {
    val log by Engine.store.log.collectAsStateWithLifecycle()
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Çalışma günlüğü", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { Engine.store.clearLog() }, enabled = log.isNotEmpty()) { Text("Temizle") }
        }
        if (log.isEmpty()) Text("Henüz kayıt yok.")
        LazyColumn { items(log) { Text(it, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium); HorizontalDivider() } }
    }
}

@SuppressLint("BatteryLife") // Otomasyonun ekran kapalıyken çalışması için; kullanıcı isterse verir.
@Composable
private fun AccessScreen() {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        tick++
        if (!ok) c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Yalnızca kullandığın özelliklerin iznini ver.") }
        item {
            val ok = remember(tick) { NotificationManagerCompat.from(c).areNotificationsEnabled() }
            AccessRow("Bildirim gösterme", "Makro bildirimleri için.", ok) {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
            }
        }
        item {
            val ok = remember(tick) { c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName) }
            AccessRow("Pil kısıtlaması olmadan çalışma", "Telefonun uygulamayı arka planda kapatmasını azaltır.", ok) {
                c.open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${c.packageName}".toUri()))
            }
        }
        items(Access.entries) { a ->
            AccessRow(Accesses.title(a), Accesses.reason(a), remember(tick) { Accesses.granted(c, a) }) { c.open(Accesses.settings(c, a)) }
        }
    }
}

@Composable
private fun AccessRow(title: String, reason: String, granted: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(reason, style = MaterialTheme.typography.bodyMedium)
            }
            if (granted) Text("Verildi", color = Kind.CONSTRAINT.color()) else Button(onClick) { Text("Ver") }
        }
    }
}
