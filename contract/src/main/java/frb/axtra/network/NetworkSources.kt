package frb.axtra.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/** Whether the listener let a plugin work, as it stands now. */
enum class NetApproval {
    /** Approved, and still signed by the publisher that was approved (or one it rotated to). */
    APPROVED,

    /** Installed, never approved. */
    NEW,

    /** Approved once, but now signed by someone else: replaced, so asked about again. */
    SIGNER_CHANGED,

    /**
     * Needs a newer app than this one (its `minVersionCode` is past this app's SDK version code):
     * never called, and not approvable until the app is updated. An approval it had stays kept,
     * so it works again once the app catches up.
     */
    NEEDS_NEWER_APP,
}

/**
 * An installed plugin as the listener judges it.
 *
 * @param signer SHA-256 of its signing certificate, hex: what an approval is bound to.
 * @param approvedSigner the one approved before, when [approval] is [NetApproval.SIGNER_CHANGED].
 * @param libraryAccess how far it may into the Library and playlists ([AxtraLibrary]); song
 *   titles are named to it for Finds from [LibraryAccess.READ] on. [LibraryAccess.NONE] until
 *   the listener chooses.
 */
data class NetPlugin(
    val info: NetSourceInfo,
    val version: String?,
    val signer: String,
    val approval: NetApproval,
    val approvedSigner: String?,
    val libraryAccess: LibraryAccess,
)

/**
 * The network sources on this phone: plugin APKs that answer `frb.axtra.network.action.SOURCE`.
 *
 * Plugins come from anyone, signed by anyone. One works only once the listener approves it, and
 * the approval holds for the package and its signing certificate together: a package of the same
 * name from another publisher is asked about again. Android itself refuses an update signed by
 * another key, so the certificate changes only through an uninstall or a key rotation, which
 * [PackageManager.hasSigningCertificate] accepts.
 *
 * Read from the plugins' manifests, without starting them, and read again whenever a package is
 * added, replaced, changed or removed.
 */
