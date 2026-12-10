package frb.axtra.network

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SdkVersionTest {

    private val manifest = File("src/main/AndroidManifest.xml").readText()

    private fun meta(key: String) =
        Regex("android:name=\"${Regex.escape(key)}\"\\s+android:value=\"(\\d+)\"").find(manifest)?.groupValues?.get(1)

    /** The version code every APK carries is the one this SDK has: bumping one bumps the other. */
    @Test
    fun manifestCarriesTheVersionCode() {
        assertEquals(NetworkSdk.VERSION_CODE.toString(), meta(NetworkSources.VERSION_CODE))
    }

    @Test
    fun manifestCarriesTheVersionName() {
        val name = Regex("android:name=\"${Regex.escape(NetworkSources.VERSION_NAME)}\"\\s+android:value=\"([^\"]+)\"").find(manifest)?.groupValues?.get(1)
        assertEquals(NetworkSdk.VERSION_NAME, name)
    }

    /** Apps built with SDK 1.0.0 list only plugins marked "sdk"; the mark stays, at 1. */
    @Test
    fun theOldMarkStaysAtOne() {
        assertEquals("1", meta(NetworkSources.SDK))
    }

    @Test
    fun theNewestMarkWins() {
        assertEquals(2, NetworkSources.versionCodeOf(versionCode = 2, sdk = 1, declared = 0))
        assertEquals(1, NetworkSources.versionCodeOf(versionCode = 0, sdk = 1, declared = 0))
        assertEquals(1, NetworkSources.versionCodeOf(versionCode = 0, sdk = 0, declared = 1))
        assertEquals(0, NetworkSources.versionCodeOf(versionCode = 0, sdk = 0, declared = 0))
    }
}
