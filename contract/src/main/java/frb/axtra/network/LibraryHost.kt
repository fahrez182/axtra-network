package frb.axtra.network

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import frb.axtra.network.NetworkWire.text
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Semaphore

/**
 * The app's side of [AxtraLibrary]: what the app answers a plugin about its Library. Every call
 * names the plugin, already checked by [LibraryHostProvider] against the caller's uid and against
 * the access the listener chose for it.
 */
interface LibraryHost {
    /** What the listener chose for [packageName]; [LibraryAccess.NONE] unless it is approved now. */
    fun access(packageName: String): LibraryAccess

    suspend fun songs(packageName: String, offset: Int, limit: Int): List<LibrarySong>
    suspend fun playlists(packageName: String): List<LibraryPlaylist>
    suspend fun playlist(packageName: String, id: Long, offset: Int, limit: Int): List<LibraryEntry>
    suspend fun createPlaylist(packageName: String, name: String): Long
    suspend fun add(packageName: String, playlistId: Long, songIds: List<Long>): Int
    suspend fun addTracks(packageName: String, playlistId: Long, tracks: List<NetTrack>): Int
    suspend fun remove(packageName: String, playlistId: Long, positions: List<Int>): Int
    suspend fun move(packageName: String, playlistId: Long, order: List<Int>)
    suspend fun deletePlaylist(packageName: String, id: Long)
}

/**
 * The app's door for [AxtraLibrary], declared exported with the
 * `frb.axtra.network.action.LIBRARY` filter. Anyone may knock; only an approved plugin with
 * enough access is answered, and the plugin is known by the uid Binder reports, never by what it
 * says of itself.
 */
abstract class LibraryHostProvider : ContentProvider() {

    protected abstract fun host(): LibraryHost

    // A plugin that loops cannot hold every binder thread of the app.
    private val gate = Semaphore(MAX_CALLS)

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle().apply { putInt(NetworkWire.KEY_VERSION_CODE, NetworkSdk.VERSION_CODE) }
        try {
            val caller = caller() ?: throw LibraryRefused(LibraryRefused.Reason.NO_ACCESS, "Unknown caller")
            if (!gate.tryAcquire()) throw LibraryRefused(LibraryRefused.Reason.TOO_MUCH, "Too many calls at once")
            try {
                val args = (extras?.getString(NetworkWire.KEY_ARGS) ?: arg)?.let(::JSONObject) ?: JSONObject()
                val result = runBlocking { LibraryWire.serve(host(), caller, method, args) }
                out.putString(NetworkWire.KEY_RESULT, JSONObject().put("v", result).toString())
            } finally {
                gate.release()
            }
        } catch (e: LibraryRefused) {
            out.putString(NetworkWire.KEY_ERROR, e.message)
            out.putString(LibraryWire.KEY_REASON, e.reason.name)
        } catch (e: Exception) {
            out.putString(NetworkWire.KEY_ERROR, "${e.javaClass.simpleName}: ${e.message}")
        }
        return out
    }

    /** The calling package, only when the system vouches for it and its uid owns it. */
    private fun caller(): String? {
        val pkg = callingPackage ?: return null
        val owned = context?.packageManager?.getPackagesForUid(Binder.getCallingUid())
        return pkg.takeIf { owned?.contains(it) == true }
    }

    final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    final override fun getType(uri: Uri): String? = null
    final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val MAX_CALLS = 4
    }
}

/** The calls of [AxtraLibrary], as JSON both ways like [NetworkWire]. */
internal object LibraryWire {
    const val KEY_REASON = "reason"

    const val ACCESS = "access"
    const val SONGS = "songs"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST = "playlist"
    const val CREATE = "createPlaylist"
    const val ADD = "add"
    const val ADD_TRACKS = "addTracks"
    const val REMOVE = "remove"
    const val MOVE = "move"
    const val DELETE = "deletePlaylist"

    const val MAX_NAME = 100

