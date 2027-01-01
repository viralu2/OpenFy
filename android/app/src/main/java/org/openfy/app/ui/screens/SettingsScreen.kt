package org.openfy.app.ui.screens

import androidx.compose.animation.*
import org.openfy.app.catalogs
import org.openfy.app.catalogPreferences
import org.openfy.app.fetchCatalog
import kotlinx.coroutines.*

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale
import kotlin.math.roundToInt
import org.openfy.app.R
import org.openfy.app.audioPreferences
import org.openfy.app.presets

private val language = compositionLocalOf { mutableStateOf("") }

@Composable
internal fun LocalizedContent(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val system = LocalConfiguration.current
    val choice = remember { mutableStateOf(context.audioPreferences().getString("locale", "").orEmpty()) }
    val tag = choice.value
    val config = remember(system, tag) {
        Configuration(system).apply { if (tag.isNotEmpty()) setLocale(Locale.forLanguageTag(tag)) }
    }
    val localized = remember(context, config, tag) {
        if (tag.isEmpty()) context else ContextThemeWrapper(context, 0).apply {
            applyOverrideConfiguration(config)
        }
    }
    CompositionLocalProvider(language provides choice, LocalConfiguration provides config,
        androidx.compose.ui.platform.LocalResources provides localized.resources,
        LocalContext provides localized, content = content)
}

@Composable
internal fun SleepTimer() {
    val prefs = LocalContext.current.audioPreferences()
    val modes = listOf(0, 15, 30, 45, 60, -1)
    var mode by remember { mutableIntStateOf(prefs.getInt("sleep", 0)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "sleep") mode = prefs.getInt("sleep", 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(stringResource(R.string.sleep_timer))
        Selector(listOf(R.string.off, R.string.minutes15, R.string.minutes30, R.string.minutes45,
            R.string.minutes60, R.string.track_end), modes.indexOf(mode).coerceAtLeast(0)) {
            val minutes = modes[it]
            prefs.edit().putInt("sleep", minutes)
                .putLong("deadline", System.currentTimeMillis() + minutes * 60000L).apply()
        }
    }
}

private val secondaryText: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun SettingsGroup(title: Int, hint: Int, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(hint), color = secondaryText, style = MaterialTheme.typography.bodySmall)
            }
            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
        }
        AnimatedVisibility(open,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
internal fun Section(title: Int, content: @Composable () -> Unit) {
    Text(stringResource(title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    content()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingSlider(
    label: String,
    amount: Int,
    display: String,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    change: (Int) -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(0.35f), color = secondaryText, style = MaterialTheme.typography.bodySmall)
        Slider(
            value = amount.toFloat().coerceIn(range),
            onValueChange = { change(it.roundToInt()) },
            modifier = Modifier.weight(0.65f).semantics {
                contentDescription = label
                stateDescription = display
            },
            enabled = enabled,
            valueRange = range,
            steps = (range.endInclusive - range.start).toInt() - 1,
            thumb = { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) },
            track = { state ->
                val fraction = (state.value - range.start) / (range.endInclusive - range.start)
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFF3E3E3E), CircleShape)) {
                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(activeColor, CircleShape))
                }
            }
        )
        Text(display, Modifier.widthIn(min = 60.dp), textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Selector(labels: List<Int>, selected: Int, enabled: Boolean = true, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, enabled = enabled) {
            Text(stringResource(labels[selected.coerceIn(labels.indices)]))
            Icon(Icons.Default.KeyboardArrowDown, null)
        }
        DropdownMenu(open && enabled, { open = false }) {
            labels.forEachIndexed { index, label ->
                DropdownMenuItem({ Text(stringResource(label)) }, {
                    open = false
                    choose(index)
                })
            }
        }
    }
}

