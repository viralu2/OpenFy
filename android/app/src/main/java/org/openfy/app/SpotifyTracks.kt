package org.openfy.app

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

internal class SpotifyAccessError : Exception()

internal fun spotifyTracks(link: String, token: String): String {
    val id = Regex("""https://open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?playlist/([a-zA-Z0-9]{22})/?(?:[?#].*)?""")
        .matchEntire(link.trim())?.groupValues?.get(1) ?: throw IllegalArgumentException()
    val songs = JSONArray()
    var offset = 0
    do {
        val url = URL("https://api.spotify.com/v1/playlists/$id/items?limit=50&offset=$offset")
        val connection = url.openConnection() as HttpsURLConnection
        val page = try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            if (connection.responseCode in listOf(401, 403)) throw SpotifyAccessError()
            connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        } finally {
            connection.disconnect()
        }
        val items = page.getJSONArray("items")
        for (i in 0 until items.length()) {
            val row = items.getJSONObject(i)
            val track = row.optJSONObject("item") ?: row.optJSONObject("track") ?: continue
            if (track.optString("type", "track") != "track") continue
            val artists = track.getJSONArray("artists")
            val artist = (0 until artists.length()).joinToString(", ") {
                artists.getJSONObject(it).getString("name")
            }
            songs.put(JSONObject().apply {
                put("title", track.getString("name"))
                put("artist", artist)
                put("durationMs", track.opt("duration_ms"))
                put("isrc", track.optJSONObject("external_ids")?.optString("isrc"))
            })
        }
        offset += items.length()
        if (page.isNull("next")) break
        require(items.length() > 0 && offset <= 10000)
    } while (true)
    return songs.toString()
}
