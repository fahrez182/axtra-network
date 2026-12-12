package frb.axtra.network.sample

import android.content.Context

/** The sample's one setting: the address of the listener's own server, as a real plugin would keep. */
internal class SampleSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sample", Context.MODE_PRIVATE)

    var server: String?
        get() = prefs.getString(KEY_SERVER, null)
        set(value) { prefs.edit().putString(KEY_SERVER, value).apply() }

    private companion object {
        const val KEY_SERVER = "server"
    }
}
