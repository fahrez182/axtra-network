# Axtra network SDK

The contract between Axtra MP and network source plugins: separate APKs, by any publisher, that
let the player search a service and play its songs.

- `contract/`: the types (`NetworkSource`, `NetTrack`, …), the wire format, the plugin's
  `NetworkSourceProvider` and the app's `NetworkSources` / `NetworkSourceClient`.
- `sample/`: a plugin with fixed songs and no service, which also misbehaves on purpose for the
  host's tests.
- `docs/plugin-guide.md`: how to write a plugin.

## How a plugin is found and trusted
A plugin declares an exported `ContentProvider` (a subclass of `NetworkSourceProvider`) with the
action `frb.axtra.network.action.SOURCE` and meta-data `frb.axtra.network.{id,scheme,kinds,artwork,web.*}` (the SDK adds `frb.axtra.network.sdk` itself).
The app lists every such provider, but calls one only after the listener approves it; the
approval is bound to the package and the SHA-256 of its signing certificate. A plugin signed by
another key later is asked about again.

Data crosses as JSON through `ContentProvider.call()`: no plugin code runs in the app. Every
reply is checked (scheme, size, https-only addresses, time limits) before the app uses it.

## Responsibility
Axtra MP does not make, review or vouch for plugins. A plugin's publisher answers for the service
it reaches and that service's terms.

## Building
For now this repository builds inside an Axtra MP checkout (as its `network/` submodule), which
supplies the Gradle setup and version catalog.

## Licence
Apache License 2.0 (see `LICENSE`). A plugin may use the SDK under any licence of its own,
closed or open.
