package frb.axtra.network

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * A plugin's view of the apps it can serve: those declaring an activity for
 * [NetworkSources.ACTION_HOST], found by that role and not by a package name, and whether one of
 * them speaks this SDK's protocol. Read from their manifests (the SDK's own meta-data), so nothing
 * in them runs.
 *
 * Android cannot refuse to install a plugin for the version of another app, so a plugin tells its
 * listener instead, on its own screens: "Update the app to use this plugin".
 */
object NetworkHost {

    /** An app hosting plugins, and the protocol it speaks. */
    data class Host(val packageName: String, val label: String, val protocol: Int)

    enum class Status {
        /** A host on the phone speaks this plugin's protocol. */
        READY,

        /** No host on the phone. */
        MISSING,

        /** Hosts are there, all older than this plugin's protocol: they list it and never call it. */
        TOO_OLD,
    }

    @JvmStatic
    fun status(context: Context): Status {
        val hosts = hosts(context)
        return when {
            hosts.isEmpty() -> Status.MISSING
            hosts.any { it.protocol >= NetworkWire.PROTOCOL } -> Status.READY
            else -> Status.TOO_OLD
        }
    }

    @JvmStatic
    fun hosts(context: Context): List<Host> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(NetworkSources.ACTION_HOST), 0)
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { app ->
                val meta = runCatching { pm.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData }.getOrNull()
                // A host from before the SDK marked itself speaks the first protocol.
                Host(app.packageName, app.loadLabel(pm).toString(), meta?.getInt(NetworkSources.SDK, 0)?.takeIf { it > 0 } ?: 1)
            }
    }

    /** Where to send the listener: a host that can use this plugin, else any; null when none is there. */
    @JvmStatic
    fun preferred(context: Context): Host? =
        hosts(context).let { all -> all.firstOrNull { it.protocol >= NetworkWire.PROTOCOL } ?: all.firstOrNull() }

    /** Opens [host], for instance to approve the plugin there. */
    @JvmStatic
    fun openIntent(host: Host): Intent =
        Intent(NetworkSources.ACTION_HOST).setPackage(host.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
