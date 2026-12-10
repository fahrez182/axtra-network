package frb.axtra.network

import kotlinx.coroutines.asContextElement
import kotlin.coroutines.CoroutineContext

/**
 * This SDK's version, as an app and a plugin built with it name it to each other.
 *
 * [VERSION_CODE] rises with every release that adds to the contract, and each addition is marked
 * with the version code it came in. Neither side has to keep up: an app reads plugins of every
 * older version code, and a plugin of a newer one works in an older app without what is new.
 * Only a plugin that cannot work without something new says so, in `minVersionCode`.
 */
object NetworkSdk {
    /** Written into every APK built with this SDK (its manifest); SdkVersionTest keeps the two equal. */
    const val VERSION_CODE = 2

    /** For people: the release this is. */
    const val VERSION_NAME = "0.1.0"
}

/**
 * The app making the call a plugin is answering. Read inside a call, from [NetworkSource] or
 * [BlockingNetworkSource] alike, to answer an older app as it can read (a file rather than HLS to
 * one older than 2, say).
 */
object NetworkCaller {

    internal val current = ThreadLocal<Int>()

    /** The caller's SDK version code; 1 for an app from before apps named theirs. */
    @JvmStatic
    fun versionCode(): Int = current.get() ?: 1

    /** Carries [code] into a call, across any dispatcher the plugin moves to. */
    internal fun context(code: Int): CoroutineContext = current.asContextElement(code)
}
