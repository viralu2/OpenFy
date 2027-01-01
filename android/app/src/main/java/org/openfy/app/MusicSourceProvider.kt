package org.openfy.app

import android.net.Uri
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class CatalogRelease(val id: String, val title: String, val artist: String)
internal data class Recording(val title: String, val url: String, val size: Long, val license: String)

internal interface MusicSourceProvider {
    val label: Int
    fun browse(query: String): List<CatalogRelease>
    fun recordings(release: CatalogRelease): List<Recording>
}

internal fun <T> requestAudioSource(url: String, read: (HttpsURLConnection) -> T): T {
    val connection = URL(url).openConnection() as HttpsURLConnection
    org.openfy.app.NetworkAccess.register(connection)
    try {
        if (connection.url.host == "raw.githubusercontent.com") connection.instanceFollowRedirects = false
        connection.connectTimeout = 12000
        connection.readTimeout = 20000
        connection.setRequestProperty("Accept-Encoding", "identity")
        check(connection.responseCode == 200)
        return read(connection)
    } finally {
        org.openfy.app.NetworkAccess.release(connection)
        connection.disconnect()
    }
}

private fun json(url: String) = requestAudioSource(url) {
    it.inputStream.bufferedReader().use { reader -> JSONObject(reader.readText()) }
}

internal object Archive : MusicSourceProvider {
    override val label = R.string.archive_name
    private const val base = "https://archive.org"
    private const val license = "https://creativecommons.org/publicdomain/zero/1.0/"

    override fun browse(query: String): List<CatalogRelease> {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(query).take(10)
            .joinToString("") { " AND \"" + it.value + "\"" }
        val filter = "collection:netlabels AND mediatype:audio AND licenseurl:(\"$license\" OR " +
            "\"http://creativecommons.org/publicdomain/zero/1.0/\")$words"
        val url = "$base/advancedsearch.php?q=${Uri.encode(filter)}&fl[]=identifier&fl[]=title" +
            "&fl[]=creator&sort[]=week%20desc&rows=25&output=json"
        val docs = json(url).getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).mapNotNull { i ->
            val doc = docs.getJSONObject(i)
            val id = doc.getString("identifier")
            if (!id.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]*"))) return@mapNotNull null
            val artist = doc.optJSONArray("creator")?.join(", ")?.replace("\"", "")
                ?: doc.optString("creator")
            CatalogRelease(id, doc.optString("title", id), artist)
        }
    }

    override fun recordings(release: CatalogRelease): List<Recording> {
        val data = json("$base/metadata/${release.id}")
        val metadata = data.getJSONObject("metadata")
        check(metadata.optString("licenseurl").replaceFirst("http://", "https://") == license)
        check(!metadata.optBoolean("access-restricted-item") && !metadata.optBoolean("nodownload"))
        val files = data.getJSONArray("files")
        return (0 until files.length()).mapNotNull { i ->
            val file = files.getJSONObject(i)
            val name = file.getString("name")
            val size = file.optLong("size")
            if (!name.endsWith(".mp3", true) || file.optBoolean("private") ||
                size !in 1L..300_000_000L || name.split('/').any { it == ".." }) return@mapNotNull null
            val url = "$base/download/${release.id}/${Uri.encode(name, "/")}"
            Recording(file.optString("title", name), url, size, license)
        }.distinctBy { it.url }
    }
}

internal data class Catalog(val title: String, val genre: String, val reference: String = "") :
    MusicSourceProvider by Archive {
    override fun browse(query: String) = Archive.browse("$genre $query")
}

internal fun android.content.Context.catalogPreferences() =
    getSharedPreferences("catalogs", android.content.Context.MODE_PRIVATE)

internal fun android.content.Context.catalogs() = listOf(Catalog(getString(Archive.label), "")) +
    catalogPreferences().all.mapNotNull { (reference, value) ->
        val genre = value as? String ?: return@mapNotNull null
        Catalog(genre, genre, reference)
    }.sortedBy { it.title }

internal fun fetchCatalog(reference: String): Catalog {
    require(reference.matches(Regex("[A-Za-z0-9_-]{1,39}/[A-Za-z0-9_-][A-Za-z0-9_.-]{0,99}")))
    return requestAudioSource("https://raw.githubusercontent.com/$reference/HEAD/openfy.json") {
        val bytes = it.inputStream.use { stream ->
            val buffer = ByteArray(4097)
            var count = 0
            while (count < buffer.size) {
                val read = stream.read(buffer, count, buffer.size - count)
                if (read < 0) break
                count += read
            }
            require(count < buffer.size)
            buffer.copyOf(count)
        }
        val manifest = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        require(manifest.length() == 2 && manifest.get("license") == "CC0-1.0")
        val genre = manifest.get("genre") as String
        require(genre.matches(Regex("[a-zA-Z0-9]{1,24}( [a-zA-Z0-9]{1,24}){0,2}")))
        Catalog(genre, genre, reference)
    }
}
