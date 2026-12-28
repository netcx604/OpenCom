package cx.ring.senior

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorCallLogTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SeniorCallLog.clear(context)
    }

    @Test
    fun keepsNewestFirstAndSeparatesAccounts() {
        SeniorCallLog.add(context, SeniorCallRecord("a", "id1", "uri1", "Oma", SeniorCallLog.KIND_MISSED, 100L))
        SeniorCallLog.add(context, SeniorCallRecord("a", "id2", "uri2", "Enkel", SeniorCallLog.KIND_OUTGOING, 200L))
        SeniorCallLog.add(context, SeniorCallRecord("b", "id3", "uri3", "Fremd", SeniorCallLog.KIND_INCOMING, 300L))

        val accountA = SeniorCallLog.list(context, "a")
        assertEquals(listOf("Enkel", "Oma"), accountA.map { it.name })
        assertEquals(listOf(SeniorCallLog.KIND_OUTGOING, SeniorCallLog.KIND_MISSED), accountA.map { it.kind })
        assertEquals(listOf("Fremd"), SeniorCallLog.list(context, "b").map { it.name })
    }

    @Test
    fun clearRemovesOnlyRequestedAccount() {
        SeniorCallLog.add(context, SeniorCallRecord("a", "id1", null, "Oma", SeniorCallLog.KIND_INCOMING, 100L))
        SeniorCallLog.add(context, SeniorCallRecord("b", "id2", null, "Enkel", SeniorCallLog.KIND_MISSED, 200L))

        SeniorCallLog.clear(context, "a")

        assertEquals(0, SeniorCallLog.list(context, "a").size)
        assertEquals(1, SeniorCallLog.list(context, "b").size)
    }
}
