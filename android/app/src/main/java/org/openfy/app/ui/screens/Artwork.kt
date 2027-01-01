package org.openfy.app.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun artworkTint(path: String?): Color {
    val context = LocalContext.current
    val fallback = Color(0xff24382f)
    val tint by produceState(fallback, path, LocalArtworkRevision.current) {
        value = fallback
        if (path == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context).data(File(path)).size(128)
                .allowHardware(false).build()
            val bitmap = context.imageLoader.execute(request).drawable?.toBitmap()
                ?: return@withContext fallback
            val dominant = Palette.from(bitmap).generate().dominantSwatch?.rgb
                ?: return@withContext fallback
            lerp(Color(0xff121212), Color(dominant), 0.25f)
        }
    }
    return tint
}
