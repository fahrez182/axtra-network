# Changelog

The SDK's `versionCode` is its version name as a number, major × 100 + minor × 10 + patch
(0.1.0 is 10, 1.2.3 would be 123). Every addition is
optional on both sides, so a plugin and an app of any two versions keep working together, each
without what the other lacks; only a plugin's own `minVersionCode` can make it need a newer app.
While the SDK is 0.x its Kotlin API may still change between minor versions.

## 0.3.0 (versionCode 30)

Plugins that work together, the app between them: a song one plugin cannot play whole plays from
another the listener lets help, and the listener reads why. No plugin learns of another; every
addition is optional, and plugins and apps of 0.2.x go on as before.

### Plugins of one scheme
- Approval is a gate only. Two plugins of one scheme may now be approved together, and approving
  one no longer revokes the other: `NetworkSources.prefer(packageName)` gives one the scheme's
  turn (its songs, kept ones too, play through it), `turnsFor(scheme)` lists them, the one whose
  turn it is first. A newly approved plugin waits while another already plays its scheme.

### A song (`NetTrack`)
- `isrc`: the recording's ISRC, when the service knows it. The same recording in another source is
  then found for certain, however each words its title. Anything not shaped as an ISRC is dropped.

### An artist (`NetArtist`)
- `description`: a few plain sentences about the artist, as your service has them. The app keeps
  the first 2,000 characters.
- `related`: artists your service sets beside this one, most alike first; the app keeps 30.
  Both default to none, and an older app ignores them.

### Calls
- `find(song)`: your songs that are `song`, a song of another source, best first, as your service
  can tell (its ISRC, an exact lookup). Null by default: the app searches you by words. The app
  checks every answer itself, and searches by words when none holds.

### A stream (`NetStream`)
- `preview`: the stream is only a sample of the song. The app plays the whole song from another
  source that has it, joined to the same Library song; the sample plays only when none has it.
  `false` by default; an older app plays the sample.

### Refusing a song (`NetUnavailable`)
- Thrown by `stream` with a `Reason` (`REGION`, `REMOVED`, `SIGN_IN`, `PLAN`, `BUSY`, `OTHER`): the
  app plays the song from another source and tells the listener why. Any other exception stays an
  error, as before.

### Manifest
- `frb.axtra.network.audio`: `full` (the default), `preview` (samples only) or `none` (a catalog of
  no sound). The app fills in such a source's kept songs from others before they are played, and
  never asks a `none` source for a stream. The word is checked: a song whose opened sound lasts
  under half its `durationMs` (and 30 s or more short) plays as a sample whatever was declared,
  and a stream given as another's whole song that proves short, or is marked `preview`, is never
  used for it again.

## 0.2.0 (versionCode 20)

### Calls
- `video(uri, maxHeight)`: the song's music video (`NetVideo`), which the app plays muted behind
  the song as its sky. Only the artist's own video; null when there is none. Optional: an app
  does not ask a plugin built on 0.1.0, and a plugin on 0.2.0 is not asked by an older app.

- `exportSettings()` and `importSettings(settings)`: the plugin's own settings, kept with the
  listener's configuration folder and given back after a reinstall or on a new phone, only to the
  same package signed by the same key. Never a sign-in. Optional.

### The Library (`AxtraLibrary`)
- A plugin reads the app's Library and playlists, and makes and changes playlists, as far as the
  listener chose for it: no (the default), read, or read and change. It deletes only playlists it
  made; every change is told to the listener and can be undone. Replaces the one switch of 0.1.0
  (sending titles of songs on the phone): on, it reads as read.

### A stream (`NetStream`)
- `cache`: `KEEP` (the default, as before) or `NONE`, a song the service does not allow to be
  kept: never written to storage, never offline. The listener's size for the plugin is locked.

### A video (`NetVideo`)
- The `stream` (a `NetStream`, video only is best), its `title`, `durationMs`, `thumbnail` and
  `height`. The app follows the song's clock, so a video of another length is looped or cut.

## 0.1.0 (versionCode 10)

The first release.

### Calls
- `search`, `playlist`, `album`, `artist`, `song`, `similar`, `stream` and `link`: what a source
  answers so Axtra can search it, open its lists and pages, and play its songs.
- `lyrics(uri)`: the song's words as LRC (timed by line, or by word with Enhanced LRC) or plain
  text, with an optional credit. Optional.
- `feed()`: songs the service would offer the listener now, as candidates for Axtra's mood mix.
  Optional.
- Kotlin (`NetworkSource`, suspending) or Java (`BlockingNetworkSource`, plain methods).

### A song (`NetTrack`)
- Title, artist, album, duration and cover; `artistId` and `albumId` to open its artist and album;
  `year`, `genre`, `trackNumber`; `explicit`, a mark that hides nothing.

### A stream (`NetStream`)
- One file read with ranges, or HLS or DASH segments (`format`), cached for offline play. Locked
  streams (DRM, an HLS `EXT-X-KEY`) are refused.
- `headers` for a sign-in by header, sent to the stream's host alone.
- `loudnessLufs`, so volume is matched from the first second.
- `https`, or plain `http` to a server on the home network, for every playlist, segment and
  redirect.

### Versions
- `versionCode` and `versionName`, written into every APK by the SDK's manifest. A plugin newer
  or older than the app works; a plugin needs a newer app only when it says so in
  `minVersionCode`.
- `NetworkCaller.versionCode()`: the version code of the app making a call.
- `NetworkHost`: a plugin's own screens can tell whether an app on the phone can use it.

### The wire
- JSON through `ContentProvider.call()`; replies over 200 000 characters cross through a pipe, so
  lists of up to 5000 songs pass Android's binder limit.

### Sample
- A plugin with a case for each part of the contract (see the guide's Testing table).
