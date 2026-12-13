package frb.axtra.network.sample

import frb.axtra.network.NetArtist
import frb.axtra.network.NetKind
import frb.axtra.network.NetLink
import frb.axtra.network.NetList
import frb.axtra.network.NetLyrics
import frb.axtra.network.NetResult
import frb.axtra.network.NetStream
import frb.axtra.network.NetTrack
import frb.axtra.network.NetUnavailable
import frb.axtra.network.NetUris
import frb.axtra.network.NetVideo
import frb.axtra.network.NetworkCaller
import frb.axtra.network.NetworkSource
import frb.axtra.network.NetworkSourceProvider
import kotlinx.coroutines.delay
import java.io.IOException

class SampleSourceProvider : NetworkSourceProvider() {
    override fun createSource(): NetworkSource =
        if (BuildConfig.CLIP) ClipSource() else SampleSource(SampleSettings(context!!))
}

/**
 * Three songs on one album by one artist, and one playlist. Some queries misbehave on purpose,
 * as a careless or hostile plugin might, so the app's defences can be seen working:
 * `slow` never answers in time, `crash` throws, `foreign` answers songs of another source and
 * pictures on the phone's own storage; the song `sample:local` streams from a file on the phone;
 * the playlist `big-<n>` holds n songs shaped like YouTube Music's, to find how many one reply carries;
 * the song `sample:auth-<host>:<port>` streams from a server that needs a header. Songs 1 and 2
 * have lyrics (timed words, plain lines), 3 is marked explicit, and the example streams name a loudness.
 * The song `sample:seg-<form>@<host>:<port>` (search the id) streams as segments from a server on the
 * home network: `hls-fmp4`, `hls-ts` and `hls-locked` (an `EXT-X-KEY`) as HLS, `dash` as DASH.
 * The song `sample:video@<host>:<port>` (search the id) has a music video, `/video.mp4` on a
 * home-network server; songs 1 to 3 have none.
 * The song `sample:once@<host>:<port>` (search the id) streams `/song.wav` from a home-network
 * server and may not be kept (`Cache.NONE`): it never plays offline.
 * The feed offers songs 2 and 3. Its one setting, a server's address, goes with the listener's
 * configuration (`exportSettings`, `importSettings`).
 */
private class SampleSource(private val settings: SampleSettings) : NetworkSource {

    private fun song(id: String, title: String, number: Int = 0) = NetTrack(
        NetUris.of(SCHEME, id), title, "Sample Artist", 180_000, "https://example.com/cover/$id.jpg",
        album = "Sample Album", artistId = ARTIST, albumId = ALBUM, year = 2024, genre = "Sample", trackNumber = number,
        isrc = ISRCS[id],
    )

    // Third is marked explicit, to see the mark.
    private val lookups = java.util.concurrent.atomic.AtomicInteger()

    private val songs = listOf(song("1", "First", 1), song("2", "Second", 2), song("3", "Third", 3).copy(explicit = true))