    private val CHANGES = setOf(CREATE, ADD, ADD_TRACKS, REMOVE, MOVE, DELETE)

    suspend fun serve(host: LibraryHost, caller: String, method: String, a: JSONObject): Any {
        val access = host.access(caller)
        if (method == ACCESS) return access.name
        if (access == LibraryAccess.NONE) throw refused(LibraryRefused.Reason.NO_ACCESS, "Library access is off for this plugin")
        if (method in CHANGES && access != LibraryAccess.EDIT) throw refused(LibraryRefused.Reason.READ_ONLY, "This plugin may only read the Library")
        return when (method) {
            SONGS -> JSONArray(host.songs(caller, a.optInt("offset").coerceAtLeast(0), limit(a)).map(::song))
            PLAYLISTS -> JSONArray(host.playlists(caller).map(::playlist))
            PLAYLIST -> JSONArray(host.playlist(caller, a.getLong("id"), a.optInt("offset").coerceAtLeast(0), limit(a)).map(::entry))
            CREATE -> host.createPlaylist(caller, a.getString("name").trim().take(MAX_NAME).ifEmpty { throw IllegalArgumentException("no name") })
            ADD -> host.add(caller, a.getLong("id"), longs(a.getJSONArray("songs")))
            ADD_TRACKS -> host.addTracks(caller, a.getLong("id"), NetworkWire.tracks(capped(a.getJSONArray("tracks"))))
            REMOVE -> host.remove(caller, a.getLong("id"), ints(a.getJSONArray("positions")))
            MOVE -> { host.move(caller, a.getLong("id"), ints(a.getJSONArray("order"))); JSONObject.NULL }
            DELETE -> { host.deletePlaylist(caller, a.getLong("id")); JSONObject.NULL }
            else -> throw UnsupportedOperationException("unknown call $method")
        }
    }

    private fun refused(reason: LibraryRefused.Reason, message: String) = LibraryRefused(reason, message)

    private fun limit(a: JSONObject): Int {
        val limit = a.optInt("limit", AxtraLibrary.MAX_PAGE)
        if (limit > AxtraLibrary.MAX_PAGE) throw refused(LibraryRefused.Reason.TOO_MUCH, "At most ${AxtraLibrary.MAX_PAGE} at once")
        return limit.coerceAtLeast(0)
    }

    // A move names every place of the playlist, so it alone may be longer than a page.
    private fun capped(a: JSONArray, max: Int = AxtraLibrary.MAX_PAGE): JSONArray {
        if (a.length() > max) throw refused(LibraryRefused.Reason.TOO_MUCH, "At most $max at once")
        return a
    }

    private fun longs(a: JSONArray) = capped(a).let { (0 until it.length()).map(it::getLong) }
    private fun ints(a: JSONArray) = capped(a, MAX_ORDER).let { (0 until it.length()).map(it::getInt) }
    private const val MAX_ORDER = 20_000

    fun song(s: LibrarySong) = JSONObject()
        .put("id", s.id).put("title", s.title).put("artist", s.artist ?: JSONObject.NULL)
        .put("album", s.album ?: JSONObject.NULL).put("durationMs", s.durationMs).put("uri", s.uri ?: JSONObject.NULL)

    fun song(o: JSONObject) = LibrarySong(
        id = o.getLong("id"),
        title = o.optString("title"),
        artist = o.text("artist"),
        album = o.text("album"),
        durationMs = o.optLong("durationMs"),
        uri = o.text("uri"),
    )

    fun entry(e: LibraryEntry) = JSONObject().put("position", e.position).put("song", song(e.song))
    fun entry(o: JSONObject) = LibraryEntry(o.getInt("position"), song(o.getJSONObject("song")))

    fun playlist(p: LibraryPlaylist) = JSONObject().put("id", p.id).put("name", p.name).put("size", p.size).put("yours", p.yours)
    fun playlist(o: JSONObject) = LibraryPlaylist(o.getLong("id"), o.optString("name"), o.optInt("size"), o.optBoolean("yours"))
}
