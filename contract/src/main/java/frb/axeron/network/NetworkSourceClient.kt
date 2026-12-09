package frb.axeron.network

import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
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
            )
        }
    }

    override suspend fun song(uri: String) =
        call(NetworkWire.SONG, JSONObject().put("uri", uri), SHORT_MS) { checked(NetworkWire.track(it as JSONObject)) ?: throw IOException("${info.label} named a song not its own") }

    override suspend fun similar(uri: String) =
        call(NetworkWire.SIMILAR, JSONObject().put("uri", uri), LIST_MS) { v -> NetworkWire.tracks(v as JSONArray).take(MAX_ROWS).mapNotNull(::checked) }

    override suspend fun stream(uri: String) = call(NetworkWire.STREAM, JSONObject().put("uri", uri), SHORT_MS) { v ->
        val s = NetworkWire.stream(v as JSONObject)
        s.copy(uri = Web.media(s.uri) ?: throw IOException("${info.label} gave no web address to play"))
    }

    override suspend fun link(text: String): NetLink? = call(NetworkWire.LINK, JSONObject().put("text", text), SHORT_MS) { v ->
        (v as? JSONObject)?.let(NetworkWire::link)?.takeUnless { it is NetLink.Song && !owns(it.uri) }
    }

    private fun owns(uri: String) = NetUris.schemeOf(uri) == info.scheme

    /** A song another source owns, or under another scheme, would play through the wrong plugin. */
    private fun checked(t: NetTrack): NetTrack? = t.takeIf { owns(it.uri) && it.uri.length <= MAX_TEXT }?.copy(
        title = t.title.take(MAX_TEXT), artist = t.artist?.take(MAX_TEXT), album = t.album?.take(MAX_TEXT),
        thumbnail = Web.picture(t.thumbnail),
    )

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
        val out = try {
            client.call(method, null, Bundle().apply { putString(NetworkWire.KEY_ARGS, args.toString()) })
        } catch (e: Exception) {
            throw IOException("${info.label} stopped answering", e)
        } finally {
            client.close()
        } ?: throw IOException("${info.label} answered nothing")
        try {
            out.getString(NetworkWire.KEY_ERROR)?.let { throw IOException("${info.label}: ${it.take(MAX_TEXT)}") }
            val result = out.getString(NetworkWire.KEY_RESULT) ?: throw IOException("${info.label} answered nothing")
            return JSONObject(result).opt("v").takeUnless { it == JSONObject.NULL }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("${info.label} answered what this app cannot read", e)
        }
    }

    private companion object {
        const val SHORT_MS = 15_000L
        const val LIST_MS = 30_000L
        const val MAX_IN_FLIGHT = 4
        const val MAX_ROWS = 200
        const val MAX_LIST = 5_000
        const val MAX_TEXT = 500

        // Threads for calls into plugins; idle ones end, so a quiet app holds none.
        val CALLS = Executors.newCachedThreadPool { r -> Thread(r, "network-source").apply { isDaemon = true } }
    }
}
