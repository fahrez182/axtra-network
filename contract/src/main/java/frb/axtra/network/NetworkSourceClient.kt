package frb.axtra.network

import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The app's side of one installed plugin: each call crosses to the plugin's process.
 *
 * A plugin is someone else's code (K16). Whatever it answers is read as untrusted: every failure,
 * malformed reply included, becomes an [IOException]; songs must carry the plugin's own scheme;
 * pictures and media must be web addresses; a call that does not answer in time is given up.
 */
class NetworkSourceClient(context: Context, val info: NetSourceInfo) : NetworkSource {

    private val resolver = context.applicationContext.contentResolver
    private val inFlight = AtomicInteger()

    override suspend fun search(query: String, kind: NetKind): List<NetResult> =
        call(NetworkWire.SEARCH, JSONObject().put("query", query).put("kind", kind.name), LIST_MS) { v ->
            (v as JSONArray).let { a -> (0 until minOf(a.length(), MAX_ROWS)).mapNotNull { NetworkWire.result(a.getJSONObject(it)) } }
                .mapNotNull(::checked)
        }

    override suspend fun playlist(id: String) = call(NetworkWire.PLAYLIST, JSONObject().put("id", id), LIST_MS) { checked(NetworkWire.list(it as JSONObject)) }

    override suspend fun album(id: String) = call(NetworkWire.ALBUM, JSONObject().put("id", id), LIST_MS) { checked(NetworkWire.list(it as JSONObject)) }

    override suspend fun artist(id: String) = call(NetworkWire.ARTIST, JSONObject().put("id", id), LIST_MS) { v ->
        NetworkWire.artist(v as JSONObject).let { a ->
            a.copy(
                name = a.name.take(MAX_TEXT),
                thumbnail = Web.picture(a.thumbnail),
                songs = a.songs.take(MAX_ROWS).mapNotNull(::checked),
                albums = a.albums.take(MAX_ROWS).mapNotNull { checked(it) as? NetResult.Album },
                // A page's few sentences, not a whole article; blank is none.
                description = a.description?.trim()?.take(MAX_ABOUT)?.takeIf { it.isNotEmpty() },
                related = a.related.filter { it.id != a.id }.take(MAX_RELATED).mapNotNull { checked(it) as? NetResult.Artist },
            )
        }
    }

    override suspend fun song(uri: String) =
        call(NetworkWire.SONG, JSONObject().put("uri", uri), SHORT_MS) { checked(NetworkWire.track(it as JSONObject)) ?: throw IOException("${info.label} named a song not its own") }

    override suspend fun similar(uri: String) =
        call(NetworkWire.SIMILAR, JSONObject().put("uri", uri), LIST_MS) { v -> NetworkWire.tracks(v as JSONArray).take(MAX_ROWS).mapNotNull(::checked) }

    override suspend fun stream(uri: String) = call(NetworkWire.STREAM, JSONObject().put("uri", uri), SHORT_MS) { v ->
        val s = NetworkWire.stream(v as JSONObject)
        s.copy(
            uri = Web.media(s.uri) ?: throw IOException("${info.label} gave no web address to play"),
            headers = checked(s.headers),
            // Anything outside what a mastered song measures is a unit mistaken, not a loud song.
            loudnessLufs = s.loudnessLufs?.takeIf { it in -70f..0f },
        )
    }

    override suspend fun link(text: String): NetLink? = call(NetworkWire.LINK, JSONObject().put("text", text), SHORT_MS) { v ->
        (v as? JSONObject)?.let(NetworkWire::link)?.takeUnless { it is NetLink.Song && !owns(it.uri) }
    }

    override suspend fun lyrics(uri: String): NetLyrics? = call(NetworkWire.LYRICS, JSONObject().put("uri", uri), SHORT_MS) { v ->
        (v as? JSONObject)?.let(NetworkWire::lyrics)?.takeIf { it.text.isNotBlank() && it.text.length <= MAX_LYRICS }
            ?.let { it.copy(credit = it.credit?.take(MAX_TEXT)) }
    }

    override suspend fun video(uri: String, maxHeight: Int): NetVideo? {
        // A plugin built before the call would answer "unknown call": not asked at all.
        if (info.sdkVersionCode < VIDEO_SINCE) return null
        return call(NetworkWire.VIDEO, JSONObject().put("uri", uri).put("maxHeight", maxHeight), LIST_MS) { v ->
            val video = (v as? JSONObject)?.let(NetworkWire::video) ?: return@call null
            video.copy(
                stream = video.stream.copy(
                    uri = Web.media(video.stream.uri) ?: throw IOException("${info.label} gave no web address for the video"),
                    headers = checked(video.stream.headers),
                    loudnessLufs = null,
                ),
                title = video.title.take(MAX_TEXT),
                thumbnail = Web.picture(video.thumbnail),
            )
        }
    }

