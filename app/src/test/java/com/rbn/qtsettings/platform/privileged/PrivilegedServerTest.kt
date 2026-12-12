package com.rbn.qtsettings.platform.privileged

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

/** The root helper's request loop. Its operations need Android and are checked on a device. */
class PrivilegedServerTest {
    @Test fun everyLineGetsOneAnswer_andMalformedRequestsRunNothing() {
        val requests = listOf(
            "", "only_operation", "unknown_tile 1 2", "unknown_tile x", "unknown_tile  1", "unknown_tile 1 ", "unknown_tile 1",
        )
        val output = ByteArrayOutputStream()
        PrivilegedServer.serve(requests.joinToString("\n", postfix = "\n").byteInputStream(), PrintStream(output, true))
        // Literal wire values deliberately do not reuse the implementation's constants.
        assertEquals(List(6) { "QT_PRIVILEGED=-3" } + "QT_PRIVILEGED=-1", output.toString().trim().lines())
    }
}
