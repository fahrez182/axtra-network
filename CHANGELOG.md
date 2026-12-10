# Changelog

Each release that adds to the contract raises the SDK's `versionCode` by one. Every addition is
optional on both sides, so a plugin and an app of any two versions keep working together, each
without what the other lacks; only a plugin's own `minVersionCode` can make it need a newer app.
While the SDK is 0.x its Kotlin API may still change between minor versions.

## 0.1.0 (versionCode 2)

The first release. It replaces 1.0.0, which was withdrawn while plugins were still few; a plugin
built against 1.0.0 keeps working with Axtra, without what is listed here.

### Calls
- `lyrics(uri)`: the song's words as LRC (timed by line, or by word with Enhanced LRC) or plain
  text, with an optional credit. Axtra asks the source first; its timed lyrics are shown as they
  are, plain ones until a timed version is found elsewhere. Optional; the default answers none.
- `feed()`: songs the service would offer the listener now, as one flat list. Axtra asks when a
  listener has too few songs to start its mood mix from, measures each itself, and tells the
  source nothing back. Optional; the default answers none.

### A song (`NetTrack`)
- `artistId`, `albumId`: the song's info opens its artist's and album's pages in the source's folder.
- `year`, `genre`, `trackNumber`: rows of the song's info.
- `explicit`: a small mark beside the song, and a row in its info. Nothing is hidden by it.

### A stream (`NetStream`)
- `headers`: sent with every request for the stream (a sign-in by header); headers that steer the
  transfer are dropped.
- `loudnessLufs`: the stream's loudness, so volume is matched from the first second until Axtra
  has measured the song itself. Values outside -70…0 are ignored.
- `format`: `FILE`, `HLS` or `DASH`. Axtra plays segments, caches them for offline play, and joins
  them into one file for its waveform, mood and loudness readers. Locked streams (DRM, an HLS
  `EXT-X-KEY`) are refused; a form this SDK does not know is refused too.

### Versions
- The SDK has a `versionCode` (2) and `versionName` ("0.1.0"), written into every APK built with
  it, in place of the protocol number. A plugin newer than the app now works instead of being
  refused; a plugin needs a newer app only when it says so in `minVersionCode`.
- `NetworkCaller.versionCode()`: the version code of the app making a call, so a plugin can answer
  an older app as it can read.
- The app asks a plugin only for what its version code has: `lyrics` and `feed` are not asked of
  plugins built with 1.0.0.

### The wire
- Replies over 200 000 characters cross through a pipe the app offers, so lists of up to 5000
  songs pass Android's binder limit (about 1500 songs before).

### Hosts
- Plain `http` to a server on the home network now plays in Axtra: the guide promised it, but
  Android refused cleartext until the app allowed it.
- Every request for a song's bytes, playlists, segments and redirects included, is held to the
  rule of the stream's `uri` before it connects; `headers` go to that host alone.
- `stream()` is asked once per song while `expiresInSec` holds (at most an hour), for the player
  and Axtra's readers together, and again when the URL is refused early (401, 403, 410).
- `link()` is asked only of text shaped like a link, not of every letter typed.

### Sample
- Cases for each addition (see the guide's Testing table); `auth-` streams name a new URL at each
  lookup, as signed URLs do.
