package frb.axtra.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class JavaPluginTest {
    private val source = NetworkSources.blocking(JavaSource())

    /** A source written in Java answers as a Kotlin one does: the app cannot tell them apart. */
    @Test
    fun aJavaSourceAnswersThroughTheAdapter() = runBlocking {
        val hit = source.search("x", NetKind.SONGS).single() as NetResult.Song
        assertEquals("javademo:1", hit.track.uri)
        assertNull(hit.track.album)
        assertEquals(NetList.Kind.PLAYLIST, source.playlist("p").kind)
        assertEquals(NetList.Kind.ALBUM, source.album("a").kind)
        assertEquals("https://music.example.com/1", source.stream("javademo:1").uri)
        assertNull(source.link("hello"))
    }

    /** Its IOException reaches the caller as itself, the error every app caller already handles. */
    @Test
    fun aJavaIOExceptionStaysOne() = runBlocking {
        val e = runCatching { source.artist("x") }.exceptionOrNull()
        assertTrue(e is IOException)
    }
}
