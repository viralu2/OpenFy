package org.openfy.app.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = darkColorScheme(
    background = Color(0xff121212),
    surface = Color(0xff181818),
    primary = Color(0xff1db954),
    onPrimary = Color.Black,
    onSurface = Color.White,
    onBackground = Color.White,
    onSurfaceVariant = Color(0xffb3b3b3),
    secondaryContainer = Color(0xff153e25),
    onSecondaryContainer = Color(0xff62ed90)
)

@Composable
fun OpenFyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors) {
        androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
