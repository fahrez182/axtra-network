package frb.axeron.network.sample

import frb.axeron.network.NetKind
import frb.axeron.network.NetLink
import frb.axeron.network.NetList
import frb.axeron.network.NetResult
import frb.axeron.network.NetStream
import frb.axeron.network.NetTrack
import frb.axeron.network.NetUris
import frb.axeron.network.NetworkSource
import frb.axeron.network.NetworkSourceProvider
import kotlinx.coroutines.delay
import java.io.IOException

class SampleSourceProvider : NetworkSourceProvider() {
    override fun createSource(): NetworkSource = SampleSource()
}

/**
 * Three songs and one playlist. Some queries misbehave on purpose, as a careless or hostile plugin
 * might, so the app's defences can be seen working:
 * `slow` never answers in time, `crash` throws, `foreign` answers songs of another source and
 * pictures on the phone's own storage; the song `sample:local` streams from a file on the phone.
 */
private class SampleSource : NetworkSource {

    private fun song(id: String, title: String) =
        NetTrack(NetUris.of(SCHEME, id), title, "Sample Artist", 180_000, "https://example.com/cover/$id.jpg")

    private val songs = listOf(song("1", "First"), song("2", "Second"), song("3", "Third"))

    override suspend fun search(query: String, kind: NetKind): List<NetResult> = when (query) {
        "slow" -> { delay(120_000); emptyList() }
        "crash" -> throw IllegalStateException("asked to crash")
        "foreign" -> listOf(
            NetResult.Song(NetTrack("other:9", "Not mine", null, 0, null)),
            NetResult.Song(song("4", "Fourth").copy(thumbnail = "file:///sdcard/Pictures/private.jpg")),
        )
        else -> when (kind) {
            NetKind.PLAYLISTS -> listOf(NetResult.Playlist("p1", "Sample playlist", "3 songs", null))
            else -> songs.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }.map(NetResult::Song)
        }
    }

    override suspend fun playlist(id: String) = NetList(id, "Sample playlist", "Sample Artist", songs)
    override suspend fun album(id: String): NetList = throw IOException("no albums here")
    override suspend fun artist(id: String) = throw IOException("no artists here")
    override suspend fun song(uri: String) = songs.firstOrNull { it.uri == uri } ?: throw IOException("no song $uri")
    override suspend fun similar(uri: String) = songs.filterNot { it.uri == uri }

    override suspend fun stream(uri: String) = when (NetUris.idOf(uri)) {
        "local" -> NetStream("file:///sdcard/Music/song.flac", "audio/flac", 0, 0, 3600)
        else -> NetStream("https://example.com/audio/${NetUris.idOf(uri)}.mp3", "audio/mpeg", 128_000, 0, 3600)
    }

    override suspend fun link(text: String): NetLink? =
        text.removePrefix("https://example.com/song/").takeIf { it != text }?.let { NetLink.Song(NetUris.of(SCHEME, it), null) }

    companion object {
        const val SCHEME = "sample"
    }
}
