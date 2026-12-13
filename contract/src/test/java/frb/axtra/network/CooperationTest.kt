package frb.axtra.network

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CooperationTest {

    private val song = NetTrack("other:1", "Sweet", "Cigarettes After Sex", 291_000, null, isrc = "USX9P1700012")

    @Test
    fun theIsrcCrossesTheWire() {
        assertEquals("USX9P1700012", NetworkWire.track(NetworkWire.track(song)).isrc)
        assertNull(NetworkWire.track(NetworkWire.track(song.copy(isrc = null))).isrc)
    }

    /** A plugin that does not answer find says null, and the app searches it by words instead. */
    @Test
    fun findUnansweredIsNull() = runBlocking {
        assertEquals(JSONObject.NULL, NetworkWire.serve(NetworkSources.blocking(JavaSource()), NetworkWire.FIND, JSONObject().put("song", NetworkWire.track(song))))
    }

    @Test
    fun findCrossesTheWire() = runBlocking {
        val source = object : NetworkSource by NetworkSources.blocking(JavaSource()) {
            override suspend fun find(song: NetTrack) = listOf(NetTrack("java:9", song.title, song.artist, song.durationMs, null, isrc = song.isrc))
        }
        val a = NetworkWire.serve(source, NetworkWire.FIND, JSONObject().put("song", NetworkWire.track(song))) as JSONArray
        assertEquals(listOf("java:9"), NetworkWire.tracks(a).map { it.uri })
        assertEquals("USX9P1700012", NetworkWire.tracks(a).single().isrc)
    }

    @Test
    fun anIsrcIsShapedAsOne() {
        assertEquals("USX9P1700012", NetworkWire.isrc("USX9P1700012"))
        assertEquals("USX9P1700012", NetworkWire.isrc("us-x9p-17-00012"))
        assertNull(NetworkWire.isrc("123"))
        assertNull(NetworkWire.isrc(null))
    }

    @Test
    fun aReasonKeepsItsName() {
        val e = NetUnavailable(NetUnavailable.Reason.REGION)
        assertEquals("REGION", e.message)
        assertTrue(e is java.io.IOException)
    }
}