    override suspend fun search(query: String, kind: NetKind): List<NetResult> = when (query) {
        "slow" -> { delay(120_000); emptyList() }
        "crash" -> throw IllegalStateException("asked to crash")
        "foreign" -> listOf(
            NetResult.Song(NetTrack("other:9", "Not mine", null, 0, null)),
            NetResult.Song(song("4", "Fourth").copy(thumbnail = "file:///sdcard/Pictures/private.jpg")),
        )
        else -> if (query.startsWith("seg-")) listOf(NetResult.Song(segmented(query)))
        else if (query.startsWith("video@")) listOf(NetResult.Song(withVideo(query)))
        else if (query.startsWith("once@")) listOf(NetResult.Song(song(query, "Never kept"))) else when (kind) {
            NetKind.PLAYLISTS -> listOf(NetResult.Playlist("p1", "Sample playlist", "3 songs", null))
            else -> songs.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }.map(NetResult::Song)
        }
    }

    override suspend fun playlist(id: String) = id.removePrefix("big-").toIntOrNull()?.let { n ->
        NetList(id, "Big playlist", "Sample Artist", List(n) { i ->
            NetTrack(
                NetUris.of(SCHEME, "big$i"), "A song title of usual length $i", "Some Artist, Another Artist", 215_000,
                // YouTube Music's artwork addresses run to about 140 characters.
                "https://lh3.googleusercontent.com/${"a".repeat(90)}$i=w544-h544-l90-rj", "An Album Name of Usual Length",
            )
        })
    } ?: NetList(id, "Sample playlist", "Sample Artist", songs)

    override suspend fun album(id: String): NetList =
        if (id == ALBUM) NetList(id, "Sample Album", "Sample Artist", songs, NetList.Kind.ALBUM) else throw IOException("no album $id")

    override suspend fun artist(id: String) = if (id == ARTIST) NetArtist(
        id, "Sample Artist", null, songs, allSongs = null,
        albums = listOf(NetResult.Album(ALBUM, "Sample Album", "2024", null)),
        description = "A made-up artist, there to show an artist's page.",
    ) else throw IOException("no artist $id")

    /** seg-<form>@<host>:<port>: one song sent as segments. */
    private fun segmented(id: String) = song(id, "Segmented " + id.removePrefix("seg-").substringBefore('@'))

    /** video@<host>:<port>: a song whose music video is on that server. */
    private fun withVideo(id: String) = song(id, "With a video")

    // sample:caller names the SDK version code of the app asking, as a plugin reads it to answer.
    override suspend fun song(uri: String) = if (NetUris.idOf(uri) == "caller") song("caller", "Caller ${NetworkCaller.versionCode()}")
        else NetUris.idOf(uri)?.takeIf { it.startsWith("seg-") }?.let(::segmented)
        ?: NetUris.idOf(uri)?.takeIf { it.startsWith("video@") }?.let(::withVideo)
        ?: NetUris.idOf(uri)?.takeIf { it.startsWith("once@") }?.let { song(it, "Never kept") }
        ?: songs.firstOrNull { it.uri == uri } ?: throw IOException("no song $uri")
    override suspend fun similar(uri: String) = songs.filterNot { it.uri == uri }

    // By the recording's code where the other source gives one, else by title and length.
    override suspend fun find(song: NetTrack): List<NetTrack> = songs.filter { mine ->
        if (song.isrc != null) mine.isrc == song.isrc
        else mine.title.equals(song.title, ignoreCase = true) && kotlin.math.abs(mine.durationMs - song.durationMs) <= 3_000
    }

    override suspend fun stream(uri: String): NetStream {
        val id = NetUris.idOf(uri).orEmpty()
        return when {
            id == "local" -> NetStream("file:///sdcard/Music/song.flac", "audio/flac", 0, 0, 3600)
            // auth-<host>:<port>: a server on the home network that answers only with this header.
            // The Range header is one the app must drop. Each lookup names a new URL, as signed
            // URLs do, so a server can refuse an old one.
            id.startsWith("auth-") -> NetStream(
                "http://${id.removePrefix("auth-")}/song.wav?n=${lookups.incrementAndGet()}", "audio/wav", 0, 0, 3600,
                mapOf("Authorization" to "Bearer sample-token", "Range" to "bytes=5-"),
            )
            // The service's terms forbid keeping it: fetched each time it plays.
            id.startsWith("once@") -> NetStream("http://${id.removePrefix("once@")}/song.wav", "audio/wav", 0, 0, 3600, cache = NetStream.Cache.NONE)
            id.startsWith("seg-") -> {
                val form = id.removePrefix("seg-").substringBefore('@')
                val server = "http://" + id.substringAfter('@')
                if (form == "dash") NetStream("$server/dash/manifest.mpd", "application/dash+xml", 96_000, 0, 3600, format = NetStream.Format.DASH)
                else NetStream("$server/$form/master.m3u8", "application/x-mpegURL", 96_000, 0, 3600, format = NetStream.Format.HLS)
            }
            // A loudness the app can use before it measures (it cannot: example.com has no song).
            else -> NetStream("https://example.com/audio/$id.mp3", "audio/mpeg", 128_000, 0, 3600, loudnessLufs = -9f)
        }
    }

    /** First has timed words, Second plain ones, Third none (the app then asks LRCLIB). */
    override suspend fun lyrics(uri: String): NetLyrics? = when (NetUris.idOf(uri)) {
        "1" -> NetLyrics("[00:00.50]<00:00.50>First <00:01.20>line <00:02.00>sung\n[00:04.00]<00:04.00>Second <00:04.80>line", "Sample lyrics")
        "2" -> NetLyrics("A plain line\nAnother plain line")
        else -> null
    }

    // One file read with ranges, so the app keeps it on disk; the same answer each time, so the
    // kept copy is found again.
    override suspend fun video(uri: String, maxHeight: Int): NetVideo? {
        val server = NetUris.idOf(uri)?.takeIf { it.startsWith("video@") }?.substringAfter('@') ?: return null
        return NetVideo(NetStream("http://$server/video.mp4", "video/mp4", 0, 0, 3600), "With a video (official)", height = maxHeight)
    }

    // What the service would offer now: candidates for the app to measure, nothing more.
    override suspend fun feed() = songs.drop(1)

    // Only what the listener set in this plugin's own screen; a sign-in would never go here.
    override suspend fun exportSettings(): String? = settings.server?.let { org.json.JSONObject().put("server", it).toString() }

    override suspend fun importSettings(settings: String) {
        this.settings.server = org.json.JSONObject(settings).optString("server").ifBlank { null }
    }

    override suspend fun link(text: String): NetLink? =
        text.removePrefix("https://example.com/song/").takeIf { it != text }?.let { NetLink.Song(NetUris.of(SCHEME, it), null) }

    companion object {
        const val SCHEME = "sample"
        const val ARTIST = "a1"
        const val ALBUM = "b1"

        /** The recordings both sample plugins share, as two services know one song by. */
        val ISRCS = mapOf("1" to "XXSMP2400001", "2" to "XXSMP2400002", "3" to "XXSMP2400003")
    }
}

