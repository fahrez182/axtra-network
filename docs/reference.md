# API reference

SDK 0.3.0 (versionCode 30), package `frb.axtra.network`. Every public type a plugin uses. All of
it is version code 10 unless marked with the version code it came in (`video` and `NetVideo`: 20). How to put them together is in the [guide](plugin-guide.md); what
goes wrong and why, in [Troubleshooting](troubleshooting.md).

Types used only by the app (`NetworkSources`' instance, `NetworkSourceClient`, `NetPlugin`) are
left out: a plugin never needs them.

- [The source](#the-source): `NetworkSource`, `BlockingNetworkSource`, `NetworkSourceProvider`
- [Models](#models): `NetTrack`, `NetResult`, `NetList`, `NetArtist`, `NetLink`, `NetStream`, `NetLyrics`, `NetVideo`, `NetKind`
- [Helpers](#helpers): `NetUris`, `NetworkSources.blocking`, `load`
- [Versions](#versions): `NetworkSdk`, `NetworkCaller`, `NetworkHost`
- [Manifest](#manifest): actions and meta-data
- [Errors](#errors): what the listener reads

## The source

### `NetworkSource` (Kotlin)

The service, as Axtra asks it. Every call suspends and may throw; see [Errors](#errors).

| Call | Answer | Time limit |
|---|---|---|
| `suspend fun search(query: String, kind: NetKind): List<NetResult>` | At most 200 hits | 30 s |
| `suspend fun playlist(id: String): NetList` | At most 5000 songs | 30 s |
| `suspend fun album(id: String): NetList` | At most 5000 songs | 30 s |
| `suspend fun artist(id: String): NetArtist` | | 30 s |
| `suspend fun song(uri: String): NetTrack` | Its `uri` must carry your scheme | 15 s |
| `suspend fun similar(uri: String): List<NetTrack>` | Without `uri` itself; empty is fine | 30 s |
| `suspend fun stream(uri: String): NetStream` | | 15 s |
| `suspend fun link(text: String): NetLink?` | `null`: not a link of yours | 15 s |
| `suspend fun lyrics(uri: String): NetLyrics?` | Default `null` | 15 s; shown if within 5 s |
| `suspend fun video(uri: String, maxHeight: Int): NetVideo?` | Default `null`, since 0.2.0 | 30 s |
| `suspend fun find(song: NetTrack): List<NetTrack>?` | Your songs that are another source's `song`, best first; default `null` (searched by words), since 0.3.0 | 15 s |
| `suspend fun feed(): List<NetTrack>` | Default empty | 30 s |
| `suspend fun exportSettings(): String?` | Your own settings, at most 64 KB; default `null`, since 0.2.0. Never a sign-in | 15 s |
| `suspend fun importSettings(settings: String)` | What `exportSettings` gave, back; default does nothing, since 0.2.0 | 15 s |

Extension: `suspend fun NetworkSource.load(list: NetList): NetList` reads a list again by the call
its `kind` needs.

### `BlockingNetworkSource` (Java, or code that blocks)

The same calls as plain methods, each `throws IOException`. `lyrics`, `video`, `feed`,
`exportSettings` and `importSettings` have defaults (`null`, an empty list, nothing). Serve it with `NetworkSources.blocking(source)`, which runs each call on
`Dispatchers.IO`.

### `NetworkSourceProvider`

`abstract class NetworkSourceProvider : ContentProvider`

| Member | |
|---|---|
| `protected abstract fun createSource(): NetworkSource` | Called once, lazily, on the first call. `context` is set by then. |
| `protected open fun admits(callingPackage: String?): Boolean` | `true` by default. Return `false` to refuse an app; it reads "This source does not answer …". |

`query`, `insert`, `update`, `delete` and `getType` are final and answer nothing: the provider is a
door for `call()` only. Each call runs on a binder thread, blocking until the answer is ready.

## Models

All are data classes. Constructors marked `@JvmOverloads` let Java leave out the optional
arguments at the end.

### `NetTrack`

| Field | Type | |
|---|---|---|
| `uri` | `String` | `<scheme>:<id>`, the scheme your manifest names. Required. |
| `title` | `String` | Required. |
| `artist` | `String?` | |
| `durationMs` | `Long` | Required. The song's own length: the opened sound is checked against it. |
| `thumbnail` | `String?` | `https` only; anything else is dropped. |
| `album` | `String?` | |
| `artistId` | `String?` | Opens `artist(id)`: give it only when that call answers it. |
| `albumId` | `String?` | Opens `album(id)`: likewise. |
| `year` | `Int` | `0`: unknown; outside 1000–9999 it is read as unknown. |
| `genre` | `String?` | |
| `trackNumber` | `Int` | From 1; `0`: unknown. |
| `explicit` | `Boolean` | A mark beside the song; nothing is hidden. |
| `isrc` | `String?` | The recording's ISRC (`CCXXXYYNNNNN`); hyphens and case are put right, anything else dropped. Since 0.3.0. |

`val id: String`: the id part of `uri`.

### `NetResult`

A search hit. `sealed interface NetResult`:

- `Song(track: NetTrack)`
- `Artist(id, name, caption?, thumbnail?)`
- `Album(id, title, caption?, thumbnail?)`
- `Playlist(id, title, caption?, thumbnail?)`

`caption` is the second line (an artist, a year, a song count).

### `NetList`

`NetList(id, title, author?, tracks: List<NetTrack>, kind = Kind.PLAYLIST)`. `kind` is `PLAYLIST`
or `ALBUM`, and says which call reads it again. Keep `id` stable: a list the listener follows is
read again by it.

### `NetArtist`

`NetArtist(id, name, thumbnail?, songs: List<NetTrack>, allSongs: String?, albums: List<NetResult.Album>, description: String? = null, related: List<NetResult.Artist> = emptyList())`.
`songs` are the top songs; `allSongs` is a playlist id of all their songs, when you have one.
`description` (0.3.0): a few plain sentences about the artist, no markup or links; the app keeps
the first 2,000 characters. `related` (0.3.0): artists your service sets beside this one, most
alike first; the app keeps 30, and drops the artist itself.

### `NetLink`

What `link(text)` found. `sealed interface NetLink`:

- `Song(uri, playlistId?)`: `playlistId` when it was shared from inside a playlist.
- `Playlist(id)`, `Album(id)`, `Artist(id)`

### `NetStream`

| Field | Type | |
|---|---|---|
| `uri` | `String` | `https`, or `http` on the home network. Read with byte ranges. |
| `mimeType` | `String` | A hint; Axtra reads the container. |
| `bitrate` | `Int` | Bits per second; `0` when unknown. |
| `contentLength` | `Long` | Bytes; `-1` when unknown. |
| `expiresInSec` | `Long` | How long `uri` holds. Axtra keeps it for 90% of that, at most an hour; `0`: an hour. |
| `headers` | `Map<String, String>` | Sent to the host of `uri` only. At most 16, values under 4096 characters. |
| `loudnessLufs` | `Float?` | EBU R 128 integrated loudness; outside -70…0 it is ignored. |
| `format` | `Format` | `FILE` (default), `HLS` or `DASH`. |
| `cache` | `Cache` | `KEEP` (default): kept on the phone and played offline. `NONE`: never kept. Since 0.2.0. |
| `preview` | `Boolean` | `true`: `uri` is only a sample of the song. Axtra plays the whole song from another source when one has it. Since 0.3.0. |

### `NetLyrics`

`NetLyrics(text: String, credit: String? = null)`. `text` is LRC: `[mm:ss.xx]` per line,
`<mm:ss.xx>` per word (Enhanced LRC), or plain lines. At most 200 000 characters.

### `NetVideo`

`NetVideo(stream: NetStream, title: String, durationMs: Long = 0, thumbnail: String? = null, height: Int = 0)`.
The song's music video, played muted: `stream` in any `NetStream.Format` (video only is best;
`loudnessLufs` is ignored), `title` the video's own name, `height` what `stream` serves in pixels.
Since 0.2.0.

### `NetKind`

`SONGS`, `ARTISTS`, `ALBUMS`, `PLAYLISTS`: what a search is narrowed to. Axtra asks only the kinds
your manifest lists in `frb.axtra.network.kinds`.

## Helpers

### `NetUris`

| | |
|---|---|
| `NetUris.of(scheme, id): String` | `"$scheme:$id"` |
| `NetUris.schemeOf(uri): String?` | The part before the first `:` |
| `NetUris.idOf(uri): String?` | The part after it |

### `NetworkSources.blocking(source: BlockingNetworkSource): NetworkSource`

Wraps a blocking source for `createSource()`.

## Versions

### `NetworkSdk`

| | |
|---|---|
| `const val VERSION_CODE: Int` | The name as a number, major × 100 + minor × 10 + patch: `30` in 0.3.0. |
| `const val VERSION_NAME: String` | `"0.3.0"` |

Both are written into your APK by the SDK's manifest; you write neither.

### `NetworkCaller`

`NetworkCaller.versionCode(): Int`: the version code of the app making the call you are answering.
Read it inside a call; it follows the call across coroutine dispatchers, from Kotlin and Java
alike. Outside a call, or from a caller that sends none, it is `1`. Use it once a later version adds something an older app cannot
read:

```kotlin
override suspend fun stream(uri: String): NetStream =
    if (NetworkCaller.versionCode() >= 11) newForm(uri) else file(uri)
```

### `NetworkHost`

For a plugin's own screens: is an app on this phone able to use it?

| | |
|---|---|
| `status(context): Status` | `READY` (a host is new enough), `MISSING` (none installed), `TOO_OLD` (all older than your `minVersionCode`) |
| `hosts(context): List<Host>` | `Host(packageName, label, versionCode)`, every app hosting plugins |
| `preferred(context): Host?` | A host that can use you, else any, else `null` |
| `needs(context): Int` | Your own `minVersionCode` (1 when you name none) |
| `openIntent(host): Intent` | Opens it, for instance to approve your plugin |

Hosts are found by role (an activity for `frb.axtra.network.action.HOST`), not by package name.
The SDK's manifest already declares the `<queries>` Android 11 and newer need to see them.

### `AxtraLibrary`

The Library and playlists of the app hosting you, as far as the listener let you. Blocking calls;
from a worker thread. Since 0.2.0.

| | |
|---|---|
| `connect(context): AxtraLibrary?` | The host with a Library, the preferred one first; `null` when none (or all older than 0.2.0) |
| `host: NetworkHost.Host` | Which app answers |
| `access(): LibraryAccess` | `NONE`, `READ` or `EDIT`; never refused |
| `songs(offset, limit = 500): List<LibrarySong>` | Read. Newest first |
| `playlists(): List<LibraryPlaylist>` | Read |
| `playlist(id, offset = 0, limit = 500): List<LibraryEntry>` | Read |
| `createPlaylist(name): Long` | Edit |
| `add(playlistId, songIds): Int` | Edit. How many were added |
| `addTracks(playlistId, tracks): Int` | Edit. Your own songs only |
| `remove(playlistId, positions): Int` | Edit |
| `move(playlistId, order)` | Edit. Every current position, in the new order |
| `deletePlaylist(id)` | Edit. Only `yours` |

- `LibrarySong(id, title, artist, album, durationMs, uri)`: `uri` only for your own songs.
- `LibraryEntry(position, song)`, `LibraryPlaylist(id, name, size, yours)`.
- `LibraryRefused(reason, message)`, an `IOException`: `NO_ACCESS`, `READ_ONLY`, `NOT_YOURS`,
  `NOT_FOUND`, `TOO_MUCH`, `OTHER`.
- The app's side is `LibraryHostProvider` with a `LibraryHost`: a host app's concern, not a plugin's.

## Manifest

| Name | Where | |
|---|---|---|
| action `frb.axtra.network.action.SOURCE` | provider | Makes it a plugin. |
| action `frb.axtra.network.action.SETTINGS` | activity | The sheet's **Open** button. Optional. |
| action `frb.axtra.network.action.HOST` | activity | Declared by Axtra; the SDK's `<queries>` names it. |
| action `frb.axtra.network.action.LIBRARY` | provider | Axtra's door for `AxtraLibrary`; the SDK's `<queries>` names it. |
| `frb.axtra.network.id` | provider | Required. Stable. |
| `frb.axtra.network.scheme` | provider | Required. Never change it. |
| `frb.axtra.network.kinds` | provider | Search kinds, comma-separated. |
| `frb.axtra.network.artwork` | provider | `https` cover template with `{id}`. |
| `frb.axtra.network.web.{song,album,artist,playlist}` | provider | `https` page templates with `{id}`. |
| `frb.axtra.network.minVersionCode` | provider | The app's version code you cannot work without. Default 1. |
| `frb.axtra.network.audio` | provider | `full` (default), `preview` or `none`: what your songs play as. Since 0.3.0. Checked against the opened sound's length ([Working together](plugin-guide.md#working-together)). |
| `frb.axtra.network.versionCode`, `.versionName` | application | Written by the SDK. |

## Errors

Whatever a call throws crosses as text, `"<ExceptionClass>: <message>"`, and the listener reads it
after your source's name. Throw with a message meant for them (`IOException("Sign in first in My
Server")`). Axtra adds its own when the call itself fails:

| The listener reads | Because |
|---|---|
| "… did not answer within n s" | The call went past its [time limit](plugin-guide.md#limits-axtra-enforces). |
| "… is not answering" | Four calls already wait on it. |
| "… stopped answering" | Its process died during the call. |
| "… answered what this app cannot read" | The JSON did not parse, or a field had the wrong type. |
| "… named a song not its own" | `song(uri)` answered a song of another scheme. |
| "… gave no web address to play" | `stream` gave a `uri` outside `https` and the home network. |
| "… is not installed" | It was removed while the call waited. |
| "This source does not answer …" | Your `admits` said no. |

### `NetUnavailable`

Thrown by `stream` when a song cannot be played now for a reason the app can act on: it plays the
song from another of the listener's sources and says why. `reason`: `REGION` (not offered where
the listener is), `REMOVED`, `SIGN_IN`, `PLAN`, `BUSY` (refusing for now), `OTHER`; a reason a later
SDK adds reads as `OTHER`. Since 0.3.0.

Past a limit nothing fails: text is cut to its length, rows past the count are dropped, songs of
another scheme and pictures that are not `https` are left out, and the rest is shown.
