package frb.axeron.network

import android.net.Uri

/**
 * Which addresses from a plugin the app will open. A plugin could otherwise point the player, the
 * share clip or the cover loader at the phone's own files (`file:`, `content:`).
 */
object Web {

    /** A picture: https only. */
    fun picture(url: String?): String? = url?.takeIf { Uri.parse(it).let { u -> u.scheme == "https" && !u.host.isNullOrEmpty() } }

    /**
     * Media: https anywhere, plain http only to a server on the home network (a music server a
     * plugin reaches on the LAN rarely has a certificate).
     */
    fun media(url: String?): String? {
        val u = url?.let(Uri::parse) ?: return null
        val host = u.host?.lowercase() ?: return null
        return when (u.scheme) {
            "https" -> url
            "http" -> url.takeIf { isLocal(host) }
            else -> null
        }
    }

    private fun isLocal(host: String): Boolean {
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        val p = host.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 } ?: return false
        return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168)
    }
}
