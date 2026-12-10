package frb.axtra.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** major × 100 + minor × 10 + patch, so the code can be read off the name and never falls. */
    @Test
    fun theCodeIsTheName() {
        val (major, minor, patch) = NetworkSdk.VERSION_NAME.split('.').map(String::toInt)
        assertTrue("minor and patch stay single digits", minor in 0..9 && patch in 0..9)
        assertEquals(major * 100 + minor * 10 + patch, NetworkSdk.VERSION_CODE)
    }
}
