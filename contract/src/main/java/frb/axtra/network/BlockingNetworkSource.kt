package frb.axtra.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * [NetworkSource] for a plugin written in Java (or any code that blocks): the same calls, as plain
 * methods. Served through [NetworkSources.blocking]. Blocking costs nothing here: the provider
 * answers each call on a binder thread, which waits for the answer either way.
 *
 * Throw [IOException] for a source that cannot answer (offline, refused, not found).
 */
interface BlockingNetworkSource {
    @Throws(IOException::class)
    fun search(query: String, kind: NetKind): List<NetResult>

    @Throws(IOException::class)
    fun playlist(id: String): NetList

    @Throws(IOException::class)
    fun album(id: String): NetList

    @Throws(IOException::class)
    fun artist(id: String): NetArtist

    @Throws(IOException::class)
    fun song(uri: String): NetTrack

    /** Songs like [uri], the song itself left out (the service's radio for it). */
    @Throws(IOException::class)
    fun similar(uri: String): List<NetTrack>

    @Throws(IOException::class)
    fun stream(uri: String): NetStream

    /** What [text] points at, or null when it is no link of this source (then it is a search). */
    @Throws(IOException::class)
    fun link(text: String): NetLink?

    /** The words of [uri], or null when the source has none (the app then looks elsewhere). */
    @Throws(IOException::class)
    fun lyrics(uri: String): NetLyrics? = null

    /** See [NetworkSource.video]. */
    fun video(uri: String, maxHeight: Int): NetVideo? = null

    /** See [NetworkSource.find]. */
    @Throws(IOException::class)
    fun find(song: NetTrack): List<NetTrack>? = null

    /** Songs the service would offer this listener now, as candidates; see [NetworkSource.feed]. */
    @Throws(IOException::class)
    fun feed(): List<NetTrack> = emptyList()

    /** See [NetworkSource.exportSettings]. */
    @Throws(IOException::class)
    fun exportSettings(): String? = null

    /** See [NetworkSource.importSettings]. */
    @Throws(IOException::class)
    fun importSettings(settings: String) {}
}

/** [source] as a [NetworkSource]; off the caller's thread, should one call it from a coroutine on the main one. */
internal class BlockingAdapter(private val source: BlockingNetworkSource) : NetworkSource {
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
    override suspend fun search(query: String, kind: NetKind) = io { source.search(query, kind) }
    override suspend fun playlist(id: String) = io { source.playlist(id) }
    override suspend fun album(id: String) = io { source.album(id) }
    override suspend fun artist(id: String) = io { source.artist(id) }
    override suspend fun song(uri: String) = io { source.song(uri) }
    override suspend fun similar(uri: String) = io { source.similar(uri) }
    override suspend fun stream(uri: String) = io { source.stream(uri) }
    override suspend fun link(text: String) = io { source.link(text) }
    override suspend fun lyrics(uri: String) = io { source.lyrics(uri) }
    override suspend fun video(uri: String, maxHeight: Int) = io { source.video(uri, maxHeight) }
    override suspend fun find(song: NetTrack) = io { source.find(song) }
    override suspend fun feed() = io { source.feed() }
    override suspend fun exportSettings() = io { source.exportSettings() }
    override suspend fun importSettings(settings: String) = io { source.importSettings(settings) }
}
