package org.openfy.app.ui.screens

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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

private val secondaryText = Color(0xFFA7A7A7)

@Composable
internal fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        content()
    }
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
    val green = MaterialTheme.colorScheme.primary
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
                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(green, CircleShape))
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
internal fun SettingsScreen(folders: () -> Unit, close: () -> Unit) {
    BackHandler(onBack = close)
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
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        }
        val display = org.openfy.app.ui.theme.LocalDisplay.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.offline_mode), Modifier.weight(1f))
            Switch(display.offline, {
                display.changeOffline(it)
                if (it) checker.dismiss()
            })
        }
        StorageSection()
        Section(R.string.appearance) {
            Text(stringResource(R.string.accent))
            Selector(listOf(R.string.green, R.string.blue, R.string.purple, R.string.orange),
                display.accent, choose = display::changeAccent)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.amoled), Modifier.weight(1f))
                Switch(display.amoled, display::changeBlack)
            }
        }
        Section(R.string.playback) {
            TextButton(folders) { Text(stringResource(R.string.music_folders)) }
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
        Section(R.string.language) {
            val choice = language.current
            val tags = listOf("", "fr", "en")
            Selector(listOf(R.string.system, R.string.french, R.string.english), tags.indexOf(choice.value).coerceAtLeast(0)) {
                choice.value = tags[it]
                prefs.edit().putString("locale", tags[it]).apply()
            }
        }
        Section(R.string.updates_and_about) {
            val version = remember(context) {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }
            Text("OpenFy $version", color = secondaryText)
            if (display.offline) Text(stringResource(R.string.offline_active))
            else TextButton({ checker.checkForUpdates(false) }) { Text(stringResource(R.string.check_for_updates)) }
        }
    }
}
