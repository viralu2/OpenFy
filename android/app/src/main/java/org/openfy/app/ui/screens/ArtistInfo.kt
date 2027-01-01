package org.openfy.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONObject
import org.openfy.app.requestAudioSource
import org.openfy.app.ui.theme.LocalDisplay
import java.io.File
import java.security.MessageDigest

internal val LocalArtworkRevision = compositionLocalOf { 0 }

internal fun artistImages(cache: File) = File(cache, "artists")

private fun metadata(url: String) = requestAudioSource(url) {
    it.inputStream.bufferedReader().use { reader -> JSONObject(reader.readText()) }
}

internal fun downloadPortrait(name: String, target: File) {
    val artists = metadata("https://api.deezer.com/search/artist?q=${Uri.encode(name)}").getJSONArray("data")
    for (index in 0 until artists.length()) {
        val artist = artists.getJSONObject(index)
        if (!artist.getString("name").equals(name, true)) continue
        val url = artist.optString("picture_xl").ifBlank { artist.getString("picture_big") }
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host?.endsWith(".dzcdn.net") != true) return
        target.parentFile?.mkdirs()
        val temp = File.createTempFile("photo", ".part", target.parentFile)
        try {
            requestAudioSource(url) { connection ->
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
            }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(temp.path, bounds)
            if (bounds.outWidth > 0) temp.renameTo(target)
        } finally {
            temp.delete()
        }
        return
    }
}

internal fun artistId(name: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
    return android.util.Base64.encodeToString(digest,
        android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
}

@Composable
internal fun ArtistInfo(name: String) = key(name, LocalArtworkRevision.current) {
    val context = LocalContext.current
    val offline = LocalDisplay.current.offline
    val lang = if (LocalConfiguration.current.locales[0].language == "fr") "fr" else "en"
    val id = remember(name) { artistId(name) }
    val photo = remember(id) { File(artistImages(context.cacheDir), id) }
    val prefs = remember { context.getSharedPreferences("artist-bios", 0) }
    val key = "$lang-$id"
    val bio by produceState(prefs.getString(key, null), key, offline) {
        withContext(Dispatchers.IO) {
            value = prefs.getString(key, null)
            if (!offline && value == null && name.isNotBlank()) {
                runCatching {
                    val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&formatversion=2" +
                        "&prop=extracts&exintro=1&explaintext=1&exsentences=3&redirects=1&titles=${Uri.encode(name)}"
                    val snippet = metadata(url).getJSONObject("query").getJSONArray("pages")
                        .getJSONObject(0).optString("extract").trim()
                    if (snippet.isNotEmpty()) {
                        prefs.edit().putString(key, snippet).apply()
                        value = snippet
                    }
                }
            }
        }
    }
    val image by produceState<File?>(null, photo, offline) {
        withContext(Dispatchers.IO) {
            if (!offline && !photo.exists() && name.isNotBlank()) runCatching { downloadPortrait(name, photo) }
            value = photo.takeIf { it.isFile }
        }
    }
    Box(Modifier.size(152.dp).clip(CircleShape).background(
        Brush.linearGradient(listOf(Color(0xff267f63), Color(0xff302552)))
    ), contentAlignment = Alignment.Center) {
        val initials = name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1) }
        Text(initials.uppercase(), style = MaterialTheme.typography.displayMedium)
        image?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
    bio?.let {
        Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
        Text("Wikipedia", style = MaterialTheme.typography.labelSmall)
    }
}
