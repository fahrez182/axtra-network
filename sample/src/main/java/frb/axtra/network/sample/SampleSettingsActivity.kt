package frb.axtra.network.sample

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import frb.axtra.network.NetworkHost

/**
 * Where a real plugin signs in or takes its server's address: the service's own matters stay here.
 * It also says whether Axtra MP can use it, since Android installs a plugin whatever the app's version.
 */
class SampleSettingsActivity : Activity() {
    override fun onResume() {
        super.onResume()
        val host = when (NetworkHost.status(this)) {
            NetworkHost.Status.READY -> "Axtra MP is ready for this plugin."
            NetworkHost.Status.MISSING -> "Install Axtra MP to use this plugin."
            NetworkHost.Status.TOO_OLD -> "Update Axtra MP to use this plugin."
        }
        setContentView(TextView(this).apply {
            text = "Sample source settings\n\n$host"
            textSize = 20f
            setPadding(48, 160, 48, 48)
        })
    }
}
