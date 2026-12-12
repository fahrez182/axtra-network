package frb.axtra.network.sample

import android.app.Activity
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import frb.axtra.network.NetworkHost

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
    }

    override fun onPause() {
        super.onPause()
        SampleSettings(this).server = findViewById<EditText>(R.id.server).text.toString().trim().ifBlank { null }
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
