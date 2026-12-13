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
 * @param artistId the source's id for [NetworkSource.artist], so the app can open the artist's page.
 * @param albumId the source's id for [NetworkSource.album], so the app can open the release.
 * @param year the year of release, 0 when unknown.
 * @param genre as the source names it.
 * @param trackNumber its place on [album], from 1; 0 when unknown.
 * @param explicit the source marks its words as explicit; the app shows a mark, and hides nothing.
 */
data class NetTrack @JvmOverloads constructor(
    val uri: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val thumbnail: String?,
    val album: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val year: Int = 0,
    val genre: String? = null,
    val trackNumber: Int = 0,
    val explicit: Boolean = false,
    /**
     * The recording's ISRC ("USUM71703861"), when the service knows it: the same recording in
     * another source is then found for certain. Anything not shaped as one is dropped. Since SDK 0.3.0.
     */
    val isrc: String? = null,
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
 *
 * @param description a few plain sentences about the artist, as the service has them (SDK 0.3.0);
 *   null when it has none. Plain text: no markup, no links.
 * @param related artists the service sets beside this one (SDK 0.3.0), most alike first.
 */
data class NetArtist @JvmOverloads constructor(
    val id: String,
    val name: String,
    val thumbnail: String?,
    val songs: List<NetTrack>,
    val allSongs: String?,
    val albums: List<NetResult.Album>,
    val description: String? = null,
    val related: List<NetResult.Artist> = emptyList(),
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
 * @param bitrate in bits per second (YouTube's `bitrate`, Media3's `Format.bitrate`); 0 when
 *   unknown. Shown beside a lossy song's codec when its container names none.
 * @param expiresInSec how long [uri] is said to stay valid.
 * @param headers sent with every request for [uri] and nothing else, as a service that signs in
 *   by header asks (`Authorization: Bearer ...`). Headers that steer the transfer are dropped by
 *   the app (`Host`, `Range`, `Content-Length` and the like): ranges and caching stay its own.
 *   Casting to a Chromecast fetches [uri] without them.
 * @param loudnessLufs the integrated loudness of what [uri] serves, in LUFS (EBU R 128), when the
 *   source knows it; null when not. The app matches volume by it until it has measured the song
 *   itself, so a song is matched from its first second. From ReplayGain: `-18 - trackGainDb`.
 * @param format how [uri] carries the song: one file, or a playlist of segments. Axtra plays all
 *   three.
 * @param cache whether the app may keep the bytes on the phone, so the song plays again offline.
 *   Since SDK 0.2.0; an older plugin's streams are kept.
 * @param preview whether [uri] holds only part of the song, a service's sample (30 seconds and
 *   the like). The app then looks for the whole song in its listener's other sources and plays
 *   that instead, the sample only when none has it. Since SDK 0.3.0; an older app plays the sample.
 */
data class NetStream @JvmOverloads constructor(
    val uri: String,
    val mimeType: String,
    val bitrate: Int,
    val contentLength: Long,
    val expiresInSec: Long,
    val headers: Map<String, String> = emptyMap(),
    val loudnessLufs: Float? = null,
    val format: Format = Format.FILE,
    val cache: Cache = Cache.KEEP,
    val preview: Boolean = false,
) {
    /**
     * Whether a stream may stay on the phone. The service's terms are the plugin's to keep: the
     * app keeps what it is allowed to and no more.
     */
    enum class Cache {
        /** Kept as it plays, up to the listener's size for this source, and played again offline. */
        KEEP,

        /**
         * Never written to storage: the song is fetched each time it plays and is not offline.
         * The app's own reads of it (waveform, loudness, a shared clip) use a file it removes at once.
         */
        NONE,
    }

    /**
     * The form of a stream. Segments must be in the clear: a stream locked by DRM or by an
     * `EXT-X-KEY` is no form any app here plays.
     */
    enum class Format {
        /** One file, read with ranges. */
        FILE,

        /** An HLS playlist (`.m3u8`) of audio segments. */
        HLS,

        /** A DASH manifest (`.mpd`) of audio segments. */
        DASH,
    }
}

/**
 * A song's words as its source has them.
 *
 * @param text LRC: lines stamped `[mm:ss.xx]` follow the song, and `<mm:ss.xx>` before each word
 *   (Enhanced LRC) fills it as it is sung; lines without stamps show as plain text.
 * @param credit who the words come from, when the source must say so; shown beside them.
 */
data class NetLyrics @JvmOverloads constructor(val text: String, val credit: String? = null)

/**
 * A song's music video, which the app plays muted behind the song: the song stays the sound,
 * so the video's own audio is never played and need not be served.
 *
 * @param stream the video, in any of [NetStream.Format]'s forms; video only is best (less to
 *   fetch). [NetStream.loudnessLufs] means nothing here.
 * @param title the video's own name, shown so the listener knows what plays.
 * @param durationMs the video's length, 0 when unknown. It may differ from the song's (an intro,
 *   an ending): the app follows the song's clock and loops a shorter video.
 * @param thumbnail a frame of the video, for the listener to recognise it.
 * @param height the height in pixels of what [stream] serves, 0 when unknown.
 */
data class NetVideo @JvmOverloads constructor(
    val stream: NetStream,
    val title: String,
    val durationMs: Long = 0,
    val thumbnail: String? = null,
    val height: Int = 0,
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
    /** The SDK version code the plugin was built with: what it can answer. */
    val sdkVersionCode: Int = 1,
    /** The same, for people ("0.1.0"). */
    val sdkVersionName: String = "",
    /** The SDK version code it needs of the app; 1 unless it says otherwise. */
    val minSdkVersionCode: Int = 1,
    /** What its songs play as ([NetAudio], manifest `frb.axtra.network.audio`); whole unless it says otherwise. Since SDK 0.3.0. */
    val audio: NetAudio = NetAudio.FULL,
) {
    fun artworkFor(uri: String): String? = artwork?.let { t -> NetUris.idOf(uri)?.let { t.replace("{id}", it) } }

    fun webFor(what: String, id: String): String? = web[what]?.replace("{id}", id)
}

/**
 * What a source's songs play as, said in its manifest so the app knows before asking for a stream.
 * A source of samples or of no audio at all has its songs played whole from the listener's other
 * sources where they have them. Since SDK 0.3.0.
 */
enum class NetAudio {
    /** Whole songs (the default). */
    FULL,

    /** Samples only (30 seconds and the like), as [NetStream.preview] marks each. */
    PREVIEW,

    /** No audio: a catalog of songs, lists and their facts. Its [NetworkSource.stream] is not asked. */
    NONE,
}

/**
 * Why a song cannot be played now: thrown by [NetworkSource.stream] so the app can play it from
 * another of the listener's sources and say why. Any other exception reads as [Reason.OTHER].
 * Since SDK 0.3.0.
 */
class NetUnavailable @JvmOverloads constructor(
    val reason: Reason,
    message: String? = null,
) : java.io.IOException(message ?: reason.name) {
    enum class Reason {
        /** Not offered where the listener is. */
        REGION,

        /** Gone from the service. */
        REMOVED,

        /** Needs the listener signed in, or signed in again. */
        SIGN_IN,

        /** Needs a plan the listener does not have. */
        PLAN,

        /** The service refuses for now (too many requests, down); worth asking again later. */
        BUSY,

        /** Anything else, and a reason a later SDK adds. */
        OTHER,
    }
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

    /** The words of [uri], or null when the source has none (the app then looks elsewhere). */
    suspend fun lyrics(uri: String): NetLyrics? = null

    /**
     * The music video of [uri] at most [maxHeight] pixels high (the listener's choice of data),
     * or null when the source has none. Only the artist's own video: a lyric video, a live take
     * or a fan's upload is no answer, since the app shows it unasked. Since SDK 0.2.0.
     */
    suspend fun video(uri: String, maxHeight: Int): NetVideo? = null

    /**
     * Your songs that are [song], a song of another source: the same recording, best first, as
     * your service can tell (its ISRC, an exact lookup). Empty: you have none of it. Null (the
     * default): not answered, and the app searches you by its words instead. The app checks each
     * answer itself before it plays one. Since SDK 0.3.0.
     */
    suspend fun find(song: NetTrack): List<NetTrack>? = null

    /**
     * Songs the service would offer this listener now (its home page, flattened), for an app with
     * few songs of its own to start from. Candidates only: the app measures each itself and keeps
     * those that suit, and tells the service nothing back. Shelves, order and labels are the
     * service's and are not asked for. Empty when the source offers none.
     */
    suspend fun feed(): List<NetTrack> = emptyList()

    /**
     * The plugin's own settings (a server's address, a quality), as text of at most 64 KB, JSON
     * best; null when there is nothing worth keeping. The app keeps it with the listener's
     * configuration and gives it back through [importSettings] after a reinstall or on a new phone.
     *
     * Kept in a folder the listener chose, which other apps on the phone may read: never a sign-in
     * (a token, a cookie, a password). Since SDK 0.2.0.
     */
    suspend fun exportSettings(): String? = null

    /**
     * What [exportSettings] gave, back again: only into the same package signed by the same key,
     * once the listener has approved it. May come from an older version of the plugin. Since SDK 0.2.0.
     */
    suspend fun importSettings(settings: String) {}
}

/** Reads [list] again, by the call its kind needs. */
suspend fun NetworkSource.load(list: NetList): NetList = when (list.kind) {
    NetList.Kind.PLAYLIST -> playlist(list.id)
    NetList.Kind.ALBUM -> album(list.id)
}
