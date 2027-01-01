package org.openfy.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.openfy.app.R
import java.io.File

private val stamp = Regex("""\[(\d{1,5}):([0-5]\d)(?:\.(\d{1,3}))?]""")

private fun readLyrics(path: String): List<Pair<Long, String>> {
    val audio = File(path)
    val file = File(audio.parentFile, audio.nameWithoutExtension + ".lrc")
    if (!file.isFile || file.length() > 1048576) return emptyList()
    return file.useLines { lines ->
        lines.flatMap { line ->
            val lyric = stamp.replace(line, "").trim()
            stamp.findAll(line).map { match ->
                val (minutes, seconds, fraction) = match.destructured
                val time = minutes.toLong() * 60000 + seconds.toLong() * 1000 +
                    fraction.padEnd(3, '0').toLong()
                time to lyric
            }
        }.filter { it.second.isNotEmpty() }.sortedBy { it.first }.toList()
    }
}

@Composable
internal fun Lyrics(path: String, position: Long, modifier: Modifier) = key(path) {
    val lines by produceState<List<Pair<Long, String>>?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { readLyrics(path) }.getOrDefault(emptyList()) }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val lyrics = lines
        if (lyrics == null) {
            CircularProgressIndicator()
        } else if (lyrics.isEmpty()) {
            Text(stringResource(R.string.no_synced_lyrics))
        } else {
            val current = lyrics.indexOfLast { it.first <= position }
            val state = rememberLazyListState()
            LaunchedEffect(current) { state.animateScrollToItem(current.coerceAtLeast(0)) }
            LazyColumn(Modifier.fillMaxSize(), state = state,
                contentPadding = PaddingValues(vertical = maxHeight * .4f)) {
                itemsIndexed(lyrics) { index, line ->
                    Text(line.second, Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        color = if (index == current) Color(0xff1db954) else Color.White.copy(alpha = .46f))
                }
            }
        }
    }
}
