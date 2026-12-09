# Applied to every APK built with the SDK, the app's and each plugin's, so a maker writes no rule.
#
# The app and a plugin are shrunk apart, by different builds: whatever crosses between them must
# keep the name the other side expects. Components the manifest names (the provider, the SETTINGS
# activity) are kept by AAPT's own rules; strings (actions, meta-data, wire keys) are not touched.

# Search kinds and list kinds travel as their enum names (NetKind.valueOf on the other side).
-keep enum frb.axtra.network.NetKind { *; }
-keep enum frb.axtra.network.NetList$Kind { *; }

# The provider answers through ContentProvider.call; the SDK's base class and the source contract
# keep their names so a plugin's stack trace, reported to its maker, still reads.
-keepnames class frb.axtra.network.NetworkSourceProvider
-keepnames interface frb.axtra.network.NetworkSource
