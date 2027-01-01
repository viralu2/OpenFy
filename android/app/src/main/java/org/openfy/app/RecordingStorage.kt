package org.openfy.app

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun Context.saveRecording(
    song: Recording, folder: File, report: (Float) -> Unit
): File {
    val name = song.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "_").take(80).ifBlank { "audio" } + ".mp3"
    val temp = File.createTempFile("audio", ".part", cacheDir)
    try {
        val context = currentCoroutineContext()
        requestAudioSource(song.url) { connection ->
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        context.ensureActive()
                        if (NetworkAccess.offline) throw java.io.IOException("Offline")
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > song.size) throw IOException()
                        output.write(buffer, 0, count)
                        Snapshot.withMutableSnapshot { report(total.toFloat() / song.size) }
                    }
                    if (total != song.size) throw IOException()
                }
            }
        }
        if (Build.VERSION.SDK_INT < 30) {
            folder.mkdirs()
            val target = File.createTempFile(name.removeSuffix(".mp3").padEnd(3, '_'), ".mp3", folder)
            try {
                temp.copyTo(target, overwrite = true)
                return target
            } catch (error: IOException) {
                target.delete()
                throw error
            }
        }
        val root = Environment.getExternalStorageDirectory()
        val relative = folder.relativeTo(root).path
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, relative)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException()
        try {
            val out = contentResolver.openOutputStream(uri) ?: throw IOException()
            out.use { stream -> temp.inputStream().use { it.copyTo(stream) } }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            if (contentResolver.update(uri, values, null, null) != 1) throw IOException()
            return contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use {
                if (it.moveToFirst()) File(it.getString(0)) else null
            } ?: throw IOException()
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            throw error
        }
    } finally {
        temp.delete()
    }
}
