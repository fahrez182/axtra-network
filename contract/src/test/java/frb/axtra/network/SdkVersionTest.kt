package frb.axtra.network

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SdkVersionTest {

    /** The number every APK carries is the one this SDK speaks: bumping one bumps the other. */
    @Test
    fun manifestCarriesTheProtocol() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val key = Regex.escape(NetworkSources.SDK)
        val value = Regex("android:name=\"$key\"\\s+android:value=\"(\\d+)\"").find(manifest)?.groupValues?.get(1)
        assertEquals(NetworkWire.PROTOCOL.toString(), value)
    }

    @Test
    fun theSdkMarkWinsOverAHandWrittenProtocol() {
        assertEquals(2, NetworkSources.protocolOf(sdk = 2, declared = 1))
        assertEquals(1, NetworkSources.protocolOf(sdk = 0, declared = 1))
        assertEquals(0, NetworkSources.protocolOf(sdk = 0, declared = 0))
    }
}
