package com.rbn.qtsettings.platform.wireless

import com.rbn.qtsettings.platform.privileged.PrivilegedServer
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.*
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

/** Exercise the same transaction as the root helper and Shizuku service without starting cmd. */
internal fun runWirelessSettings(request: Int, readState: () -> Int, writeState: (Int, Int) -> Unit): Int =
    transact(request, object : SettingsAccess {
        override fun read() = readState()
        override fun write(state: Int, changed: Int) = writeState(state, changed)
    })

class WirelessDebuggingOperationTest {
    @Test fun changeReadsBeforeAndAfterAndSameValueOnlyReadsOnce() {
        var state = DEVELOPER
        var reads = 0
        fun enable() = runWirelessSettings(selection(WIRELESS, true, false, false), { reads++; state }) { value, mask ->
            state = (state and mask.inv()) or (value and mask)
        }
        val result = enable()
        assertEquals(DEVELOPER, before(result))
        assertEquals(DEVELOPER or WIRELESS, after(result))
        assertEquals(2, reads)
        assertEquals(state, after(enable()))
        assertEquals(3, reads)
    }

    @Test fun partialWriteIsRolledBackWhetherItThrowsOrFailsVerification() {
        for (throws in listOf(false, true)) {
            var state = DEVELOPER
            val result = runWirelessSettings(selection(USB or WIRELESS, true, false, false), { state }) { value, mask ->
                if (value and WIRELESS != 0) {
                    state = state or WIRELESS
                    if (throws) throw IOException("USB write failed")
                } else {
                    assertEquals(WIRELESS, mask)
                    state = state and mask.inv()
                }
            }
            assertEquals(PrivilegedServer.NOT_APPLIED, result)
            assertEquals(DEVELOPER, state)
        }
    }

    @Test fun restoreLeavesExternallyChangedSettingsAlone() {
        val current = DEVELOPER or WIRELESS
        var state = current
        val result = runWirelessSettings(restoration(USB or WIRELESS, DEVELOPER, STATE_BITS, false), { state }) { _, mask ->
            assertEquals(WIRELESS, mask)
            state = state and mask.inv()
        }
        assertEquals(current, before(result))
        assertEquals(DEVELOPER, after(result))
    }
}
