# Axtra network SDK

The contract between Axtra MP and network source plugins: separate APKs, by any publisher, that
let the player search a service and play its songs.

- `contract/`: the types (`NetworkSource`, `NetTrack`, …), the wire format, the plugin's
  `NetworkSourceProvider` and the app's `NetworkSources` / `NetworkSourceClient`.
- `sample/`: a plugin with fixed songs and no service, which also misbehaves on purpose for the
  host's tests. Its screen is optional and in plain views; the shrunk release is about 125 KB.
- `CHANGELOG.md`: what each version adds.

## Documentation
- [Plugin guide](docs/plugin-guide.md): how to write a plugin, from the first provider to
  streams, versions, signing and testing.
- [API reference](docs/reference.md): every type, field, call and meta-data key, with the
  version code it came in, and the errors the listener reads.
- [Troubleshooting](docs/troubleshooting.md): a plugin not listed, a song that does not play,
  something missing on screen.
- [Changelog](CHANGELOG.md).

## What a plugin gives Axtra
Search (songs, albums, artists, playlists), lists and artist pages, a song's details (album,
year, genre, track, explicit mark, links to its artist and album), songs like one, pasted links,
and a stream to play: one file, or HLS or DASH segments, with headers for a sign-in and a loudness
for volume matching. Optional: the song's lyrics (timed by line or by word), its music video
(played muted as Now Playing's sky), and a feed of songs the service would offer, which Axtra
measures and judges itself as candidates for its mood mix.

What Axtra never does with a plugin: send back what the listener likes, skips or plays; let a
service arrange Axtra's own screens; play a locked (DRM) stream.

## How a plugin is found and trusted
A plugin declares an exported `ContentProvider` (a subclass of `NetworkSourceProvider`) with the
action `frb.axtra.network.action.SOURCE` and meta-data `frb.axtra.network.{id,scheme,kinds,artwork,web.*}` (the SDK adds `frb.axtra.network.versionCode` and `.versionName` itself).
The app lists every such provider, but calls one only after the listener approves it; the
approval is bound to the package and the SHA-256 of its signing certificate. A plugin signed by
another key later is asked about again.

Data crosses as JSON through `ContentProvider.call()`: no plugin code runs in the app. Every
reply is checked (scheme, size, https-only addresses, time limits) before the app uses it.

## Responsibility
Axtra MP does not make, review or vouch for plugins. A plugin's publisher answers for the service
it reaches and that service's terms.

## Using it
From JitPack, by tag:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// your plugin's build.gradle.kts
dependencies {
    implementation("com.github.fahrez182:axtra-network:0.3.0")
}
```

In Groovy (`settings.gradle`, `build.gradle`):

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url 'https://jitpack.io' }
    }
}

dependencies {
    implementation 'com.github.fahrez182:axtra-network:0.3.0'
}
```

Needs minSdk 28 and compileSdk 30 or newer; Java 11 bytecode. Kotlin plugins need Kotlin 2.1 or
newer (the SDK is built with 2.2).

Kotlin or Java: a Kotlin plugin implements `NetworkSource` (suspending calls), a Java one
`BlockingNetworkSource` (plain calls, served through `NetworkSources.blocking`). Both are
described in the [guide](docs/plugin-guide.md).

## Building
On its own, with JDK 17 or newer:

    ./gradlew :contract:testDebugUnitTest :sample:assembleWholeDebug :sample:assembleClipDebug
    ./gradlew :contract:publishToMavenLocal   # VERSION=0.3.0 for a numbered local copy

Inside an Axtra MP checkout it is the `network/` submodule, built as `:network:contract` and
`:network:sample` with the app.

## Releasing
Tag a commit (`0.3.0`) and push the tag: JitPack builds `:contract` from it (`jitpack.yml`) on
the first request for that version. Before tagging, set `NetworkSdk.VERSION_NAME` to the tag and
`VERSION_CODE` to it as a number, major × 100 + minor × 10 + patch (0.1.1 is 11, 1.2.3 is 123), in
the SDK's manifest too; `SdkVersionTest` fails until all three agree. Minor and patch stay below
10. Mark each addition to the contract with the code it came in, in its KDoc and in the guide's
table.

## Licence
Apache License 2.0 (see `LICENSE`). A plugin may use the SDK under any licence of its own,
closed or open.
