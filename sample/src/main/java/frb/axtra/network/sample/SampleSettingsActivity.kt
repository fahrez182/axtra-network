package frb.axtra.network.sample

import android.app.Activity
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import frb.axtra.network.AxtraLibrary
import frb.axtra.network.LibraryAccess
import frb.axtra.network.NetTrack
import frb.axtra.network.NetUris
import frb.axtra.network.NetworkHost
import java.io.IOException

/**
 * Optional. A plugin needs no screen: the provider alone is the plugin, and without a screen
 * Axtra MP simply shows no Open button for it. Have one where the service has matters of its own
 * (signing in, a server's address), and to say whether Axtra MP can use the plugin, since Android
 * installs a plugin whatever the app's version.
 */
class SampleSettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.sample_settings)
        findViewById<EditText>(R.id.server).setText(SampleSettings(this).server)
        findViewById<android.view.View>(R.id.library_sync).setOnClickListener { sync() }
    }

    /**
     * AxtraLibrary as a plugin uses it: ask what the listener allowed, then only that. Blocking
     * calls, so on a thread of their own. A real plugin changes playlists only when its listener
     * asks for it, as here with a button.
     */
    private fun sync() {
        val status = findViewById<TextView>(R.id.library_status)
        Thread {
            val text = try {
                val library = AxtraLibrary.connect(this)
                when (library?.access()) {
                    null -> getString(R.string.library_no_host)
                    LibraryAccess.NONE -> getString(R.string.library_off)
                    LibraryAccess.READ -> getString(R.string.library_read, library.songs(0).size, library.playlists().size)
                    LibraryAccess.EDIT -> {
                        val id = library.playlists().firstOrNull { it.yours && it.name == PLAYLIST }?.id ?: library.createPlaylist(PLAYLIST)
                        library.addTracks(id, TRACKS)
                        library.playlist(id).firstOrNull()?.let { library.remove(id, listOf(it.position)) }
                        getString(R.string.library_synced, PLAYLIST)
                    }
                }
            } catch (e: IOException) {
                // LibraryRefused is one too, its message already says why.
                e.message
            }
            runOnUiThread { status.text = text }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        SampleSettings(this).server = findViewById<EditText>(R.id.server).text.toString().trim().ifBlank { null }
    }

    private companion object {
        const val PLAYLIST = "Sample picks"
        val TRACKS = listOf("1" to "First", "2" to "Second", "3" to "Third")
            .map { (id, title) -> NetTrack(NetUris.of("sample", id), title, "Sample Artist", 180_000, null) }
    }

    // On resume: Axtra MP may have been installed or updated while this screen was away.
    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.host_status).setText(
            when (NetworkHost.status(this)) {
                NetworkHost.Status.READY -> R.string.host_ready
                NetworkHost.Status.MISSING -> R.string.host_missing
                NetworkHost.Status.TOO_OLD -> R.string.host_too_old
            },
        )
    }
}
