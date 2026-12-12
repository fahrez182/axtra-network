package frb.axtra.network

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamCacheTest {
    private fun read(cache: String?) = NetworkWire.stream(
        JSONObject().put("uri", "https://example.com/a").apply { cache?.let { put("cache", it) } },
    ).cache

    /** A plugin from before 0.2.0 names no rule: its songs are kept, as they always were. */
    @Test
    fun noRuleIsKeep() = assertEquals(NetStream.Cache.KEEP, read(null))

    @Test
    fun theRuleCrossesTheWire() {
        val sent = NetStream("https://example.com/a", "audio/mpeg", 0, 0, 60, cache = NetStream.Cache.NONE)
        assertEquals(NetStream.Cache.NONE, NetworkWire.stream(NetworkWire.stream(sent)).cache)
    }

    /** A rule a later SDK adds is read as the strictest one known, never as leave to keep. */
    @Test
    fun anUnknownRuleIsNone() = assertEquals(NetStream.Cache.NONE, read("later"))

    /** Settings cross as given; a plugin without them answers null and takes nothing. */
    @Test
    fun settingsCrossTheWire() = runBlocking {
        var taken: String? = null
        val source = object : NetworkSource by NetworkSources.blocking(JavaSource()) {
            override suspend fun exportSettings() = """{"server":"10.0.2.2:8080"}"""
            override suspend fun importSettings(settings: String) { taken = settings }
        }
        assertEquals("""{"server":"10.0.2.2:8080"}""", NetworkWire.serve(source, NetworkWire.EXPORT_SETTINGS, JSONObject()))
        NetworkWire.serve(source, NetworkWire.IMPORT_SETTINGS, JSONObject().put("settings", "x"))
        assertEquals("x", taken)
        assertEquals(JSONObject.NULL, NetworkWire.serve(NetworkSources.blocking(JavaSource()), NetworkWire.EXPORT_SETTINGS, JSONObject()))
        assertNull(NetworkSources.blocking(JavaSource()).exportSettings())
    }
}
