# Troubleshooting

What goes wrong most often when a plugin meets Axtra MP, and why. Axtra writes why it left a
plugin out to logcat under the tag `NetworkSources`:

    adb logcat -s NetworkSources

## The plugin is not in the Network tab

Axtra lists a provider only when all of these hold:

- It has the intent filter with the action `frb.axtra.network.action.SOURCE`, and is exported.
- It names `frb.axtra.network.id` and `frb.axtra.network.scheme` in its meta-data.
- The scheme matches `[a-z][a-z0-9+.-]{1,31}` and is not one Axtra opens itself (`http`, `https`,
  `file`, `content`, `data`, `intent`, `javascript`, `android.resource`). Logcat: "names no usable
  scheme; left out".
- The APK carries an SDK version: it is built with the SDK as a dependency, whose manifest is
  merged into yours. A plugin that copies the SDK's classes without its manifest has none.
  Logcat: "names no SDK version; left out".

The list is read again when a package is installed, replaced or removed, so an APK installed with
`adb install -r` shows at once.

## "Needs a newer Axtra MP"

Your provider names `frb.axtra.network.minVersionCode` higher than the SDK version code of the
Axtra on the phone. The plugin is listed, cannot be approved and is never called. Either the
listener updates Axtra, or you lower `minVersionCode` and answer older apps as they can read
(`NetworkCaller.versionCode()`, see the [guide](plugin-guide.md#versions-without-writing-one)).
Leave `minVersionCode` out and this never happens.

On your own screens, `NetworkHost.status(context)` is `TOO_OLD` in this case, so you can say it
before the listener goes looking.

## The listener is asked to approve it again

The APK is signed by another key than the one approved: a debug build replacing a release, a new
machine, a lost keystore. Axtra shows both fingerprints and calls nothing until the listener
approves again. Sign every build the listener installs with one key; to change it, rotate with
APK Signature Scheme v3, which Axtra follows.

## Approved, but every call fails

Read the message under the source's name; [Errors](reference.md#errors) lists Axtra's own. Most
often:

- "did not answer within n s": your call waits on the network longer than its limit (15 s for a
  song, a stream, a link and lyrics; 30 s for the rest). Give your HTTP client a timeout under it.
- "is not answering": four calls are already waiting on your plugin. One call stuck for good
  holds a slot until your process dies.
- "This source does not answer …": your `admits` refused Axtra's package or certificate.
- Your own message: whatever you throw reaches the listener as text. Say what to do ("Sign in
  first in My Server").

Call the provider by hand to see the answer without Axtra:

    adb shell "content call --uri content://<your.authority> --method song --arg '{\"uri\":\"myserver:42\"}'"

## A song does not play

- **"Its source locks it (DRM)"**: an HLS segment behind `EXT-X-KEY`, or a DASH representation
  with `ContentProtection`. Axtra opens no lock.
- **The URL is refused**: `stream` must give `https`, or `http` to a home-network address
  (`10.x`, `172.16–31.x`, `192.168.x`, `*.local`, `*.lan`, `*.home.arpa`). The same holds for every
  redirect, playlist and segment: an `https` playlist naming `http` segments on the web stops the
  song.
- **Seeking fails or the song restarts**: the server ignores `Range:` and answers `200` with the
  whole file. Axtra reads by range; the server must answer `206`.
- **Segments from a CDN are refused with 401 or 403**: `headers` go only to the host of
  `NetStream.uri`. Sign segment URLs in the URL itself.
- **The URL expired early**: Axtra asks `stream` again once on a 401, 403 or 410, then gives up.
  If URLs last less than you say, lower `expiresInSec`.
- **A live HLS playlist** (no `#EXT-X-ENDLIST`) plays, but is never joined, measured or cached
  whole: Axtra plays songs, not broadcasts.

## Something is missing on screen

| What is missing | Why |
|---|---|
| The cover | `thumbnail` is not `https` (dropped), or the server refuses Axtra's request. |
| Artist › or Album › in the song's info | `artistId` or `albumId` is not given in `song(uri)`. Search results may carry less; `song` should answer fully. |
| Year, track number | Outside 1000–9999 or 1–9999: read as unknown. |
| Your lyrics | `lyrics` answered after 5 s (Axtra showed what it found elsewhere), or answered plain text and a timed version was found elsewhere: the note under the last line says so, and offers yours. Timed words of yours always win. |
| Songs from your `feed` | The listener has enough songs of their own to start the mood mix, or "Temuan dari jaringan" is off, or Axtra measured the songs and none suited the hour. |
| Your plugin asked for `link` | The pasted text has a space, or neither `/` nor `:`: it is searched instead. |
| Search tabs | Kinds not listed in `frb.axtra.network.kinds` are not offered. |
| Text cut short | Text fields stop at 500 characters, lyrics at 200 000; lists at 200 rows (a list: 5000 songs). |

## A big playlist comes back empty or fails

A reply past ~1 MB does not fit Android's binder buffer. Axtra offers a pipe with every call and
the SDK uses it on its own past 200 000 characters, up to 16 MB, so lists of 5000 songs pass. A
caller that offers no pipe (`adb shell content call`) gets the reply in the Bundle, and a big one
fails there.

## Release build breaks, debug works

The SDK's keep rules come with it; your own code is yours. A JSON library mapping into data
classes by reflection needs its rules as usual. If a release fails only inside `stream` or a list,
call the provider by hand (above) with the release APK installed.
