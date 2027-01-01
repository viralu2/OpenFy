package org.openfy.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import uniffi.openfy_ffi.MusicLibrary
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private fun Context.staged(action: (File) -> Unit) {
    val directory = java.nio.file.Files.createTempDirectory(cacheDir.toPath(), "backup").toFile()
    try {
        action(File(directory, "library.db"))
    } finally {
        directory.deleteRecursively()
    }
}

internal fun Context.backupLibrary(library: MusicLibrary, uri: Uri) = staged { database ->
    library.snapshot(database.path)
    val history = JSONObject(history().all).toString().toByteArray()
    ZipOutputStream(requireNotNull(contentResolver.openOutputStream(uri, "wt"))).use { zip ->
        zip.putNextEntry(ZipEntry("library.db"))
        database.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
        zip.putNextEntry(ZipEntry("history.json"))
        zip.write(history)
        zip.closeEntry()
    }
}

internal fun Context.restoreLibrary(library: MusicLibrary, uri: Uri) = staged { database ->
    val editor = history().edit().clear()
    ZipInputStream(requireNotNull(contentResolver.openInputStream(uri))).use { zip ->
        require(zip.nextEntry?.name == "library.db")
        database.outputStream().use { output ->
            val buffer = ByteArray(65536)
            var remaining = cacheDir.usableSpace / 3
            while (true) {
                val count = zip.read(buffer)
                if (count < 0) break
                remaining -= count
                require(remaining >= 0)
                output.write(buffer, 0, count)
            }
        }
        require(zip.nextEntry?.name == "history.json")
        val bytes = java.io.ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val count = zip.read(block)
            if (count < 0) break
            require(bytes.size() + count <= 16 * 1024 * 1024)
            bytes.write(block, 0, count)
        }
        val data = JSONObject(bytes.toString("UTF-8"))
        for (key in data.keys()) {
            val value = data.get(key)
            if (key == "recent") {
                require(value is String && (value.isEmpty() || value.split(',').all { it.toLongOrNull() != null }))
                editor.putString(key, value)
            } else {
                require(key.matches(Regex("""(-?[0-9]+|time:-?[0-9]+|[0-9]{4}-[0-9]{2}:-?[0-9]+|elapsedMs:[0-9]{4}-[0-9]{2})""")))
                require(value is Long || value is Int)
                editor.putLong(key, (value as Number).toLong().also { require(it >= 0) })
            }
        }
        require(zip.nextEntry == null)
    }
    library.restore(database.path)
    check(editor.commit())
}
