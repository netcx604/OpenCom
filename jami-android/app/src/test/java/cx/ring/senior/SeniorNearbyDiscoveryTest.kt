package cx.ring.senior

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorNearbyDiscoveryTest {
    private val id = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun idFitsInto20ByteAdvertisementAndRoundTrips() {
        val bytes = SeniorNearbyDiscovery.idToBytes(id)!!
        assertEquals(20, bytes.size)
        assertEquals(id, SeniorNearbyDiscovery.bytesToId(bytes))
        assertNull(SeniorNearbyDiscovery.idToBytes("not-an-id"))
        assertNull(SeniorNearbyDiscovery.bytesToId(ByteArray(19)))
    }

    @Test
    fun nameTruncationDoesNotSplitUtf8Characters() {
        val bytes = SeniorNearbyDiscovery.truncateUtf8("Oma Inge Müller", 11)
        assertEquals("Oma Inge M", String(bytes, Charsets.UTF_8))
        val shortName = SeniorNearbyDiscovery.truncateUtf8("Oma", 27)
        assertEquals("Oma", String(shortName, Charsets.UTF_8))
    }
}
