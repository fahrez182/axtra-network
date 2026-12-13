package frb.axtra.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistWireTest {

    private val artist = NetArtist(
        "a1", "wave to earth", null, emptyList(), null, emptyList(),
        description = "A three-piece band from Seoul.",
        related = listOf(NetResult.Artist("a2", "The Black Skirts", null, null)),
    )

    @Test
    fun descriptionAndRelatedCrossTheWire() {
        val back = NetworkWire.artist(NetworkWire.artist(artist))
        assertEquals("A three-piece band from Seoul.", back.description)
        assertEquals(listOf("a2"), back.related.map { it.id })
    }

    /** A 0.2.x plugin sends neither: the defaults, not an error. */
    @Test
    fun anOlderArtistHasNeither() {
        val old = NetworkWire.artist(artist).apply { remove("description"); remove("related") }
        val back = NetworkWire.artist(JSONObject(old.toString()))
        assertNull(back.description)
        assertTrue(back.related.isEmpty())
    }
}
