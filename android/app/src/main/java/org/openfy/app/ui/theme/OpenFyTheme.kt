package org.openfy.app.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import org.openfy.app.NetworkAccess

internal val accents = listOf(Color(0xff1db954), Color(0xff3b82f6), Color(0xffa855f7), Color(0xfff97316))

internal class Display(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("display", 0)
    var offline by mutableStateOf(prefs.getBoolean("offline", false))
        private set
    var amoled by mutableStateOf(prefs.getBoolean("amoled", false))
        private set
    var accent by mutableIntStateOf(prefs.getInt("accent", 0).coerceIn(accents.indices))
        private set

    fun changeOffline(value: Boolean) {
        NetworkAccess.setOfflineMode(value)
        offline = value
        prefs.edit().putBoolean("offline", value).apply()
    }

    fun changeBlack(value: Boolean) {
        amoled = value
        prefs.edit().putBoolean("amoled", value).apply()
    }

    fun changeAccent(index: Int) {
        accent = index
        prefs.edit().putInt("accent", index).apply()
    }
}

internal val LocalDisplay = staticCompositionLocalOf<Display> { error("Missing display preferences") }


@Composable
fun OpenFyTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val display = remember { Display(context) }
    val accent = accents[display.accent]
    val colors = darkColorScheme(
        background = if (display.amoled) Color.Black else Color(0xff121212),
        surface = if (display.amoled) Color.Black else Color(0xff181818),
        surfaceContainerHigh = if (display.amoled) Color(0xff181818) else Color(0xff282828),
        surfaceContainerLow = if (display.amoled) Color.Black else Color(0xff181818),
        primary = accent,
        secondary = accent,
        surfaceTint = accent,
        onSecondary = Color.Black,
        onPrimary = Color.Black,
        onSurface = Color.White,
        onBackground = Color.White,
        onSurfaceVariant = Color(0xffb3b3b3),
        secondaryContainer = lerp(Color.Black, accent, 0.32f),
        onSecondaryContainer = lerp(accent, Color.White, 0.45f)
    )
    MaterialTheme(colorScheme = colors) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDisplay provides display, LocalContentColor provides colors.onBackground, content = content)
    }
}
