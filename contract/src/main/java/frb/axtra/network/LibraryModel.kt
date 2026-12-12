package frb.axtra.network

import java.io.IOException

/**
 * How far the listener lets a plugin into the app's Library and playlists, chosen per plugin and
 * off until chosen. Since 0.2.0.
 */
enum class LibraryAccess {
    /** Nothing: the plugin sees only what it is asked for (searches, its own songs). */
    NONE,

    /** The Library's songs (title, artist, album, length) and the playlists. */
    READ,

    /** [READ], and playlists may be made and changed; only one the plugin made may be deleted. */
    EDIT,
}

/**
 * A song of the Library, as a plugin may see it. Never how often it was played, skipped or
 * hearted, its sound, or where its file is.
 *
 * @param id the app's own id for the song, stable while the song stays in the Library.
 * @param uri the song's URI only when it is one of the asking plugin's own songs (its scheme);
 *   null for every other song.
 */
data class LibrarySong(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val uri: String?,
)

/** One place in a playlist: [position] names it in [AxtraLibrary.remove] and [AxtraLibrary.move]. */
data class LibraryEntry(val position: Int, val song: LibrarySong)

/**
 * A playlist of the Library.
 *
 * @param yours made by the asking plugin: the only kind it may delete.
 */
data class LibraryPlaylist(val id: Long, val name: String, val size: Int, val yours: Boolean)

/**
 * The app said no. [reason] says why, so a plugin can tell its listener what to change (the
 * access is chosen in the app, on the plugin's sheet).
 */
class LibraryRefused(val reason: Reason, message: String) : IOException(message) {
    enum class Reason {
        /** The plugin is not approved, or its access is [LibraryAccess.NONE]. */
        NO_ACCESS,

        /** A change asked with [LibraryAccess.READ]. */
        READ_ONLY,

        /** Deleting a playlist the plugin did not make, or adding a song of another plugin. */
        NOT_YOURS,

        /** No such playlist or song (any more). */
        NOT_FOUND,

        /** Too much at once: more than [AxtraLibrary.MAX_PAGE] in a call, or too many calls together. */
        TOO_MUCH,

        /** A reason this SDK does not know yet. */
        OTHER,
    }
}