    override suspend fun find(song: NetTrack): List<NetTrack>? {
        if (info.sdkVersionCode < FIND_SINCE) return null
        return call(NetworkWire.FIND, JSONObject().put("song", NetworkWire.track(song)), SHORT_MS) { v ->
            (v as? JSONArray)?.let { NetworkWire.tracks(it).take(MAX_FOUND).mapNotNull(::checked) }
        }
    }

    override suspend fun exportSettings(): String? {
        if (info.sdkVersionCode < SETTINGS_SINCE) return null
        return call(NetworkWire.EXPORT_SETTINGS, JSONObject(), SHORT_MS) { v ->
            (v as? String)?.also { if (it.length > MAX_SETTINGS) throw IOException("${info.label} gave settings over ${MAX_SETTINGS shr 10} KB") }
        }
    }

    override suspend fun importSettings(settings: String) {
        if (info.sdkVersionCode < SETTINGS_SINCE) return
        call(NetworkWire.IMPORT_SETTINGS, JSONObject().put("settings", settings), SHORT_MS) {}
    }

    override suspend fun feed(): List<NetTrack> =
        call(NetworkWire.FEED, JSONObject(), LIST_MS) { v -> NetworkWire.tracks(v as JSONArray).take(MAX_ROWS).mapNotNull(::checked) }

    private fun owns(uri: String) = NetUris.schemeOf(uri) == info.scheme

    /** A song another source owns, or under another scheme, would play through the wrong plugin. */
    private fun checked(t: NetTrack): NetTrack? = t.takeIf { owns(it.uri) && it.uri.length <= MAX_TEXT }?.copy(
        title = t.title.take(MAX_TEXT), artist = t.artist?.take(MAX_TEXT), album = t.album?.take(MAX_TEXT),
        thumbnail = Web.picture(t.thumbnail),
        artistId = t.artistId?.takeIf { it.length <= MAX_TEXT }, albumId = t.albumId?.takeIf { it.length <= MAX_TEXT },
        year = t.year.takeIf { it in 1000..9999 } ?: 0, genre = t.genre?.take(MAX_TEXT),
        trackNumber = t.trackNumber.takeIf { it in 1..9999 } ?: 0,
        isrc = NetworkWire.isrc(t.isrc),
    )

    /**
     * Headers a plugin may add to its stream: names as HTTP spells them, values on one line, none
     * of those that steer the transfer, where a wrong one would break seeking or the cache.
     */
    private fun checked(headers: Map<String, String>): Map<String, String> = headers.entries
        .filter { (name, value) ->
            name.matches(HEADER_NAME) && name.lowercase() !in TRANSFER_HEADERS &&
                value.length <= MAX_HEADER && value.none { it == '\r' || it == '\n' }
        }
        .take(MAX_HEADERS)
        .associate { it.key to it.value }

    private fun checked(l: NetList) = l.copy(
        title = l.title.take(MAX_TEXT), author = l.author?.take(MAX_TEXT),
        tracks = l.tracks.take(MAX_LIST).mapNotNull(::checked),
    )

    private fun checked(r: NetResult): NetResult? = when (r) {
        is NetResult.Song -> checked(r.track)?.let(NetResult::Song)
        is NetResult.Artist -> r.copy(name = r.name.take(MAX_TEXT), caption = r.caption?.take(MAX_TEXT), thumbnail = Web.picture(r.thumbnail))
        is NetResult.Album -> r.copy(title = r.title.take(MAX_TEXT), caption = r.caption?.take(MAX_TEXT), thumbnail = Web.picture(r.thumbnail))
        is NetResult.Playlist -> r.copy(title = r.title.take(MAX_TEXT), caption = r.caption?.take(MAX_TEXT), thumbnail = Web.picture(r.thumbnail))
    }

    private suspend fun <T> call(method: String, args: JSONObject, timeoutMs: Long, read: (Any?) -> T): T {
        // A call stuck in the plugin holds its thread until the plugin answers or dies; past a few
        // such calls the plugin is treated as out of reach rather than given more threads.
        if (inFlight.get() >= MAX_IN_FLIGHT) throw IOException("${info.label} is not answering")
        val raw = try {
            withTimeout(timeoutMs) { blocking { send(method, args) } }
        } catch (e: TimeoutCancellationException) {
            throw IOException("${info.label} did not answer within ${timeoutMs / 1000} s")
        }
        return try {
            read(raw)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            // Malformed JSON, a wrong type: thrown on, a RuntimeException would end the app.
            throw IOException("${info.label} answered what this app cannot read", e)
        }
    }