/**
 * The `clip` flavor: samples only, as a service of previews is. First and Second are songs of
 * [SampleSource] (the same ISRC, other ids), so the app plays them whole from it; Fourth is this
 * source's alone and plays as its sample; Fifth is not offered here (a region's lock).
 */
private class ClipSource : NetworkSource {

    private fun clip(id: String, title: String, isrc: String?) = NetTrack(
        NetUris.of(SCHEME, id), title, "Sample Artist", 180_000, "https://example.com/cover/clip-$id.jpg",
        album = "Sample Album", isrc = isrc,
    )

    private val songs = listOf(
        clip("c1", "First", SampleSource.ISRCS["1"]),
        clip("c2", "Second", SampleSource.ISRCS["2"]),
        clip("c4", "Fourth", null),
        clip("c5", "Fifth", null),
    )

    override suspend fun search(query: String, kind: NetKind): List<NetResult> = when (kind) {
        NetKind.PLAYLISTS -> listOf(NetResult.Playlist("p1", "Clip playlist", "4 songs", null))
        else -> songs.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }.map(NetResult::Song)
    }

    override suspend fun playlist(id: String) = NetList(id, "Clip playlist", "Sample Artist", songs)
    override suspend fun album(id: String): NetList = throw IOException("no album $id")
    override suspend fun artist(id: String): NetArtist = throw IOException("no artist $id")
    override suspend fun song(uri: String) = songs.firstOrNull { it.uri == uri } ?: throw IOException("no song $uri")
    override suspend fun similar(uri: String) = emptyList<NetTrack>()
    override suspend fun link(text: String): NetLink? = null

    override suspend fun stream(uri: String): NetStream {
        val id = NetUris.idOf(uri).orEmpty()
        if (id == "c5") throw NetUnavailable(NetUnavailable.Reason.REGION, "Fifth is not offered where you are")
        return NetStream("https://example.com/clip/$id.mp3", "audio/mpeg", 96_000, 0, 3600, cache = NetStream.Cache.NONE, preview = true)
    }

    companion object {
        const val SCHEME = "clip"
    }
}
