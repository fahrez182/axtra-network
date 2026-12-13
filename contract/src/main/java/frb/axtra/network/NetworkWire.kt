package frb.axtra.network

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/**
 * The calls between the app and a plugin, as `ContentProvider.call` methods with JSON in a Bundle.
 * JSON rather than Parcelables: the two APKs update apart, and a field one side does not know is
 * then skipped instead of breaking the read.
 */
internal object NetworkWire {
    /**
     * Each side's [NetworkSdk.VERSION_CODE]: the app's in every call's extras, the plugin's in every
     * reply. Absent, the other side is from before version codes, and counts as 1.
     */
    const val KEY_VERSION_CODE = "versionCode"
    const val KEY_ARGS = "args"
    const val KEY_RESULT = "result"
    const val KEY_ERROR = "error"
    /** With [KEY_ERROR]: a [NetUnavailable.Reason] by name. */
    const val KEY_REASON = "reason"

    /**
     * A reply too big for one Bundle crosses by pipe: Binder carries a reply in a buffer of about
     * 1 MB the process shares, and a playlist of ~1600 YouTube-like songs already filled it
     * (2026-12-10). The app sends the write end of a pipe under [KEY_PIPE]; a plugin whose reply
     * is over [BUNDLE_MAX_CHARS] writes it there as UTF-8, closes it, and answers [KEY_PIPED].
     * Either side may be the older: an app that sends no pipe gets the Bundle, a plugin that
     * ignores the pipe answers in the Bundle.
     */
    const val KEY_PIPE = "pipe"
    const val KEY_PIPED = "piped"

    /** Well under the buffer: strings travel as UTF-16, and other calls share it. */
    const val BUNDLE_MAX_CHARS = 200_000

    const val SEARCH = "search"
    const val PLAYLIST = "playlist"
    const val ALBUM = "album"
    const val ARTIST = "artist"
    const val SONG = "song"
    const val SIMILAR = "similar"
    const val STREAM = "stream"
    const val LINK = "link"
    const val LYRICS = "lyrics"
    const val FEED = "feed"
    const val VIDEO = "video"
    const val FIND = "find"

    /** Country, registrant, year, designation: two letters, three letters or digits, seven digits. */
    private val ISRC = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")

    /** [text] as an ISRC, its hyphens and case put right; null when it is not one. */
    fun isrc(text: String?): String? = text?.uppercase()?.replace("-", "")?.trim()?.takeIf { ISRC.matches(it) }
    const val EXPORT_SETTINGS = "exportSettings"
    const val IMPORT_SETTINGS = "importSettings"

    /** Runs [method] on [source]; the plugin side of every call. */
    suspend fun serve(source: NetworkSource, method: String, args: JSONObject): Any = when (method) {
        SEARCH -> JSONArray(source.search(args.getString("query"), NetKind.valueOf(args.getString("kind"))).map(::result))
        PLAYLIST -> list(source.playlist(args.getString("id")))
        ALBUM -> list(source.album(args.getString("id")))
        ARTIST -> artist(source.artist(args.getString("id")))
        SONG -> track(source.song(args.getString("uri")))
        SIMILAR -> JSONArray(source.similar(args.getString("uri")).map(::track))
        STREAM -> stream(source.stream(args.getString("uri")))
        LINK -> source.link(args.getString("text"))?.let(::link) ?: JSONObject.NULL
        LYRICS -> source.lyrics(args.getString("uri"))?.let { JSONObject().put("text", it.text).put("credit", it.credit.orNull()) } ?: JSONObject.NULL
        FEED -> JSONArray(source.feed().map(::track))
        VIDEO -> source.video(args.getString("uri"), args.optInt("maxHeight", 720))?.let(::video) ?: JSONObject.NULL
        FIND -> source.find(track(args.getJSONObject("song")))?.let { JSONArray(it.map(::track)) } ?: JSONObject.NULL
        EXPORT_SETTINGS -> source.exportSettings() ?: JSONObject.NULL
        IMPORT_SETTINGS -> { source.importSettings(args.getString("settings")); JSONObject.NULL }
        else -> throw UnsupportedOperationException("unknown call $method")
    }

    fun track(t: NetTrack) = JSONObject()
        .put("uri", t.uri).put("title", t.title).put("artist", t.artist.orNull())
        .put("durationMs", t.durationMs).put("thumbnail", t.thumbnail.orNull()).put("album", t.album.orNull())
        .put("artistId", t.artistId.orNull()).put("albumId", t.albumId.orNull())
        .put("year", t.year).put("genre", t.genre.orNull()).put("trackNumber", t.trackNumber)
        .put("explicit", t.explicit).put("isrc", t.isrc.orNull())

    fun track(o: JSONObject) = NetTrack(
        uri = o.getString("uri"),
        title = o.optString("title"),
        artist = o.text("artist"),
        durationMs = o.optLong("durationMs"),
        thumbnail = o.text("thumbnail"),
        album = o.text("album"),
        artistId = o.text("artistId"),
        albumId = o.text("albumId"),
        year = o.optInt("year"),
        genre = o.text("genre"),
        trackNumber = o.optInt("trackNumber"),
        explicit = o.optBoolean("explicit"),
        isrc = o.text("isrc"),
    )

    fun tracks(a: JSONArray) = (0 until a.length()).map { track(a.getJSONObject(it)) }

    fun list(l: NetList) = JSONObject()
        .put("id", l.id).put("title", l.title).put("author", l.author.orNull()).put("kind", l.kind.name)
        .put("tracks", JSONArray(l.tracks.map(::track)))