class NetworkSources(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _plugins = MutableStateFlow<List<NetPlugin>>(emptyList())

    /** Every plugin found, approved or not: what the Network tab lists. */
    val plugins: StateFlow<List<NetPlugin>> = _plugins.asStateFlow()

    private val _installed = MutableStateFlow<List<NetworkSourceClient>>(emptyList())

    /**
     * The approved sources, one per scheme: the only ones the app calls. Of plugins approved for
     * one scheme, the one [prefer]red plays its songs; the others wait their turn ([turnsFor]).
     */
    val installed: StateFlow<List<NetworkSourceClient>> = _installed.asStateFlow()

    init {
        refresh()
        val changed = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            // Disabled or enabled in Settings: the package stays, its provider comes and goes.
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        // System broadcasts reach a non-exported receiver; nothing else needs to.
        if (Build.VERSION.SDK_INT >= 33) appContext.registerReceiver(changed, filter, Context.RECEIVER_NOT_EXPORTED)
        else appContext.registerReceiver(changed, filter)
    }

    /** The approved source whose songs carry [uri]'s scheme. */
    fun forUri(uri: String): NetworkSourceClient? {
        val scheme = NetUris.schemeOf(uri) ?: return null
        return _installed.value.firstOrNull { it.info.scheme == scheme }
    }

    fun byId(id: String): NetworkSourceClient? = _installed.value.firstOrNull { it.info.id == id }

    /** The plugin, approved or not, whose songs carry [uri]'s scheme: to name it when it is off. */
    fun pluginFor(uri: String): NetPlugin? {
        val scheme = NetUris.schemeOf(uri) ?: return null
        return _plugins.value.firstOrNull { it.info.scheme == scheme && it.approval == NetApproval.APPROVED }
            ?: _plugins.value.firstOrNull { it.info.scheme == scheme }
    }

    /** What the listener lets [packageName] see and change of the Library, as approved now. */
    fun libraryAccess(packageName: String): LibraryAccess =
        _plugins.value.firstOrNull { it.info.packageName == packageName && it.approval == NetApproval.APPROVED }?.libraryAccess ?: LibraryAccess.NONE

    /** Whether titles of songs on the phone may be sent to [info]'s plugin. */
    fun sharesLocalTitles(info: NetSourceInfo) = libraryAccess(info.packageName) != LibraryAccess.NONE

    /**
     * Lets [plugin] work, bound to the certificate it is signed with now. Approval is a gate only:
     * another approved plugin of the same scheme keeps its approval and its turn; this one plays
     * that scheme's songs once [prefer]red, or when it is the only one approved.
     */
    fun approve(plugin: NetPlugin, libraryAccess: LibraryAccess) {
        if (plugin.approval == NetApproval.NEEDS_NEWER_APP) return
        val edit = prefs.edit()
        // The one already playing this scheme keeps playing: a new plugin never takes over by itself.
        val playing = _installed.value.firstOrNull { it.info.scheme == plugin.info.scheme && it.info.packageName != plugin.info.packageName }
        if (playing != null && prefs.getString(PREFERRED + plugin.info.scheme, null) == null) {
            edit.putString(PREFERRED + plugin.info.scheme, playing.info.packageName)
        }
        edit.putString(SIGNER + plugin.info.packageName, plugin.signer)
            .putString(LIBRARY + plugin.info.packageName, libraryAccess.name)
            .remove(TITLES + plugin.info.packageName)
            .apply()
        refresh()
    }

    /**
     * Gives [packageName] its scheme's turn: its songs, kept ones too, play through it from now on.
     * The others of that scheme stay approved.
     */
    fun prefer(packageName: String) {
        val scheme = _plugins.value.firstOrNull { it.info.packageName == packageName }?.info?.scheme ?: return
        prefs.edit().putString(PREFERRED + scheme, packageName).apply()
        refresh()
    }

    /** The approved plugins of [scheme], the one whose turn it is first. */
    fun turnsFor(scheme: String): List<NetPlugin> {
        val preferred = prefs.getString(PREFERRED + scheme, null)
        return _plugins.value.filter { it.info.scheme == scheme && it.approval == NetApproval.APPROVED }
            .sortedByDescending { it.info.packageName == preferred }
    }

    /** Stops [packageName] working until approved again. */
    fun revoke(packageName: String) {
        prefs.edit().remove(SIGNER + packageName).remove(TITLES + packageName).remove(LIBRARY + packageName).apply()
        refresh()
    }

    /**
     * Where [plugin]'s own screens start, approved or not: the activity it offers for
     * [ACTION_SETTINGS] (one a plugin without a launcher icon can still have), else its launcher.
     * Null when it has neither: then only its app info is there to open.
     */
    fun openIntent(plugin: NetPlugin): Intent? {
        val pm = appContext.packageManager
        val pkg = plugin.info.packageName
        val own = Intent(ACTION_SETTINGS).setPackage(pkg)
        val intent = if (pm.resolveActivity(own, 0) != null) own else pm.getLaunchIntentForPackage(pkg) ?: return null
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Android's own page for [plugin]: storage, permissions, uninstall. */
    fun infoIntent(plugin: NetPlugin): Intent =
        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", plugin.info.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Android's uninstall prompt for [plugin]; the host needs `REQUEST_DELETE_PACKAGES` for it
     * (the installer refuses callers targeting API 28+ without it).
     */
    fun uninstallIntent(plugin: NetPlugin): Intent =
        Intent(Intent.ACTION_DELETE, android.net.Uri.fromParts("package", plugin.info.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun setLibraryAccess(packageName: String, access: LibraryAccess) {
        prefs.edit().putString(LIBRARY + packageName, access.name).remove(TITLES + packageName).apply()
        refresh()
    }

    private fun refresh() {
        val pm = appContext.packageManager
        val found = pm.queryIntentContentProviders(Intent(ACTION), PackageManager.GET_META_DATA)
            .mapNotNull { it.providerInfo?.let { p -> read(pm, p) } }
            .distinctBy { it.packageName }
            .mapNotNull { judge(pm, it) }
        _plugins.value = found
        _installed.value = found.filter { it.approval == NetApproval.APPROVED }
            .sortedByDescending { prefs.getString(PREFERRED + it.info.scheme, null) == it.info.packageName }
            .distinctBy { it.info.scheme }
            .map { p -> _installed.value.firstOrNull { it.info == p.info } ?: NetworkSourceClient(appContext, p.info) }
    }

    private fun judge(pm: PackageManager, info: NetSourceInfo): NetPlugin? {
        val pkg = info.packageName
        val signer = signerOf(pm, pkg) ?: return null
        val approved = prefs.getString(SIGNER + pkg, null)
        val approval = when {
            info.minSdkVersionCode > NetworkSdk.VERSION_CODE -> NetApproval.NEEDS_NEWER_APP
            approved == null -> NetApproval.NEW
            approved == signer -> NetApproval.APPROVED
            // A rotated key keeps the old one in its history: still the publisher approved.
            pm.hasSigningCertificate(pkg, approved.hexBytes(), PackageManager.CERT_INPUT_SHA256) -> NetApproval.APPROVED
            else -> NetApproval.SIGNER_CHANGED
        }
        val version = runCatching { pm.getPackageInfo(pkg, 0).versionName }.getOrNull()
        return NetPlugin(
            info = info,
            version = version,
            signer = signer,
            approval = approval,
            approvedSigner = approved.takeIf { approval == NetApproval.SIGNER_CHANGED },
            libraryAccess = accessOf(pkg),
        )
    }

    // Before 0.2.0 the one choice was sending titles: on, it reads as READ, which includes it.
    private fun accessOf(pkg: String): LibraryAccess =
        prefs.getString(LIBRARY + pkg, null)?.let { runCatching { LibraryAccess.valueOf(it) }.getOrNull() }
            ?: if (prefs.getBoolean(TITLES + pkg, false)) LibraryAccess.READ else LibraryAccess.NONE

    private fun signerOf(pm: PackageManager, pkg: String): String? = runCatching {
        val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return null
        // With rotation the history ends at the key that signs now; several signers have no history.
        val cert = if (info.hasMultipleSigners()) info.apkContentsSigners.minByOrNull { it.toCharsString() }
        else info.signingCertificateHistory.lastOrNull()
        cert?.let { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHex() }
    }.getOrNull()

    private fun read(pm: PackageManager, p: ProviderInfo): NetSourceInfo? {
        val meta = p.metaData ?: return null
        val app = p.applicationInfo?.metaData
            ?: runCatching { pm.getApplicationInfo(p.packageName, PackageManager.GET_META_DATA).metaData }.getOrNull()
        val versionCode = app?.getInt(VERSION_CODE, 0) ?: 0
        if (versionCode < 1) {
            Log.w(TAG, "${p.packageName} names no SDK version; left out")
            return null
        }
        val id = meta.getString("$META.id") ?: return null
        val scheme = meta.getString("$META.scheme")?.takeIf { SCHEME.matches(it) && it !in RESERVED } ?: run {
            Log.w(TAG, "${p.packageName} names no usable scheme; left out")
            return null
        }
        val authority = p.authority?.substringBefore(';') ?: return null
        return NetSourceInfo(
            id = id,
            label = p.loadLabel(pm).toString().take(60),
            scheme = scheme,
            kinds = meta.getString("$META.kinds").orEmpty().split(',')
                .mapNotNull { k -> runCatching { NetKind.valueOf(k.trim()) }.getOrNull() },
            // A template is filled with an id and opened: only web addresses are kept.
            artwork = meta.getString("$META.artwork")?.takeIf { Web.picture(it.replace("{id}", "x")) != null },
            web = WEB.mapNotNull { w -> meta.getString("$META.web.$w")?.takeIf { Web.picture(it.replace("{id}", "x")) != null }?.let { w to it } }.toMap(),
            packageName = p.packageName,
            authority = authority,
            sdkVersionCode = versionCode,
            sdkVersionName = app?.getString(VERSION_NAME)?.take(20) .orEmpty(),
            minSdkVersionCode = meta.getInt(MIN_VERSION_CODE, 1).coerceAtLeast(1),
            // An unknown word reads as whole songs: the app then asks for a stream, as before.
            audio = meta.getString("$META.audio")?.let { a -> NetAudio.entries.firstOrNull { it.name.equals(a.trim(), true) } } ?: NetAudio.FULL,
        )
    }

    companion object {
        const val ACTION = "frb.axtra.network.action.SOURCE"

        /** An activity a plugin may offer for its own screens (sign-in, server address, settings). */
        const val ACTION_SETTINGS = "frb.axtra.network.action.SETTINGS"

        /** An activity of every app hosting plugins: how a plugin finds one, and opens it. */
        const val ACTION_HOST = "frb.axtra.network.action.HOST"
        private const val META = "frb.axtra.network"

        /** A source written with blocking calls (from Java, say), served as a [NetworkSource]. */
        @JvmStatic
        fun blocking(source: BlockingNetworkSource): NetworkSource = BlockingAdapter(source)

        /** Application meta-data the SDK's own manifest puts in every APK built with it: [NetworkSdk.VERSION_CODE]. */
        const val VERSION_CODE = "$META.versionCode"

        /** Beside it: [NetworkSdk.VERSION_NAME], to show people. */
        const val VERSION_NAME = "$META.versionName"

        /** Provider meta-data a plugin may add: the SDK version code it needs of the app. */
        const val MIN_VERSION_CODE = "$META.minVersionCode"

        private val WEB = listOf("playlist", "album", "artist", "song")
        private const val PREFS = "network_plugins"
        private const val SIGNER = "signer."
        private const val TITLES = "titles."
        private const val LIBRARY = "library."
        /** The package whose turn it is for a scheme ([prefer]). */
        private const val PREFERRED = "preferred."
        private val SCHEME = Regex("[a-z][a-z0-9+.-]{1,31}")

        // Schemes the app reads as its own: a plugin claiming one would take over local songs or links.
        private val RESERVED = setOf("content", "file", "http", "https", "android.resource", "data", "javascript", "intent")
        private const val TAG = "NetworkSources"

        private fun ByteArray.toHex() = joinToString("") { "%02X".format(it) }
        private fun String.hexBytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        /** `AB:CD:…:EF`, short enough to compare by eye. */
        fun shortSigner(hex: String) = hex.take(4).chunked(2).joinToString(":") + "…" + hex.takeLast(2)
    }
}