@Composable
internal fun SettingsScreen(folders: () -> Unit, model: org.openfy.app.LibraryModel) {
    val context = LocalContext.current
    val prefs = context.audioPreferences()
    val checker = viewModel<UpdateChecker>()
    var revision by remember { mutableIntStateOf(0) }
    val values = remember(revision) { prefs.all }
    fun value(key: String) = values[key] as? Int ?: 0
    fun adjust(key: String, amount: Int) {
        val editor = prefs.edit().putInt(key, amount)
        if (key != "fade") editor.putInt("preset", presets.size)
        editor.apply()
        revision++
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val display = org.openfy.app.ui.theme.LocalDisplay.current
        SettingsGroup(R.string.audio_group, R.string.audio_hint, Icons.Default.Equalizer) {
            Section(R.string.playback) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.shake_skip), Modifier.weight(1f))
                    Switch(prefs.getBoolean("shake", false), {
                        prefs.edit().putBoolean("shake", it).apply()
                        revision++
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.normalize_volume), Modifier.weight(1f))
                    Switch(values["normalize"] == true, {
                        prefs.edit().putBoolean("normalize", it).apply()
                        revision++
                    })
                }
                SleepTimer()
                val fade = value("fade")
                val duration = if (fade == 0) stringResource(R.string.off) else stringResource(R.string.seconds, fade)
                SettingSlider(stringResource(R.string.crossfade), fade, duration, 0f..12f) { adjust("fade", it) }
            }
            Section(R.string.sound) {
                val enabled = prefs.getBoolean("enabled", false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.enable_effects), Modifier.weight(1f))
                    Switch(enabled, {
                        prefs.edit().putBoolean("enabled", it).apply()
                        revision++
                    })
                }
                Selector(presets.map { it.label } + R.string.custom, value("preset"), enabled) { index ->
                    val editor = prefs.edit().putInt("preset", index)
                    presets.getOrNull(index)?.let { preset ->
                        editor.putInt("bass", preset.bass).putInt("treble", preset.treble)
                        preset.bands.forEachIndexed { i, db -> editor.putInt("band$i", db) }
                    }
                    editor.apply()
                    revision++
                }
                for (key in listOf("bass", "treble")) {
                    val label = if (key == "bass") R.string.bass else R.string.treble
                    SettingSlider(stringResource(label), value(key), "${value(key)}%", 0f..100f, enabled) {
                        adjust(key, it)
                    }
                }
                HorizontalDivider(color = Color(0xFF282828))
                Column {
                    listOf(60, 230, 910, 3600, 14000).forEachIndexed { index, hz ->
                        val key = "band$index"
                        val db = value(key)
                        val gain = if (db > 0) "+$db" else db.toString()
                        SettingSlider("$hz Hz", db, "$gain dB", -12f..12f, enabled) { adjust(key, it) }
                    }
                }
            }
        }
        SettingsGroup(R.string.look_group, R.string.look_hint, Icons.Default.Palette) {
            Section(R.string.appearance) {
                Text(stringResource(R.string.accent))
                Selector(listOf(R.string.green, R.string.blue, R.string.purple, R.string.orange),
                    display.accent, choose = display::changeAccent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.amoled), Modifier.weight(1f))
                    Switch(display.amoled, display::changeBlack)
                }
            }
            Section(R.string.language) {
                val choice = language.current
                val tags = listOf("", "fr", "en")
                Selector(listOf(R.string.system, R.string.french, R.string.english), tags.indexOf(choice.value).coerceAtLeast(0)) {
                    choice.value = tags[it]
                    prefs.edit().putString("locale", tags[it]).apply()
                }
            }
        }
        SettingsGroup(R.string.storage_group, R.string.storage_hint, Icons.Default.Storage) {
            TextButton(folders) { Text(stringResource(R.string.music_folders)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.offline_mode), Modifier.weight(1f))
                Switch(display.offline, {
                    display.changeOffline(it)
                    if (it) checker.dismiss()
                })
            }
            TextButton(model::refreshArtwork, enabled = !model.busy && !display.offline) {
                Text(stringResource(R.string.refresh_artwork))
            }
            BackupControls(model)
            StorageSection()
        }
        SettingsGroup(R.string.github_extensions, R.string.catalog_hint, Icons.Default.Extension) {
            CatalogSettings()
        }
        SettingsGroup(R.string.about_group, R.string.about_hint, Icons.Default.Info) {
            val version = remember(context) {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }
            Text("OpenFy $version", color = secondaryText)
            if (display.offline) Text(stringResource(R.string.offline_active))
            else TextButton({ checker.checkForUpdates(false) }) { Text(stringResource(R.string.check_for_updates)) }
        }
    }
}

@Composable
private fun CatalogSettings() {
    val context = LocalContext.current
    val offline = org.openfy.app.ui.theme.LocalDisplay.current.offline
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf(context.catalogs()) }
    var reference by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        sources.forEach { source ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(source.reference.ifEmpty { source.title }, Modifier.weight(1f))
                if (source.reference.isNotEmpty()) TextButton({
                    context.catalogPreferences().edit().remove(source.reference).apply()
                    sources = context.catalogs()
                }) { Text(stringResource(R.string.remove_catalog)) }
            }
        }
        Text(stringResource(R.string.catalog_format), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(reference, { reference = it.take(140); failed = false },
            Modifier.fillMaxWidth(), enabled = !loading, singleLine = true,
            label = { Text(stringResource(R.string.catalog_repo)) })
        Button({
            val repo = reference.trim()
            loading = true
            failed = false
            scope.launch {
                try {
                    val catalog = withContext(Dispatchers.IO) { fetchCatalog(repo) }
                    context.catalogPreferences().edit().putString(repo, catalog.genre).apply()
                    sources = context.catalogs()
                    reference = ""
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failed = true
                } finally {
                    loading = false
                }
            }
        }, enabled = !offline && !loading && reference.isNotBlank()) {
            Text(stringResource(R.string.load_catalog))
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (offline) Text(stringResource(R.string.offline_active))
        else if (failed) Text(stringResource(R.string.catalog_failed))
    }
}

@Composable
private fun BackupControls(model: org.openfy.app.LibraryModel) {
    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { model.transfer(it, false) } }
    var pending by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val importFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { pending = it }
    TextButton({ export.launch("OpenFy.zip") }, enabled = !model.busy) {
        Text(stringResource(R.string.backup_db))
    }
    TextButton({ importFile.launch(arrayOf("*/*")) }, enabled = !model.busy) {
        Text(stringResource(R.string.restore_db))
    }
    pending?.let { uri ->
        AlertDialog(onDismissRequest = { pending = null },
            text = { Text(stringResource(R.string.replace_library)) },
            confirmButton = {
                TextButton({
                    pending = null
                    model.transfer(uri, true)
                }, enabled = !model.busy) { Text(stringResource(R.string.restore_db)) }
            },
            dismissButton = {
                TextButton({ pending = null }) { Text(stringResource(R.string.cancel)) }
            })
    }
}