    fun list(o: JSONObject) = NetList(
        id = o.getString("id"),
        title = o.optString("title"),
        author = o.text("author"),
        tracks = tracks(o.optJSONArray("tracks") ?: JSONArray()),
        kind = runCatching { NetList.Kind.valueOf(o.optString("kind")) }.getOrDefault(NetList.Kind.PLAYLIST),
    )

    fun result(r: NetResult): JSONObject = when (r) {
        is NetResult.Song -> JSONObject().put("type", "song").put("track", track(r.track))
        is NetResult.Artist -> JSONObject().put("type", "artist").put("id", r.id).put("title", r.name).put("caption", r.caption.orNull()).put("thumbnail", r.thumbnail.orNull())
        is NetResult.Album -> JSONObject().put("type", "album").put("id", r.id).put("title", r.title).put("caption", r.caption.orNull()).put("thumbnail", r.thumbnail.orNull())
        is NetResult.Playlist -> JSONObject().put("type", "playlist").put("id", r.id).put("title", r.title).put("caption", r.caption.orNull()).put("thumbnail", r.thumbnail.orNull())
    }

    /** Null for a kind of hit this side does not know yet. */
    fun result(o: JSONObject): NetResult? {
        val id = o.optString("id")
        val title = o.optString("title")
        return when (o.optString("type")) {
            "song" -> NetResult.Song(track(o.getJSONObject("track")))
            "artist" -> NetResult.Artist(id, title, o.text("caption"), o.text("thumbnail"))
            "album" -> NetResult.Album(id, title, o.text("caption"), o.text("thumbnail"))
            "playlist" -> NetResult.Playlist(id, title, o.text("caption"), o.text("thumbnail"))
            else -> null
        }
    }

    fun artist(a: NetArtist) = JSONObject()
        .put("id", a.id).put("name", a.name).put("thumbnail", a.thumbnail.orNull())
        .put("songs", JSONArray(a.songs.map(::track))).put("allSongs", a.allSongs.orNull())
        .put("albums", JSONArray(a.albums.map(::result)))
        .put("description", a.description.orNull())
        .put("related", JSONArray(a.related.map(::result)))

    fun artist(o: JSONObject) = NetArtist(
        id = o.getString("id"),
        name = o.optString("name"),
        thumbnail = o.text("thumbnail"),
        songs = tracks(o.optJSONArray("songs") ?: JSONArray()),
        allSongs = o.text("allSongs"),
        albums = (o.optJSONArray("albums") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { result(a.getJSONObject(it)) as? NetResult.Album }
        },
        // Absent from a 0.2.x plugin: the defaults.
        description = o.text("description"),
        related = (o.optJSONArray("related") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { result(a.getJSONObject(it)) as? NetResult.Artist }
        },
    )

    fun stream(s: NetStream) = JSONObject()
        .put("uri", s.uri).put("mimeType", s.mimeType).put("bitrate", s.bitrate)
        .put("contentLength", s.contentLength).put("expiresInSec", s.expiresInSec)
        .put("headers", JSONObject(s.headers))
        .put("loudnessLufs", s.loudnessLufs?.toDouble().let { it ?: JSONObject.NULL })
        .put("format", s.format.name.lowercase())
        .put("cache", s.cache.name.lowercase())
        .put("preview", s.preview)

    fun stream(o: JSONObject) = NetStream(
        uri = o.getString("uri"),
        mimeType = o.optString("mimeType"),
        bitrate = o.optInt("bitrate"),
        contentLength = o.optLong("contentLength", -1),
        expiresInSec = o.optLong("expiresInSec"),
        headers = o.optJSONObject("headers")?.let { h -> h.keys().asSequence().associateWith { h.optString(it) } }.orEmpty(),
        loudnessLufs = if (o.isNull("loudnessLufs")) null else o.optDouble("loudnessLufs").toFloat(),
        format = format(o.optString("format", "file")) ?: throw IOException("stream form ${o.optString("format")} unknown"),
        // A rule this side does not know yet is read as the strictest one it does.
        cache = NetStream.Cache.entries.firstOrNull { it.name.equals(o.optString("cache", "keep"), ignoreCase = true) } ?: NetStream.Cache.NONE,
        preview = o.optBoolean("preview", false),
    )

    /** Null for a form this side does not know yet. */
    fun format(name: String): NetStream.Format? = NetStream.Format.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun lyrics(o: JSONObject) = NetLyrics(o.optString("text"), o.text("credit"))

    fun video(v: NetVideo) = JSONObject()
        .put("stream", stream(v.stream)).put("title", v.title).put("durationMs", v.durationMs)
        .put("thumbnail", v.thumbnail.orNull()).put("height", v.height)

    fun video(o: JSONObject) = NetVideo(
        stream = stream(o.getJSONObject("stream")),
        title = o.optString("title"),
        durationMs = o.optLong("durationMs"),
        thumbnail = o.text("thumbnail"),
        height = o.optInt("height"),
    )

    fun link(l: NetLink): JSONObject = when (l) {
        is NetLink.Song -> JSONObject().put("type", "song").put("uri", l.uri).put("playlistId", l.playlistId.orNull())
        is NetLink.Playlist -> JSONObject().put("type", "playlist").put("id", l.id)
        is NetLink.Album -> JSONObject().put("type", "album").put("id", l.id)
        is NetLink.Artist -> JSONObject().put("type", "artist").put("id", l.id)
    }

    fun link(o: JSONObject): NetLink? = when (o.optString("type")) {
        "song" -> NetLink.Song(o.getString("uri"), o.text("playlistId"))
        "playlist" -> NetLink.Playlist(o.getString("id"))
        "album" -> NetLink.Album(o.getString("id"))
        "artist" -> NetLink.Artist(o.getString("id"))
        else -> null
    }

    private fun String?.orNull(): Any = this ?: JSONObject.NULL

    fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
}