    /** Runs [block] on a thread of its own and lets the caller stop waiting; the thread is left to finish. */
    private suspend fun <T> blocking(block: () -> T): T = suspendCancellableCoroutine { cont ->
        inFlight.incrementAndGet()
        CALLS.execute {
            try {
                cont.resume(block())
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            } finally {
                inFlight.decrementAndGet()
            }
        }
    }

    private fun send(method: String, args: JSONObject): Any? {
        // Unstable: a plugin that crashes or is updated mid-call costs this call, not the app.
        // A stable reference would take the app's process down with the plugin's.
        val client = resolver.acquireUnstableContentProviderClient(info.authority)
            ?: throw IOException("${info.label} is not installed")
        val (read, write) = ParcelFileDescriptor.createPipe()
        try {
            val out = try {
                client.call(method, null, Bundle().apply {
                    putString(NetworkWire.KEY_ARGS, args.toString())
                    putInt(NetworkWire.KEY_VERSION_CODE, NetworkSdk.VERSION_CODE)
                    putParcelable(NetworkWire.KEY_PIPE, write)
                })
            } catch (e: Exception) {
                throw IOException("${info.label} stopped answering", e)
            } finally {
                client.close()
                // The plugin holds its own copy: once it closes that, the pipe's read ends.
                write.close()
            } ?: throw IOException("${info.label} answered nothing")
            out.getString(NetworkWire.KEY_ERROR)?.let { message ->
                val text = "${info.label}: ${message.take(MAX_TEXT)}"
                // A reason this app does not know yet reads as OTHER, still unavailable.
                out.getString(NetworkWire.KEY_REASON)?.let { r ->
                    throw NetUnavailable(runCatching { NetUnavailable.Reason.valueOf(r) }.getOrDefault(NetUnavailable.Reason.OTHER), text)
                }
                throw IOException(text)
            }
            val result = if (out.getBoolean(NetworkWire.KEY_PIPED)) readPipe(read)
                else out.getString(NetworkWire.KEY_RESULT) ?: throw IOException("${info.label} answered nothing")
            return JSONObject(result).opt("v").takeUnless { it == JSONObject.NULL }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("${info.label} answered what this app cannot read", e)
        } finally {
            read.close()
        }
    }

    /** A reply sent by pipe ([NetworkWire.KEY_PIPE]), up to [MAX_PIPED_BYTES]. */
    private fun readPipe(read: ParcelFileDescriptor): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        val input = FileInputStream(read.fileDescriptor)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (bytes.size() + n > MAX_PIPED_BYTES) throw IOException("${info.label} answered more than ${MAX_PIPED_BYTES shr 20} MB")
            bytes.write(buffer, 0, n)
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val SHORT_MS = 15_000L
        /** [NetworkSdk.VERSION_CODE] of the release that added [NetworkSource.video]. */
        const val VIDEO_SINCE = 20
        /** Of the release that added [NetworkSource.exportSettings] and [NetworkSource.importSettings]. */
        const val SETTINGS_SINCE = 20

        /** [NetworkSdk.VERSION_CODE] of the release that added [NetworkSource.find]. */
        const val FIND_SINCE = 30

        /** Enough to choose among: one recording seldom has more versions in a service. */
        const val MAX_FOUND = 20
        /** Characters of a plugin's settings ([NetworkSource.exportSettings]). */
        const val MAX_SETTINGS = 64 shl 10
        const val LIST_MS = 30_000L
        const val MAX_IN_FLIGHT = 4
        const val MAX_ROWS = 200
        const val MAX_LIST = 5_000
        const val MAX_TEXT = 500
        const val MAX_ABOUT = 2000
        const val MAX_RELATED = 30
        /** A long song's Enhanced LRC runs to some 20 000 characters. */
        const val MAX_LYRICS = 200_000
        const val MAX_HEADERS = 16
        const val MAX_HEADER = 4096
        val HEADER_NAME = Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,64}")
        val TRANSFER_HEADERS = setOf(
            "host", "range", "if-range", "content-length", "transfer-encoding", "connection", "upgrade",
            "te", "trailer", "keep-alive", "proxy-connection", "accept-encoding", "expect",
        )
        // 5000 songs of YouTube-like rows run to about 2.5 MB.
        const val MAX_PIPED_BYTES = 16 shl 20

        // Threads for calls into plugins; idle ones end, so a quiet app holds none.
        val CALLS = Executors.newCachedThreadPool { r -> Thread(r, "network-source").apply { isDaemon = true } }
    }
}
