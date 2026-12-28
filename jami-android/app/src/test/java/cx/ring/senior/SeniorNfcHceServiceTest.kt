package cx.ring.senior

import android.app.Application
import android.content.Context
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SeniorNfcHceServiceTest {
    private val contactId = "0123456789abcdef0123456789abcdef01234567"

    private fun hex(value: String): ByteArray =
        value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun readBinary(offset: Int, length: Int): ByteArray =
        byteArrayOf(0x00, 0xB0.toByte(), ((offset shr 8) and 0xFF).toByte(), (offset and 0xFF).toByte(), length.toByte())

    @Test
    fun exposesNdefType4TagWithContactRecord() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences(SeniorNfcHceService.PREFS_NFC_CONTACT, Context.MODE_PRIVATE)
            .edit()
            .putString(SeniorNfcHceService.KEY_ACCOUNT_ID, contactId)
            .putString(SeniorNfcHceService.KEY_NAME, "Oma Inge")
            .commit()

        val service = Robolectric.buildService(SeniorNfcHceService::class.java).create().get()

        // Select NDEF Tag Application (D2760000850101)
        assertArrayEquals(hex("9000"), service.processCommandApdu(hex("00A4040007D2760000850101"), null))
        // Select CC file E103 and read it
        assertArrayEquals(hex("9000"), service.processCommandApdu(hex("00A4000C02E103"), null))
        val cc = service.processCommandApdu(readBinary(0, 0x0F), null)
        assertEquals(17, cc.size)
        assertArrayEquals(hex("9000"), cc.copyOfRange(15, 17))
        assertArrayEquals(
            hex("000F2000FF00FF0406E104040000FF"),
            cc.copyOfRange(0, 15)
        )

        // Select NDEF file E104 and read length + payload
        assertArrayEquals(hex("9000"), service.processCommandApdu(hex("00A4000C02E104"), null))
        val lenBytes = service.processCommandApdu(readBinary(0, 2), null)
        assertArrayEquals(hex("9000"), lenBytes.copyOfRange(2, 4))
        val ndefLength = ((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)
        assertTrue(ndefLength in 1..1000)
        val payload = ByteArray(ndefLength)
        var offset = 0
        while (offset < ndefLength) {
            val part = service.processCommandApdu(readBinary(2 + offset, 0xFF), null)
            assertArrayEquals(hex("9000"), part.copyOfRange(part.size - 2, part.size))
            val data = part.copyOfRange(0, part.size - 2)
            System.arraycopy(data, 0, payload, offset, data.size)
            offset += data.size
        }

        val message = NdefMessage(payload)
        assertEquals(1, message.records.size)
        val record = message.records[0]
        assertEquals(NdefRecord.TNF_EXTERNAL_TYPE, record.tnf)
        assertEquals("opencom.app:contact", String(record.type, Charsets.US_ASCII))
        assertEquals("$contactId\nOma Inge", String(record.payload, Charsets.UTF_8))
    }

    @Test
    fun emptyPayloadWhenNoAccountStored() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences(SeniorNfcHceService.PREFS_NFC_CONTACT, Context.MODE_PRIVATE).edit().clear().commit()
        val service = Robolectric.buildService(SeniorNfcHceService::class.java).create().get()
        assertArrayEquals(hex("9000"), service.processCommandApdu(hex("00A4040007D2760000850101"), null))
        assertArrayEquals(hex("9000"), service.processCommandApdu(hex("00A4000C02E104"), null))
        val lenBytes = service.processCommandApdu(readBinary(0, 2), null)
        assertArrayEquals(hex("00009000"), lenBytes)
    }
}
