package frb.axtra.network.sample

import frb.axtra.network.NetArtist
import frb.axtra.network.NetKind
import frb.axtra.network.NetLink
import frb.axtra.network.NetList
import frb.axtra.network.NetLyrics
import frb.axtra.network.NetResult
import frb.axtra.network.NetStream
import frb.axtra.network.NetTrack
import frb.axtra.network.NetUris
import frb.axtra.network.NetVideo
import frb.axtra.network.NetworkSource
import frb.axtra.network.NetworkSourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class SampleSourceProvider : NetworkSourceProvider() {
    override fun createSource(): NetworkSource = MuzoSource(SampleSettings(context!!))
}

private class MuzoSource(private val settings: SampleSettings) : NetworkSource {

    private fun baseUrl(): String {
        val key = settings.server?.trim().orEmpty()
        if (key.isEmpty()) throw IOException("Enter Muzo API key (muzo_live_...) in plugin settings first")
        return if (key.startsWith("http")) key.removeSuffix("/manifest.json").removeSuffix("/")
        else "https://data.kouzu.in/addon/$key"
    }

    private suspend fun httpGet(urlString: String): String = withContext(Dispatchers.IO) {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader()?.use { it.readText() } ?: throw IOException("HTTP ${conn.responseCode}")
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun search(query: String, kind: NetKind): List<NetResult> {
        if (query.isBlank() || kind == NetKind.PLAYLISTS) return emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val targetUrl = "${baseUrl()}/search?q=$encoded"
        val body = httpGet(targetUrl)

        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw IOException("Bukan JSON valid dari $targetUrl -> ${body.take(120)}")
        }

        if (json.has("error")) throw IOException(json.getString("error"))

        val tracks = json.optJSONArray("tracks")
            ?: throw IOException("Key 'tracks' tidak ada di balasan server: ${body.take(120)}")

        val results = mutableListOf<NetResult>()
        for (i in 0 until tracks.length()) {
            val t = tracks.getJSONObject(i)
            val id = t.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = t.optString("title", "Unknown")
            val artist = t.optString("artist").ifBlank { null }
            val album = t.optString("album").ifBlank { null }
            val durationMs = t.optLong("duration", 0L) * 1000L
            val art = t.optString("artworkURL").ifBlank { null }

            results.add(
                NetResult.Song(
                    NetTrack(
                        uri = NetUris.of(SCHEME, id),
                        title = title,
                        artist = artist,
                        durationMs = durationMs,
                        thumbnail = art,
                        album = album
                    )
                )
            )
        }
        return results
    }

    override suspend fun stream(uri: String): NetStream {
        val id = NetUris.idOf(uri) ?: throw IOException("Invalid song ID")
        val body = httpGet("${baseUrl()}/stream?id=$id")
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw IOException("Gagal baca respon stream: ${body.take(120)}")
        }
        if (json.has("error")) {
            throw IOException(json.getString("error"))
        }
        val streamUrl = json.optString("url").takeIf { it.isNotBlank() }
            ?: throw IOException("FLAC stream URL not found")

        val format = json.optString("format", "flac").lowercase()
        val mime = if (format == "flac") "audio/flac" else "audio/mpeg"

        return NetStream(
            streamUrl,
            mime,
            0,
            0,
            3600
        )
    }

    override suspend fun song(uri: String): NetTrack {
        val id = NetUris.idOf(uri) ?: throw IOException("Invalid song ID")
        return NetTrack(uri, id, null, 0L, null)
    }

    override suspend fun playlist(id: String): NetList = throw IOException("Playlists are not yet supported by Muzo")
    override suspend fun album(id: String): NetList = throw IOException("Album not yet supported by Muzo")
    override suspend fun artist(id: String): NetArtist = throw IOException("Artist not yet supported by Muzo")
    override suspend fun similar(uri: String): List<NetTrack> = emptyList()
    override suspend fun lyrics(uri: String): NetLyrics? = null
    override suspend fun video(uri: String, maxHeight: Int): NetVideo? = null
    override suspend fun feed(): List<NetTrack> = emptyList()
    override suspend fun link(text: String): NetLink? = null

    override suspend fun exportSettings(): String? =
        settings.server?.let { JSONObject().put("server", it).toString() }

    override suspend fun importSettings(settings: String) {
        this.settings.server = JSONObject(settings).optString("server").ifBlank { null }
    }

    companion object {
        const val SCHEME = "muzo"
    }
}
