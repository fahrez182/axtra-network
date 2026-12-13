# Writing a network source plugin for Axtra MP

> SDK 0.3.0 (versionCode 30). While the SDK is 0.x its Kotlin API may still change between minor
> versions (rebuild against the new one); the wire changes only by the rules under "Versions,
> without writing one", so a plugin already installed keeps working.

A plugin is an Android app that lets Axtra MP search a music service and play its songs: a music
server you run yourself, a cloud folder, a catalogue. Axtra lists it in the **Network** tab, plays
its songs in its own player (with its own audio path, cache and loudness matching), and keeps the
songs a listener lets in beside the songs on the phone.

The plugin's own app is its home: signing in, settings, browsing the service the way it likes.
Inside Axtra, a source shows in three places only, drawn by Axtra the same for every source: its
folder (with a search inside), the Library's search, and the search when adding to a playlist.

Anyone may make one, signed with their own key, under their own package name. Axtra does not
make, review or vouch for plugins: the publisher answers for the service it reaches and for that
service's terms.

Beside this guide: the [API reference](reference.md) (every type and field, with the version
code it came in) and [Troubleshooting](troubleshooting.md).

**Contents:** [What a plugin can and cannot do](#what-a-plugin-can-and-cannot-do) ·
[Quick start](#quick-start) · [Versions](#versions-without-writing-one) ·
[Your own screens](#your-own-screens) · [What the listener sees](#what-the-listener-sees) ·
[Your icon and name](#your-icon-and-name) · [The contract](#the-contract) ·
[Streams](#streams) · [Limits](#limits-axtra-enforces) ·
[Approval and your signing key](#approval-and-your-signing-key) ·
[Example: your own music server](#example-your-own-music-server) · [Testing](#testing) ·
[Wire format](#wire-format)

## What a plugin can and cannot do

| A plugin can | A plugin cannot |
|---|---|
| Answer searches, lists, artists, links and "songs like this one" | Run code inside Axtra: only data crosses (JSON through `ContentProvider.call()`) |
| Give a URL to play a song from | Make Axtra open files on the phone (`file:`, `content:`): only `https`, and `http` on the home network, are opened |
| Use its own network, storage, accounts and settings | See the Library unless the listener lets it, or Axtra's permissions |
| Read the Library and playlists, and make and change playlists, as far as the listener lets it (`AxtraLibrary`) | Delete a playlist it did not make, touch song files, or change anything unseen: each change is told and can be undone |
| Choose its name and icon | Hide its package name or publisher: Axtra shows both when asking the listener |
| Offer songs for Axtra's mood mix (`feed`) | Shape what Axtra shows: shelves, order and labels are Axtra's own |
| Send songs as one file, or as HLS or DASH segments | Play locked audio: DRM, or segments behind an `EXT-X-KEY` |
| Keep its settings with the listener's configuration, and say its songs may not be kept | Carry a sign-in in that configuration: it is plain files other apps may read |

What it sees: what the listener searches for in it, and the songs played from it. The Library
(titles, artists, albums, lengths) and the playlists only as far as the listener chose for this
plugin: no, read, or read and change. Nothing of how the listener judges songs goes back: no
likes, skips or plays counted.

## Quick start

1. Create an Android application module (minSdk 28) and add the SDK from JitPack:
   `maven("https://jitpack.io")` among your repositories, then
   `implementation("com.github.fahrez182:axtra-network:0.3.0")` (in Groovy:
   `maven { url 'https://jitpack.io' }` and `implementation 'com.github.fahrez182:axtra-network:0.3.0'`).
2. Implement `NetworkSource` (Kotlin, with `suspend` calls) or `BlockingNetworkSource` (Java,
   or any code that blocks; see [In Java](#in-java)).
3. Subclass `NetworkSourceProvider` and declare it in the manifest.
4. Install the APK beside Axtra MP, open **Folder musik → Jaringan**, tap your plugin, then
   **Izinkan**. Tick its box to show it as a folder.

The `sample/` module of this repository is a complete plugin: a provider of about 60 lines, plus an
optional screen in plain views. Start from it.

### The provider

```kotlin
class MyServerProvider : NetworkSourceProvider() {
    override fun createSource(): NetworkSource = MyServerSource(context!!)
}
```

```java
public class MyServerProvider extends NetworkSourceProvider {
    @Override
    protected NetworkSource createSource() {
        return NetworkSources.blocking(new MyServerSource(getContext()));
    }
}
```

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />

    <application android:label="My Server" android:icon="@mipmap/ic_launcher">
        <provider
            android:name=".MyServerProvider"
            android:authorities="${applicationId}.source"
            android:exported="true"
            android:label="My Server">
            <intent-filter>
                <action android:name="frb.axtra.network.action.SOURCE" />
            </intent-filter>
            <meta-data android:name="frb.axtra.network.id" android:value="myserver" />
            <meta-data android:name="frb.axtra.network.scheme" android:value="myserver" />
            <meta-data android:name="frb.axtra.network.kinds" android:value="SONGS,ALBUMS,ARTISTS,PLAYLISTS" />
            <meta-data android:name="frb.axtra.network.artwork" android:value="https://music.example.com/cover/{id}" />
        </provider>
    </application>
</manifest>
```

Do not declare any permission on the provider, and do not define one: Axtra finds plugins by the
action and protects the listener by asking them.

### In Java

`NetworkSource`'s calls suspend, which Java cannot implement. Implement `BlockingNetworkSource`
instead: the same calls as plain methods, each allowed to throw `IOException`, served through
`NetworkSources.blocking(...)` as above. Blocking costs nothing: the provider answers each call
on a binder thread that waits for the answer either way.

```java
public final class MyServerSource implements BlockingNetworkSource {
    private final Context context;

    public MyServerSource(Context context) { this.context = context; }

    @Override
    public List<NetResult> search(String query, NetKind kind) throws IOException {
        List<NetResult> out = new ArrayList<>();
        for (Song s : api().search(query)) {
            out.add(new NetResult.Song(new NetTrack(
                NetUris.of("myserver", s.id), s.title, s.artist, s.durationMs, s.coverUrl)));
        }
        return out;
    }

    @Override
    public NetStream stream(String uri) throws IOException {
        String id = NetUris.idOf(uri);
        return new NetStream("https://music.example.com/stream/" + id, "audio/flac", 0, -1L, 3600L);
    }

    // playlist, album, artist, song, similar, link: likewise. lyrics and feed are optional:
    // BlockingNetworkSource answers null and an empty list unless you override them.
}
```

The models take their optional arguments last and may leave them out (`new NetTrack(uri, title,
artist, durationMs, thumbnail)`); `NetworkHost` and `NetUris` are called statically.

### Manifest meta-data

Read by Axtra without starting the plugin.

| Key | Required | Meaning |
|---|---|---|
| `frb.axtra.network.id` | yes | A stable id for the source. |
| `frb.axtra.network.scheme` | yes | The scheme of every song URI this plugin gives (`[a-z][a-z0-9+.-]{1,31}`). **Never change it** once songs are kept anywhere. `http`, `https`, `file`, `content`, `data`, `intent`, `javascript` and `android.resource` are refused. |
| `frb.axtra.network.kinds` | no | What search can be narrowed to: any of `SONGS,ARTISTS,ALBUMS,PLAYLISTS`. |
| `frb.axtra.network.artwork` | no | An `https` cover URL template with `{id}`, for kept songs that have no picture of their own. |
| `frb.axtra.network.web.{song,album,artist,playlist}` | no | `https` page templates with `{id}`, for "open on the web". |
| `frb.axtra.network.audio` | no | `full` (default), `preview` or `none`: what your songs play as. See [Working together](#working-together). |

The provider's `android:label` is the name the listener sees (at most 60 characters are shown).

### Versions, without writing one

The SDK has a `versionCode` and a `versionName`, as an app does (`NetworkSdk.VERSION_CODE`,
`NetworkSdk.VERSION_NAME`). The code is the name as a number, major × 100 + minor × 10 + patch:
0.1.0 is 10, 0.1.1 would be 11, 1.2.3 would be 123. It rises with every release, and each addition
to the contract will be marked with the code it came in. The SDK's own manifest
writes both into every APK built with it, the app's and yours (`frb.axtra.network.versionCode`,
`.versionName`), so you write no version, and neither side has to keep up with the other:

- **A plugin newer than the app works.** The app reads what it knows and leaves the rest; what is
  new in your plugin is used once the listener updates the app.
- **A plugin older than the app works.** The app asks it only for what its version code has, so
  it is never asked a call it does not know.
- **Only you can make your plugin need a newer app**, when it cannot work without something new:
  add `<meta-data android:name="frb.axtra.network.minVersionCode" android:value="20" />` to the
  provider (20: your plugin is nothing without its videos). An app older than that lists it as *Needs a newer Axtra MP*: it cannot be approved and
  is never called; an approval it had is kept for when the app catches up. Leave it out and your
  plugin always works.
- **Answer the app that asks.** Inside any call, `NetworkCaller.versionCode()` is the version code
  of the app making it. When a later version adds a form an older app cannot read, answer that
  app in the form it knows.
- Android cannot refuse to install an APK for another app's version, so say it on your own screens:
  `NetworkHost.status(context)` gives `READY`, `MISSING` or `TOO_OLD` (every host older than your
  `minVersionCode`), read from the manifest of the apps hosting plugins (those with an activity for
  `frb.axtra.network.action.HOST`). `NetworkHost.openIntent(host)` opens one, for instance to
  approve your plugin.
- The listener sees your SDK version in your plugin's sheet, and whether it is older or newer than
  the app's.

| versionCode | versionName | Added |
|---|---|---|
| 10 | 0.1.0 | Everything in this guide except below |
| 20 | 0.2.0 | `video(uri, maxHeight)` and `NetVideo`: a song's music video; `NetStream.cache`: whether a song may be kept; `exportSettings()` and `importSettings()`: your settings in the listener's configuration; `AxtraLibrary`: the Library and playlists, as far as the listener lets you |
| 30 | 0.3.0 | Working together: `NetTrack.isrc`, `find(song)`, `NetStream.preview`, `NetUnavailable`, manifest `audio` |

Rules the SDK keeps, so a plugin and an app of any two versions work together:

- Names never change: meta-data keys, actions, wire methods and JSON fields.
- Additions only, optional, with a default; a meaning never changes.
- The app ignores what it does not know, and asks a plugin only for what it declared (search kinds
  in `kinds`) and what its version code has.
- The app reads plugins of every older version code, for good.

## Your own screens

Optional. The provider alone is the plugin: with no activity at all it is found, approved,
searched and played the same, and Axtra shows no Open button for it.

What belongs to the service (signing in, a server's address, quality, accounts, browsing its
catalogue) stays in the plugin's own screens: Axtra draws no screen of yours. Tapping a plugin in
the Network tab opens its sheet, with three doors usable before and after approval:

- **Open**: an activity of yours. Axtra looks for one answering
  `frb.axtra.network.action.SETTINGS` in your package, then for your launcher activity. With
  neither, the button is not shown.
- **App info**: Android's page for your package.
- **Uninstall**: Android's own prompt; the listener confirms there.

So a plugin may have its own launcher icon, or none at all and still be reachable:

```xml
<activity android:name=".SettingsActivity" android:exported="true">
    <intent-filter>
        <action android:name="frb.axtra.network.action.SETTINGS" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
</activity>
```

Plain views keep a plugin small: `sample/` draws its screen from an XML layout with no Compose
and no AppCompat, and its shrunk release APK is about 125 KB.

Under the doors the sheet holds Axtra's own part: approval, how far the plugin may into the
Library (see below), the songs it keeps (⋮), its changes, and revoking.

### The Library and playlists

The listener chooses, per plugin, how far it may into Axtra's Library: **No** (the default),
**Read**, or **Read & change**. Read also lets Axtra name songs on the phone to you for Finds and
music videos. From your own screens, with `AxtraLibrary` (since 0.2.0):

```kotlin
// Blocking calls on Binder: never on the main thread.
val library = AxtraLibrary.connect(context) ?: return   // no Axtra with a Library (none, or older than 0.2.0)
when (library.access()) {
    LibraryAccess.NONE -> showHint("Let this plugin into your Library on its sheet in Axtra")
    LibraryAccess.READ -> compare(library.playlists(), library.songs(offset = 0))
    LibraryAccess.EDIT -> {
        val id = library.playlists().firstOrNull { it.yours && it.name == "Liked" }?.id ?: library.createPlaylist("Liked")
        library.addTracks(id, liked)          // your own songs, brought into the Library
    }
}
```

| Call | Needs | |
|---|---|---|
| `access()` | — | What the listener chose, now. Never refused. |
| `songs(offset, limit)` | Read | The Library, newest first, `LibrarySong(id, title, artist, album, durationMs, uri)`. |
| `playlists()` | Read | `LibraryPlaylist(id, name, size, yours)`; `yours` = made by you. |
| `playlist(id, offset, limit)` | Read | Its places in order, `LibraryEntry(position, song)`. |
| `createPlaylist(name)` | Read & change | Its id. Up to 100 characters. |
| `add(id, songIds)` | Read & change | Library songs to its end; one already in it stays where it is. |
| `addTracks(id, tracks)` | Read & change | Your own songs (`NetTrack` of your scheme), brought into the Library first. |
| `remove(id, positions)` | Read & change | Takes places out. |
| `move(id, order)` | Read & change | Every current position, in the new order; a stale one is refused. |
| `deletePlaylist(id)` | Read & change | Only one you made. |

- A song's `uri` is given only for your own songs; every other song has none.
- At most 500 songs or places in one call (`AxtraLibrary.MAX_PAGE`), and a few calls at once.
- A refusal is a `LibraryRefused` with a `reason`: `NO_ACCESS`, `READ_ONLY`, `NOT_YOURS`,
  `NOT_FOUND`, `TOO_MUCH`. Anything else that fails is an `IOException`.
- Every change shows: Axtra tells it as it happens, lists it under "Changes by the plugin" on your
  sheet, marks the playlist "via <your name>", and lets the listener undo it. Change playlists only
  when your listener asks, on your screens, and say what you will do.
- A call may start Axtra's process. Your plugin is known by the uid Android reports, not by
  anything it sends.

### Your settings in the listener's configuration

Axtra keeps the listener's configuration in a folder they chose, so a reinstall or a new phone
gets it back. Yours can come along: answer `exportSettings()` with your settings as text (JSON is
best, at most 64 KB), and take them back in `importSettings(settings)`.

```kotlin
override suspend fun exportSettings(): String? =
    JSONObject().put("server", prefs.server).put("quality", prefs.quality).toString()

override suspend fun importSettings(settings: String) {
    JSONObject(settings).let { prefs.server = it.optString("server"); prefs.quality = it.optString("quality") }
}
```

- Asked when the listener leaves Axtra (and when they save by hand), not every minute; kept as
  `Axtra/plugins/<your.package>.json`, rewritten only when your answer changes.
- Given back only to your package **signed by the same key**, and only once the listener has
  approved your plugin on that phone. Approving shows a line that your settings come back.
- What you gave may come back to a newer version of your plugin: read it as you would an old
  version's prefs.
- **Never a sign-in.** No token, cookie, password or anything that opens an account: the folder is
  plain files in the phone's storage, which file managers and other apps with storage access may
  read, and it may be synced to a cloud. Ask the listener to sign in again.
- Leave both out (the defaults) and nothing is kept: your plugin starts fresh after a reinstall.

Until it is set up, answer calls with an error that says what is missing (`"Sign in first in
My Server"`): the listener reads it as the reason the source could not be reached.

## What the listener sees

Axtra shows the listener who is behind a plugin before it calls it, read from Android and from
your APK, never from what the plugin says of itself:

- **Asking to approve**: your name and icon, package name and version, what the plugin will see
  (searches in it, songs played from it, and the Library only as far as the listener chooses there), and
  that it is made by others, not Axtra. If your scheme is already served by another plugin, the
  sheet says the two are alike: both may be approved, and the listener chooses whose turn it is.
- **About the publisher**: the name in your signing certificate (with a note that nobody checks
  it), where the APK was installed from (a store, a browser, a computer), when it came to the
  phone, and your certificate's fingerprint, "the same as when approved" or, after a change, both.
  A debug key is named as one: anybody may sign with it.
- **Network SDK**: the version your plugin is built with, beside Axtra's:
  - the same: nothing more to say;
  - older: it works, and the sheet says that what came later waits for you to update the plugin;
  - newer: it works; what is new is used once Axtra is updated;
  - needing a newer Axtra (your `minVersionCode`): in the warning colour, and never called.

So sign with a key that carries your real name, keep it, and build with a recent SDK.

## Your icon and name

Axtra draws your app icon on the plugin's row, its sheet and its folder. It reads the icon **raw
from your APK**, so the listener's theme, launcher shape or icon pack never changes it:

- The icon of your launcher activity, else your application's `android:icon`.
- An adaptive icon is drawn as its background and foreground layers, the middle 72 dp of 108,
  in one rounded square (25% corners). Give it a `monochrome` layer too, for themed launchers.
- A legacy icon is drawn as it is. No icon at all: Axtra shows a plain play mark.

Make the mark your own. Do not borrow Axtra's horizon, or a service's logo you have no right to:
the listener tells sources apart by it, and a borrowed one misleads.

Use a package name under your own name or domain (`io.github.<you>.<plugin>`, `com.example.…`),
never `frb.axeron.*`. Approval is bound to it: a new package name is a new plugin, asked about
again. Songs already in the Library come back under it if it keeps the same scheme.

## The contract

Every call may throw; whatever is thrown reaches Axtra as an error the listener sees as
"could not be reached". Calls run on binder threads and may block on the network.

### Song URIs

A song is named by `<scheme>:<id>`, where the id is yours (a database id, a file id, a path).
Axtra stores the URI in the Library and asks for a playable URL only when the song starts, so the
URI must stay valid for as long as the song exists on your side. Songs with another scheme are
dropped.

### What a song says

`NetTrack` needs `uri`, `title` and `durationMs`; the rest is optional, and what you leave out is
simply not shown. Axtra shows the song's info sheet from `song(uri)`, so answer it fully there even
when search results carry less.

| Field | Shown as |
|---|---|
| `artist`, `album`, `thumbnail` | The song's lines and cover everywhere. |
| `artistId`, `albumId` | Artist › and Album › in the info sheet: they open `artist(id)` and `album(id)` in your folder. Give them only when those calls answer for that id. |
| `year`, `genre`, `trackNumber` | Rows of the info sheet. `0` or `null`: no row. |
| `explicit` | A small mark beside the song, and a row in its info. Nothing is hidden by it. |

### Lyrics

`lyrics(uri)` answers the song's words as LRC: lines stamped `[mm:ss.xx]` follow the song, and
`<mm:ss.xx>` before each word (Enhanced LRC) fills it as it is sung; lines without stamps show as
plain text. `credit` names who the words come from, when you must say so; Axtra shows it after
your source's name. Axtra asks you first, before any lyrics site, and waits 5 seconds: timed words
of yours are shown as they are; plain ones stand in only until a timed version is found elsewhere.
Under the last line Axtra names where the words came from (your source's name, then `credit`) and
their form (timed by word, by line, or plain). When your plain words were passed over for timed
ones, it says so there, and the listener can choose yours for that song.
Answer `null` when you have none.

### Music video

`video(uri, maxHeight)` answers the song's music video, at most `maxHeight` pixels high (360, 480
or 720: the listener's choice of data). Axtra plays it muted behind the song as Now Playing's sky,
so the song stays the sound: serve the picture alone if you can, it is less to fetch. Only the
artist's own video: Axtra shows it without the listener picking it, so a lyric video, a live take
or a fan's upload is no answer. Answer `null` when there is none.

Axtra asks only while the listener has music videos on, or has the song's sheet open (to offer
the switch), and keeps your answer until `expiresInSec` (a `null` for half an hour). It follows the
song's clock: a longer video is cut, a shorter one loops. Since 0.2.0; an app on 0.1.0 never asks.

A song on the phone can get a video from you too, if the listener lets you read the Library: Axtra
searches you for the same title and artist, then asks `video()` of the song it found. Which of your
songs matched is remembered across runs (a "none" for a week), so a search that answers differently
tomorrow does not change the video.

Answer the same video for the same song each time, and keep your own choice if finding it costs
you a search: Axtra keeps the video's bytes on disk (up to 500 MB, the least recently played let go
first), filed under your song, the height and the file's length. The same file is read from disk
the next time, even after your URL has expired; another video is fetched again. A video read as
one file (`format` FILE) is kept; HLS and DASH are played but not kept. The same file is also what
the listener can put behind a shared lyrics card, so a video of the artist's own matters there too.

### Feed

`feed()` answers the songs your service would offer this listener now: its home page, flattened
into one list. Axtra asks when the listener has too few songs of their own to start the mood mix
from (a new Library), once while it runs, and only with "Temuan dari jaringan" on. The songs are
candidates: Axtra measures each one itself and shows only those that suit the time of day, among
the listener's own songs and other sources' offers, taken in turns. Your shelves, their titles,
your order and your mood labels are not asked for, and Axtra tells you nothing back about what
was kept. An empty list is fine; so is not writing it at all.

### Calls

| Call | Answer | Notes |
|---|---|---|
| `search(query, kind)` | `List<NetResult>` | Songs can be let in as they are; artists, albums and playlists open into songs first. |
| `playlist(id)`, `album(id)` | `NetList` | Read again when the listener updates a list they follow: keep the id stable. |
| `artist(id)` | `NetArtist` | Top songs, albums, and `allSongs`: a playlist id of all their songs, if you have one. Since 0.3.0 also `description` (plain sentences about the artist) and `related` (artists set beside them), both optional. |
| `song(uri)` | `NetTrack` | One song's details. |
| `similar(uri)` | `List<NetTrack>` | Songs like this one, itself left out. An empty list is fine. |
| `stream(uri)` | `NetStream` | Where the bytes are now. Asked once per song while `expiresInSec` holds (at most an hour), and again if the URL is refused early (401, 403, 410). See below. |
| `link(text)` | `NetLink?` | What pasted text points at, as your own links read; `null` when it is not yours. Asked only of text shaped like a link: no spaces, and a `/` or `:` in it. |
| `lyrics(uri)` | `NetLyrics?` | Optional (the default answers `null`). LRC text; see above. |
| `video(uri, maxHeight)` | `NetVideo?` | Optional (the default answers `null`). The song's own music video; see above. |
| `feed()` | `List<NetTrack>` | Optional (the default answers none). Candidates for the mood mix; see above. |

### Streams

`NetStream.uri` must be:

- `https://…`, or `http://…` to a server on the home network (`10.x`, `172.16–31.x`, `192.168.x`,
  `*.local`, `*.lan`, `*.home.arpa`). Anything else is refused.
- readable by a plain HTTP client **with byte ranges** (`Range:` → `206`): Axtra seeks and caches
  by range.
- valid for `expiresInSec`; Axtra asks again after it (at most once an hour otherwise).

A server that wants a sign-in in the request names it in `headers` (`Authorization`, a cookie, a
`User-Agent`): Axtra sends them with every request for that stream, its own reads of the song
(waveform, loudness, a shared clip) included. At most 16, each value under 4096 characters without
line breaks; headers that shape the transfer itself (`Host`, `Range`, `Content-Length`,
`Transfer-Encoding`, `Connection`, `Accept-Encoding` and the like) are Axtra's and dropped. A token
in the URL works too. The `mimeType` is a hint (`audio/flac`, `audio/mpeg`, `audio/mp4`, …);
Axtra reads the container.

`loudnessLufs` names the stream's integrated loudness (EBU R 128), when you know it; from
ReplayGain it is `-18 - trackGainDb`. Axtra matches volume by it from the first second, until it
has measured the song itself; values outside -70…0 are taken for a unit mistaken and ignored.

`format` says how `uri` carries the song: `FILE` (the default, one file read with ranges), `HLS`
(an `.m3u8` playlist, multivariant or not) or `DASH` (an `.mpd` manifest). Axtra plays all three,
and names the form under the song ("AAC · 44,1 kHz · 96 kbps · HLS"). For its own readers
(waveform, mood, loudness, a shared clip) it joins the segments into one file: the initialization
segment, then every segment in order. So:

- The song must have an end: a live playlist (no `#EXT-X-ENDLIST`, or a dynamic MPD) is never
  joined or measured. Axtra is a player of songs, not of broadcasts.
- Segments are fMP4 (`#EXT-X-MAP`, a DASH `SegmentTemplate` or `SegmentList`), MPEG-TS, or one file
  (`SegmentBase`). From an HLS multivariant playlist the first audio rendition is read, else the
  richest variant; from DASH, the richest audio representation of the one period.
- Segments named by byte range must be served with ranges (`206`).
- Segments are cached under the song and their path, so a song heard through plays offline even
  though your URLs are signed and change.
- Every playlist, segment and redirect is held to the rule of `uri`: `https`, or plain `http` to
  the home network. One that leaves it (an `https` playlist naming `http` segments on the web,
  say) stops the song.
- `headers` go to the host of `uri` alone. Segments served from another host (a CDN) get none:
  sign them in their URLs.

Locked streams are refused, with "its source locks it (DRM)": an HLS segment behind an `EXT-X-KEY`
(AES-128 included) or with DRM, a DASH representation with `ContentProtection`. Axtra opens no lock.

A song heard through is kept in Axtra's cache and plays again without asking you, up to the size
the listener picks for your plugin (256 MB, 1 GB by default, 4 GB, or none) in its sheet's ⋮.

Whether a service's songs may be kept on the phone is the service's terms, and so yours to say:
`cache = NetStream.Cache.NONE` on a stream, and Axtra writes none of it to storage. The song is
fetched each time it plays and never plays offline; the listener's sizes for your plugin are
locked, with a line saying your plugin does not allow keeping. Axtra's own readers of the song
(waveform, loudness, a shared clip) keep one working copy, of the newest such song alone, gone
when the app starts again. A video's stream (`NetVideo.stream`) follows the same field. Set at a
stream, the rule holds for the plugin from then: once `NONE` comes, what was kept of yours goes.

A service that gives only a sample of each song (thirty seconds, say) says so with
`preview = true`. Axtra then looks for the same song in the listener's other approved sources, by
title, artist and length, and plays the whole song from there; the song stays one in the Library
with both sources, and the listener can split them if the match is wrong. Only when no other
source has it does the sample play. Leave it `false` for a full song, even a short one.

### Working together

A listener may have a source of samples (a service giving 30 seconds), a catalog with no sound,
and a source of whole songs. Axtra joins them: a song one cannot play whole plays from another
that has it, as one Library song. Plugins never talk to each other; Axtra asks, checks and
chooses, and the listener decides which plugins may help and in what order. A plugin learns
another's song only once the listener lets it help (or lets it read the Library).

- **Say what you play.** `frb.axtra.network.audio` is `full` for whole songs, `preview` for samples,
  `none` for no sound. Left out, it reads as `full`; say it anyway, so a reader of your manifest
  knows. Axtra fills a `preview` or `none` plugin's kept songs in from other sources before they
  are played, and asks only `full` plugins to fill in.
- **Mark each sample.** `NetStream(..., preview = true)`, where the stream holds only part of the
  song.
- **Say why you refuse.** `throw NetUnavailable(NetUnavailable.Reason.REGION, "Not in your country")`
  from `stream`: the song plays from elsewhere, and the listener reads the reason. A plain exception
  stays an error.
- **Give the ISRC** in `NetTrack.isrc` when your service has it: the same recording is then found
  for certain.
- **Answer `find(song)`** if your service can look a song up better than its search (by ISRC, say).
  Axtra checks your answer as it checks a search, so a wrong song never plays.

Your manifest and your flags are taken at your word, and then the sound is checked. Once a song is
open, Axtra compares how long it really lasts with the song's `durationMs`: a sound under half the
song and 30 s or more short (songs of a minute and longer) is a sample, whatever was declared. Your
own song is then played as a sample, filled in from another source when one has it. A stream you
gave as another's whole song is unpaired for good, and the next source is asked. A `preview`
stream is never taken as another's whole song. The listener sees none of this: the song goes on
whole, or plays as the 30 seconds it is. So give `durationMs` as the song's own length.


### Pictures

`thumbnail` and artwork must be `https`; anything else is dropped and the song shows without one.

## Limits Axtra enforces

| | Limit |
|---|---|
| `link`, `song`, `stream`, `lyrics` | 15 s to answer (lyrics: Axtra stops waiting after 5 s and shows what else it has) |
| `search`, lists, artists, `similar`, `feed`, `video` | 30 s to answer |
| Calls waiting at once, per plugin | 4; more are refused until one answers |
| Rows per answer | 200 (a list: 5000 songs) |
| Text fields | 500 characters (lyrics: 200 000) |
| One reply | 16 MB; past ~200 000 characters it crosses by pipe when the app offers one, else under ~1 MB (Android's binder limit) |

A call over its time is given up: the listener sees the source as unreachable. Your thread keeps
running until it ends, so let blocking calls time out on your side too.

## Approval and your signing key

When the listener approves a plugin, Axtra keeps its package name **and the SHA-256 of its
signing certificate**. Consequences:

- Keep your key. An APK of the same package signed by another key (after an uninstall) is turned
  off and the listener is asked again, shown both fingerprints.
- Rotating your key with APK Signature Scheme v3 keeps the approval: Axtra accepts any
  certificate in the rotation history.
- Two plugins may serve one scheme, approved together; only one plays its songs at a time, the
  one the listener chooses. Approving yours never takes over the other's songs by itself.

### Answering only some apps (optional)

Your provider is exported, so any app may call it. To answer only Axtra MP, override `admits`:

```kotlin
override fun admits(callingPackage: String?): Boolean {
    val pm = context?.packageManager ?: return false
    return callingPackage == "frb.axeron.musicplayer" &&
        pm.hasSigningCertificate(callingPackage, AXTRA_CERT_SHA256, PackageManager.CERT_INPUT_SHA256)
}
```

`callingPackage` is checked by Android against the caller's uid; it cannot be forged.

### Shrinking (R8)

The SDK ships its own keep rules (`consumer-rules.pro`), applied to your APK as to the app's, so a
release built with `minifyEnabled` or AGP's `optimization` needs nothing from you for the SDK: the
search and list kinds that cross between the two APKs keep their names, and your provider and
settings screen are kept because the manifest names them. Your own code is yours to keep: if your
source reads its own classes reflectively (a JSON library mapping into data classes, say), that
library's rules apply as usual.

## Example: your own music server

A sketch for a server that speaks the Subsonic API (Navidrome, Airsonic, …). The plugin keeps
the server address and credentials in its own settings, set up in an activity of its own.

```kotlin
class SubsonicSource(private val server: Server) : NetworkSource {

    override suspend fun search(query: String, kind: NetKind): List<NetResult> {
        val r = server.get("search3", "query" to query, "songCount" to "50")
        return when (kind) {
            NetKind.SONGS -> r.songs.map { NetResult.Song(it.toTrack()) }
            NetKind.ALBUMS -> r.albums.map { NetResult.Album(it.id, it.name, it.artist, server.coverUrl(it.coverArt)) }
            NetKind.ARTISTS -> r.artists.map { NetResult.Artist(it.id, it.name, null, null) }
            NetKind.PLAYLISTS -> emptyList()
        }
    }

    override suspend fun album(id: String) = server.get("getAlbum", "id" to id).album.let { a ->
        NetList(a.id, a.name, a.artist, a.songs.map { it.toTrack() }, NetList.Kind.ALBUM)
    }

    override suspend fun stream(uri: String): NetStream {
        val song = server.get("getSong", "id" to NetUris.idOf(uri)!!).song
        return NetStream(
            // Subsonic signs in by the URL; a server that wants a header names it in `headers`.
            uri = server.signedUrl("stream", "id" to song.id, "format" to "raw"),
            mimeType = song.contentType, bitrate = song.bitRate * 1000, contentLength = song.size, expiresInSec = 3600,
            // OpenSubsonic's ReplayGain, as LUFS: matched from the first second.
            loudnessLufs = song.replayGain?.trackGain?.let { -18f - it },
        )
    }

    // OpenSubsonic's getLyricsBySongId: timed lines when the server has them.
    override suspend fun lyrics(uri: String): NetLyrics? {
        val l = server.get("getLyricsBySongId", "id" to NetUris.idOf(uri)!!).lyricsList.structuredLyrics.firstOrNull() ?: return null
        val text = l.line.joinToString("\n") { line -> line.start?.let { "[%02d:%05.2f]".format(it / 60_000, it % 60_000 / 1000.0) + line.value } ?: line.value }
        return NetLyrics(text)
    }

    // What the server would offer: its random songs stand in for a home page.
    override suspend fun feed() = server.get("getRandomSongs", "size" to "50").randomSongs.song.map { it.toTrack() }

    private fun Song.toTrack() = NetTrack(
        NetUris.of("subsonic", id), title, artist, duration * 1000L, server.coverUrl(coverArt), album,
        artistId = artistId, albumId = albumId, year = year ?: 0, genre = genre, trackNumber = track ?: 0,
        explicit = explicitStatus == "explicit",
    )

    // playlist, artist, song, similar ("getSimilarSongs2"), link: likewise.
}
```

On the home network the server may answer plain `http` on a private address; reached from
outside, it must be `https`.

## Testing

- Build and install `sample/` (`./gradlew :sample:installWholeDebug` in this repository) beside
  Axtra MP to see the host's side with a plugin known to work: approval, its sheet, its folder.
  `:sample:installClipDebug` adds a second plugin beside it, samples only (`clip:`), to see two
  [work together](#working-together): its First and Second share an ISRC with the whole one's, its
  Fourth is its own, and its Fifth is refused (`NetUnavailable`, `REGION`).
  Each part of the contract has a case in it, reached by a search in its folder, by its URI, or by the call itself:

  | Case | What it shows |
  |---|---|
  | `First`, `Second`, `Third` | Song details, Artist › and Album ›; lyrics timed by word (`sample:1`) and plain (`sample:2`); the explicit mark (`sample:3`); a loudness of -9 LUFS on their streams |
  | `similar`, `feed` | Songs like one, and the feed (songs 2 and 3) |
  | playlist `big-<n>` | A reply of n songs, past what one Bundle carries (the pipe) |
  | `sample:auth-<host>:<port>` | A stream that needs a header, from a home-network server |
  | search `seg-<form>@<host>:<port>` | A song as segments from a home-network server: `hls-fmp4`, `hls-ts`, `dash`, and `hls-locked` (refused) |
  | search `once@<host>:<port>` | A song its source does not allow to be kept (`Cache.NONE`): `/song.wav` from a home-network server, never offline; the plugin's sheet locks its sizes |
  | its screen's **Sync the sample playlist** | `AxtraLibrary` by its access: off says so, Read counts songs and playlists, Read & change makes "Sample picks" with songs 1–3 and takes the first out again, all in the plugin's changes |
  | its screen's server address | A setting that goes with Axtra's configuration (`exportSettings`, `importSettings`) |
  | search `video@<host>:<port>` | A song with a music video: `/video.mp4` from a home-network server that answers byte ranges, behind Now Playing with music videos on, and on a shared lyrics card |
  | search `slow`, `crash`, `foreign` | A call over its time, one that throws, and songs of another source with a picture on the phone (all refused) |

- Call your provider directly; the args go in `--arg`:

      adb shell "content call --uri content://<your.authority> --method search --arg '{\"query\":\"x\",\"kind\":\"SONGS\"}'"

  The answer is `result` = `{"v": …}` or `error` = text.

## Wire format

Each call is `ContentProvider.call(method, null, extras)` with `extras["args"]` a JSON object and
`extras["versionCode"]` the app's SDK version code. The reply Bundle holds
`versionCode` (the plugin's) and either `result` (a JSON object `{"v": <answer>}`) or `error`
(text). `NetworkSourceProvider` does this for you; it is described for completeness.

| Method | `args` | `v` |
|---|---|---|
| `search` | `{query, kind}` | `[result]` |
| `playlist`, `album`, `artist` | `{id}` | `list`, `list`, `artist` |
| `song`, `similar`, `stream` | `{uri}` | `track`, `[track]`, `stream` |
| `link` | `{text}` | `link` or `null` |
| `lyrics` | `{uri}` | `{text, credit?}` or `null` |
| `feed` | `{}` | `[track]` |

- `track`: `{uri, title, artist?, durationMs, thumbnail?, album?, artistId?, albumId?, year?, genre?, trackNumber?, explicit?}`
- `result`: `{type: "song", track}` or `{type: "artist"|"album"|"playlist", id, title, caption?, thumbnail?}`
- `list`: `{id, title, author?, kind: "PLAYLIST"|"ALBUM", tracks: [track]}`
- `artist`: `{id, name, thumbnail?, songs: [track], allSongs?, albums: [result], description?, related?: [result]}`
- `stream`: `{uri, mimeType, bitrate, contentLength, expiresInSec, headers?: {name: value}, loudnessLufs?, format?: "file" | "hls" | "dash"}`
- `link`: `{type: "song", uri, playlistId?}` or `{type: "playlist"|"album"|"artist", id}`

Unknown fields are ignored and unknown result types are skipped, so later versions can add to
them without breaking older apps.

A reply too big for the Bundle: the app puts the write end of a pipe in
`extras["pipe"]` (a `ParcelFileDescriptor`). A reply whose JSON is over 200 000 characters is
written there as UTF-8 and the pipe closed; the Bundle then holds `piped: true` in place of
`result`. Binder carries a reply in a buffer of about 1 MB, and a playlist of ~1750 songs with
artwork already overflowed it. Either side may ignore the pipe: an app that sends none gets
`result`, and a plugin that does not know it answers `result`.
