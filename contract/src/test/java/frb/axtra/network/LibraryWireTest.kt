package frb.axtra.network

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The door's own checks, before the app's Library is reached. */
class LibraryWireTest {

    private class Host(var access: LibraryAccess) : LibraryHost {
        val calls = mutableListOf<String>()
        override fun access(packageName: String) = access
        override suspend fun songs(packageName: String, offset: Int, limit: Int) = emptyList<LibrarySong>().also { calls += "songs $offset $limit" }
        override suspend fun playlists(packageName: String) = listOf(LibraryPlaylist(7, "Mix", 2, yours = false))
        override suspend fun playlist(packageName: String, id: Long, offset: Int, limit: Int) = emptyList<LibraryEntry>()
        override suspend fun createPlaylist(packageName: String, name: String) = 1L.also { calls += "create $name" }
        override suspend fun add(packageName: String, playlistId: Long, songIds: List<Long>) = songIds.size.also { calls += "add" }
        override suspend fun addTracks(packageName: String, playlistId: Long, tracks: List<NetTrack>) = tracks.size
        override suspend fun remove(packageName: String, playlistId: Long, positions: List<Int>) = positions.size
        override suspend fun move(packageName: String, playlistId: Long, order: List<Int>) {}
        override suspend fun deletePlaylist(packageName: String, id: Long) {}
    }

    private fun refusal(host: Host, method: String, args: JSONObject = JSONObject()) =
        (runCatching { runBlocking { LibraryWire.serve(host, "p", method, args) } }.exceptionOrNull() as? LibraryRefused)?.reason

    @Test
    fun accessIsAlwaysAnswered() = runBlocking {
        assertEquals("NONE", LibraryWire.serve(Host(LibraryAccess.NONE), "p", LibraryWire.ACCESS, JSONObject()))
    }

    @Test
    fun noneSeesNothing() {
        assertEquals(LibraryRefused.Reason.NO_ACCESS, refusal(Host(LibraryAccess.NONE), LibraryWire.PLAYLISTS))
    }

    @Test
    fun readReadsAndChangesNothing() = runBlocking {
        val host = Host(LibraryAccess.READ)
        val lists = LibraryWire.serve(host, "p", LibraryWire.PLAYLISTS, JSONObject()) as JSONArray
        assertEquals(LibraryPlaylist(7, "Mix", 2, false), LibraryWire.playlist(lists.getJSONObject(0)))
        val add = JSONObject().put("id", 7).put("songs", JSONArray(listOf(1)))
        assertEquals(LibraryRefused.Reason.READ_ONLY, refusal(host, LibraryWire.ADD, add))
        assertEquals(LibraryRefused.Reason.READ_ONLY, refusal(host, LibraryWire.CREATE, JSONObject().put("name", "x")))
        assertTrue(host.calls.isEmpty())
    }

    @Test
    fun tooMuchAtOnceIsRefused() {
        val host = Host(LibraryAccess.EDIT)
        assertEquals(LibraryRefused.Reason.TOO_MUCH, refusal(host, LibraryWire.SONGS, JSONObject().put("limit", 501)))
        val many = JSONObject().put("id", 7).put("songs", JSONArray((1..501).toList()))
        assertEquals(LibraryRefused.Reason.TOO_MUCH, refusal(host, LibraryWire.ADD, many))
        assertTrue(host.calls.isEmpty())
    }

    @Test
    fun aNameIsTrimmedAndCut() = runBlocking {
        val host = Host(LibraryAccess.EDIT)
        LibraryWire.serve(host, "p", LibraryWire.CREATE, JSONObject().put("name", "  " + "n".repeat(150)))
        assertEquals("create " + "n".repeat(100), host.calls.single())
    }
}
