package org.openfy.app.ui.screens

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
        LocalContext provides localized, content = content)
}

@Composable
private fun Section(title: Int) {
    HorizontalDivider(Modifier.padding(vertical = 18.dp))
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 12.dp))
}

@Composable
private fun Selector(labels: List<Int>, selected: Int, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }) {
            Text(stringResource(labels[selected]))
            Icon(Icons.Default.KeyboardArrowDown, null)
        }
        DropdownMenu(open, { open = false }) {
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
internal fun SettingsScreen(close: () -> Unit) {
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
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        }
        Section(R.string.playback)
        val fade = value("fade")
        val duration = if (fade == 0) stringResource(R.string.off) else stringResource(R.string.seconds, fade)
        Text(stringResource(R.string.crossfade) + " · " + duration)
        Slider(fade.toFloat(), { adjust("fade", it.roundToInt()) }, valueRange = 0f..12f, steps = 11)
        Section(R.string.sound)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.enable_effects), Modifier.weight(1f))
            Switch(prefs.getBoolean("enabled", false), {
                prefs.edit().putBoolean("enabled", it).apply()
                revision++
            })
        }
        Selector(presets.map { it.label } + R.string.custom, value("preset")) { index ->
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
            Text(stringResource(label) + " · " + value(key) + "%")
            Slider(value(key).toFloat(), { adjust(key, it.roundToInt()) }, valueRange = 0f..100f)
        }
        listOf(60, 230, 910, 3600, 14000).forEachIndexed { i, hz ->
            val key = "band$i"
            Text("$hz Hz   ${value(key)} dB")
            Slider(value(key).toFloat(), { adjust(key, it.roundToInt()) }, valueRange = -12f..12f, steps = 23)
        }
        Section(R.string.language)
        val choice = language.current
        val tags = listOf("", "fr", "en")
        Selector(listOf(R.string.system, R.string.french, R.string.english), tags.indexOf(choice.value)) {
            choice.value = tags[it]
            prefs.edit().putString("locale", tags[it]).apply()
        }
        Section(R.string.updates_and_about)
        Text("OpenFy " + context.packageManager.getPackageInfo(context.packageName, 0).versionName)
        TextButton({ checker.checkRelease(false) }) { Text(stringResource(R.string.check_for_updates)) }
    }
}
