package frb.axtra.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * A plugin's way into the Library and playlists of the app hosting it, as far as the listener let
 * it ([LibraryAccess], chosen on the plugin's sheet in the app). Since 0.2.0.
 *
 * Every call blocks on Binder and may start the app's process: call from a worker thread. A
 * refusal is a [LibraryRefused] naming why; anything else that goes wrong is an [IOException].
 *
 * Changes are the listener's to see: the app tells them as they happen, lists them by plugin, and
 * lets each be undone. Change only what the listener asked for on your own screens.
 */
class AxtraLibrary private constructor(context: Context, val host: NetworkHost.Host, private val authority: String) {

    private val resolver = context.applicationContext.contentResolver

    /** What the listener chose for this plugin, now. Never refused. */
    fun access(): LibraryAccess =
        runCatching { LibraryAccess.valueOf(call(LibraryWire.ACCESS, JSONObject()) as String) }.getOrDefault(LibraryAccess.NONE)

    /** The Library's songs, newest first; fewer than [limit] (at most [MAX_PAGE]) at the end. */
    @JvmOverloads
    fun songs(offset: Int, limit: Int = MAX_PAGE): List<LibrarySong> =
        array(LibraryWire.SONGS, JSONObject().put("offset", offset).put("limit", limit)).map(LibraryWire::song)

    fun playlists(): List<LibraryPlaylist> = array(LibraryWire.PLAYLISTS, JSONObject()).map(LibraryWire::playlist)

    /** A playlist's places in order, a page at a time like [songs]. */
    @JvmOverloads
    fun playlist(id: Long, offset: Int = 0, limit: Int = MAX_PAGE): List<LibraryEntry> =
        array(LibraryWire.PLAYLIST, JSONObject().put("id", id).put("offset", offset).put("limit", limit)).map(LibraryWire::entry)

    /** Makes a playlist, named up to 100 characters, and returns its id. Needs [LibraryAccess.EDIT]. */
    fun createPlaylist(name: String): Long = (call(LibraryWire.CREATE, JSONObject().put("name", name)) as Number).toLong()

    /**
     * Adds songs of the Library by [LibrarySong.id] to the end of a playlist, at most [MAX_PAGE];
     * one already in it is left where it is. Returns how many were added.
     */
    fun add(playlistId: Long, songIds: List<Long>): Int =
        (call(LibraryWire.ADD, JSONObject().put("id", playlistId).put("songs", JSONArray(songIds))) as Number).toInt()

    /**
     * Adds this plugin's own songs (its scheme only) to the end of a playlist, bringing them into
     * the Library first, at most [MAX_PAGE]. Returns how many were added.
     */
    fun addTracks(playlistId: Long, tracks: List<NetTrack>): Int =
        (call(LibraryWire.ADD_TRACKS, JSONObject().put("id", playlistId).put("tracks", JSONArray(tracks.map(NetworkWire::track)))) as Number).toInt()

    /** Takes places out of a playlist by [LibraryEntry.position]. Returns how many were there. */
    fun remove(playlistId: Long, positions: List<Int>): Int =
        (call(LibraryWire.REMOVE, JSONObject().put("id", playlistId).put("positions", JSONArray(positions))) as Number).toInt()

    /**
     * Puts a playlist in a new order: [order] holds every [LibraryEntry.position] it has now, in
     * the order wanted. One that no longer matches (a place added or taken out meanwhile) is
     * refused as [LibraryRefused.Reason.NOT_FOUND]: read the playlist again.
     */
    fun move(playlistId: Long, order: List<Int>) {
        call(LibraryWire.MOVE, JSONObject().put("id", playlistId).put("order", JSONArray(order)))
    }

    /** Deletes a playlist this plugin made ([LibraryPlaylist.yours]); any other is refused. */
    fun deletePlaylist(id: Long) {
        call(LibraryWire.DELETE, JSONObject().put("id", id))
    }

    private fun array(method: String, args: JSONObject): List<JSONObject> {
        val a = call(method, args) as? JSONArray ?: throw IOException("${host.label} answered what this plugin cannot read")
        return (0 until a.length()).map(a::getJSONObject)
    }

    private fun call(method: String, args: JSONObject): Any? {
        val out = try {
            resolver.call(Uri.parse("content://$authority"), method, null, Bundle().apply {
                putString(NetworkWire.KEY_ARGS, args.toString())
                putInt(NetworkWire.KEY_VERSION_CODE, NetworkSdk.VERSION_CODE)
            })
        } catch (e: Exception) {
            throw IOException("${host.label} stopped answering", e)
        } ?: throw IOException("${host.label} answered nothing")
        out.getString(NetworkWire.KEY_ERROR)?.let { message ->
            val reason = out.getString(LibraryWire.KEY_REASON) ?: throw IOException("${host.label}: $message")
            throw LibraryRefused(runCatching { LibraryRefused.Reason.valueOf(reason) }.getOrDefault(LibraryRefused.Reason.OTHER), message)
        }
        val result = out.getString(NetworkWire.KEY_RESULT) ?: throw IOException("${host.label} answered nothing")
        return JSONObject(result).opt("v").takeUnless { it == JSONObject.NULL }
    }

    companion object {
        /** The most songs or places in one call. */
        const val MAX_PAGE = 500

        /** The filter of the app's provider that answers this class ([LibraryHostProvider]). */
        const val ACTION_LIBRARY = "frb.axtra.network.action.LIBRARY"

        private const val SINCE = 20

        /**
         * The app hosting plugins that has a Library to offer, the [NetworkHost.preferred] one
         * first; null when none on the phone has (none installed, or all older than 0.2.0).
         */
        @JvmStatic
        fun connect(context: Context): AxtraLibrary? {
            val pm = context.packageManager
            val hosts = NetworkHost.hosts(context).filter { it.versionCode >= SINCE }
            val preferred = NetworkHost.preferred(context)
            return hosts.sortedByDescending { it.packageName == preferred?.packageName }.firstNotNullOfOrNull { host ->
                pm.queryIntentContentProviders(Intent(ACTION_LIBRARY).setPackage(host.packageName), 0)
                    .firstNotNullOfOrNull { it.providerInfo?.authority?.substringBefore(';') }
                    ?.let { AxtraLibrary(context, host, it) }
            }
        }
    }
}
