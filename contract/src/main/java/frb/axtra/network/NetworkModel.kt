package frb.axtra.network

/**
 * What every network source speaks, whatever the service behind it. The app holds these types and
 * nothing of any one service; a plugin APK maps its service onto them (docs/architecture.md K16).
 */

/** What a search can be narrowed to. A source names the ones it answers in [NetSourceInfo.kinds]. */
enum class NetKind { SONGS, ARTISTS, ALBUMS, PLAYLISTS }

/** A catalog URI, `<scheme>:<id>`: the scheme names the source, the id is the source's own. */
object NetUris {
    @JvmStatic
    fun of(scheme: String, id: String): String = "$scheme:$id"

    @JvmStatic
    fun schemeOf(uri: String): String? = uri.substringBefore(':', "").takeIf { it.isNotEmpty() }

    @JvmStatic
    fun idOf(uri: String): String? = uri.substringAfter(':', "").takeIf { it.isNotEmpty() }
}

/**
 * A song as a network source lists it.
 *
 * @param uri its catalog URI: stable, kept in the Library, and played through its source. The URL
 *   that actually serves it may expire, so it is asked for only when the song starts ([NetworkSource.stream]).
 * @param album the release it belongs to, when the source knows it.
 */
data class NetTrack @JvmOverloads constructor(
    val uri: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val thumbnail: String?,
    val album: String? = null,
) {
    /** The source's own id: the Library's `sourceKey`. */
    val id: String get() = NetUris.idOf(uri) ?: uri
}

/** One search hit. Songs can be let in as they are; the rest open into songs first. */
sealed interface NetResult {
    data class Song(val track: NetTrack) : NetResult
    data class Artist(val id: String, val name: String, val caption: String?, val thumbnail: String?) : NetResult
    data class Album(val id: String, val title: String, val caption: String?, val thumbnail: String?) : NetResult
    data class Playlist(val id: String, val title: String, val caption: String?, val thumbnail: String?) : NetResult
}

/**
 * Songs the listener can let in whole: a playlist or an album.
 *
 * @param id what reading it again needs, the source's own; [kind] says which call reads it.
 */
data class NetList @JvmOverloads constructor(
    val id: String,
    val title: String,
    val author: String?,
    val tracks: List<NetTrack>,
    val kind: Kind = Kind.PLAYLIST,
) {
    enum class Kind { PLAYLIST, ALBUM }
}

/**
 * An artist's page, cut to what can be let in: top songs, a playlist of all their songs
 * ([allSongs], when the source has one), and their albums and singles.
 */
data class NetArtist(
    val id: String,
    val name: String,
    val thumbnail: String?,
    val songs: List<NetTrack>,
    val allSongs: String?,
    val albums: List<NetResult.Album>,
)

/** What a pasted text points at, as the source reads its own links. */
sealed interface NetLink {
    /** A song; [playlistId] when it was shared from inside a playlist. */
    data class Song(val uri: String, val playlistId: String?) : NetLink
    data class Playlist(val id: String) : NetLink
    data class Album(val id: String) : NetLink
    data class Artist(val id: String) : NetLink
}

/**
 * Where a song's bytes are now.
 *
 * @param uri a URL any HTTP client can read with ranges, so the app's own player, cache and
 *   audio path stay in charge of the sound.
 * @param expiresInSec how long [uri] is said to stay valid.
 */
data class NetStream(
    val uri: String,
    val mimeType: String,
    val bitrate: Int,
    val contentLength: Long,
    val expiresInSec: Long,
)

/**
 * What the app knows of an installed source without starting it: read from the plugin's
 * manifest, so the player and the covers can route catalog URIs at once.
 *
 * @param scheme the catalog URI scheme its songs carry.
 * @param artwork a cover URL template with `{id}`, for songs kept without their own picture.
 * @param web page URL templates with `{id}`, by what they open (`playlist`, `album`, `artist`, `song`).
 */
data class NetSourceInfo @JvmOverloads constructor(
    val id: String,
    val label: String,
    val scheme: String,
    val kinds: List<NetKind>,
    val artwork: String?,
    val web: Map<String, String>,
    val packageName: String,
    val authority: String,
    /** The protocol the plugin was built for: the app must speak at least this one. */
    val protocol: Int = 1,
) {
    fun artworkFor(uri: String): String? = artwork?.let { t -> NetUris.idOf(uri)?.let { t.replace("{id}", it) } }

    fun webFor(what: String, id: String): String? = web[what]?.replace("{id}", id)
}

/**
 * One network service. The app talks to it across a process boundary ([NetworkSourceClient]); a
 * plugin implements it and serves it through [NetworkSourceProvider]. Every call may throw an
 * [java.io.IOException]: offline, refused, or the plugin gone. From Java, implement
 * [BlockingNetworkSource] instead: these calls suspend.
 */
interface NetworkSource {
    suspend fun search(query: String, kind: NetKind): List<NetResult>
    suspend fun playlist(id: String): NetList
    suspend fun album(id: String): NetList
    suspend fun artist(id: String): NetArtist
    suspend fun song(uri: String): NetTrack

    /** Songs like [uri], the song itself left out (the service's radio for it). */
    suspend fun similar(uri: String): List<NetTrack>
    suspend fun stream(uri: String): NetStream

    /** What [text] points at, or null when it is no link of this source (then it is a search). */
    suspend fun link(text: String): NetLink?
}

/** Reads [list] again, by the call its kind needs. */
suspend fun NetworkSource.load(list: NetList): NetList = when (list.kind) {
    NetList.Kind.PLAYLIST -> playlist(list.id)
    NetList.Kind.ALBUM -> album(list.id)
}
