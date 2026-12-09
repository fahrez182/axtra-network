package frb.axeron.network.sample

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Where a real plugin signs in or takes its server's address: the service's own matters stay here. */
class SampleSettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "Sample source settings"
            textSize = 20f
            setPadding(48, 160, 48, 48)
        })
    }
}
