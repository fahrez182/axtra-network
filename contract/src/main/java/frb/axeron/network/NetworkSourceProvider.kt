package frb.axeron.network

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * A plugin's side: serves its [NetworkSource] to the app through `call()`.
 *
 * A provider, not a bound service: the system starts the plugin's process on the first call, so
 * the app's playback host can resolve a song with no screen and no binding to keep. Each call
 * runs on a binder thread, which may block until the network answers.
 *
 * Declared in the plugin's manifest as exported, with the `frb.axeron.network.action.SOURCE`
 * filter and the meta-data [NetworkSources] reads. Any app may call it; a plugin that wants to
 * answer only some apps says so in [admits].
 */
abstract class NetworkSourceProvider : ContentProvider() {

    protected abstract fun createSource(): NetworkSource

    private val source by lazy { createSource() }

    override fun onCreate(): Boolean = true

    /**
     * Whether the app [callingPackage] may use this source. The system vouches for the name: it is
     * checked against the caller's uid. To answer only an app signed by a known key, compare
     * [android.content.pm.PackageManager.hasSigningCertificate] here.
     */
    protected open fun admits(callingPackage: String?): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle().apply { putInt(NetworkWire.KEY_PROTOCOL, NetworkWire.PROTOCOL) }
        if (!admits(callingPackage)) {
            out.putString(NetworkWire.KEY_ERROR, "This source does not answer $callingPackage")
            return out
        }
        // The app sends args in the extras; [arg] takes them too, so `adb shell content call --arg`
        // can drive a plugin by hand (the shell cannot pass JSON as an extra).
        val args = (extras?.getString(NetworkWire.KEY_ARGS) ?: arg)?.let(::JSONObject) ?: JSONObject()
        try {
            val result = runBlocking { NetworkWire.serve(source, method, args) }
            out.putString(NetworkWire.KEY_RESULT, JSONObject().put("v", result).toString())
        } catch (e: Exception) {
            // Thrown across the boundary it would reach the app as a bare RuntimeException, or
            // not at all; as text it becomes the IOException the app's callers already handle.
            out.putString(NetworkWire.KEY_ERROR, "${e.javaClass.simpleName}: ${e.message}")
        }
        return out
    }

    final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    final override fun getType(uri: Uri): String? = null
    final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
