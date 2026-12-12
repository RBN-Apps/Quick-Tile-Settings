package com.rbn.qtsettings

import android.net.wifi.WifiManager
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.feature.privileged.domain.ACCESS_PROBE
import com.rbn.qtsettings.feature.privileged.domain.ACCESS_PROBE_GRANTED
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleResult
import com.rbn.qtsettings.platform.wifiscan.AndroidScanThrottleGateway
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in real privilege lane; ordinary CI never grants root or changes scan throttling. Gradle runs
 * exclude this class through the default `notClass` runner argument; run it with `am instrument`.
 */
class ScanThrottleDeviceInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val runner get() = (context.applicationContext as QuickTileSettingsApplication).container.privilegedRunner

    @Test fun concurrentShizukuClientsKeepTheirOwnResults() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("wifiScanMethod") == "Shizuku")
        val shared = runner
        val wifi = AndroidScanThrottleGateway(shared, null)
        val expected = ScanThrottleResult.Success(context.getSystemService(WifiManager::class.java).isScanThrottleEnabled)
        // A second feature can be unsupported without invalidating the first feature's connection.
        // Exercise both initial acquisition and subsequent reuse without touching any setting.
        withTimeout(45_000) {
            repeat(3) {
                val read = async { wifi.read(PrivilegedMethod.Shizuku) }
                val setup = async { shared.run(PrivilegedMethod.Shizuku, ACCESS_PROBE, 0) }
                val other = async { shared.run(PrivilegedMethod.Shizuku, "unknown_test_feature", 0) }
                assertEquals(PrivilegedResult.Failure(PrivilegedFailure.Unsupported), other.await())
                assertEquals(PrivilegedResult.Success(ACCESS_PROBE_GRANTED), setup.await())
                assertEquals(expected, read.await())
            }
        }
    }

    @Test fun privilegedWriteChangesAndroidState_andRestoresOriginalValue() = runBlocking {
        val argument = InstrumentationRegistry.getArguments().getString("wifiScanMethod")
        check(argument == "Shizuku" || argument == "Root") {
            "Run on a prepared device with -e wifiScanMethod Shizuku or Root"
        }
        val method = PrivilegedMethod.valueOf(checkNotNull(argument))
        val wifi = context.getSystemService(WifiManager::class.java)
        val original = wifi.isScanThrottleEnabled
        val gateway = AndroidScanThrottleGateway(runner, null)
        // No write has been attempted yet. A setup failure must not be hidden by failed cleanup.
        val access = gateway.read(method)
        assertEquals("Actual privilege path must read Android's current state",
            ScanThrottleResult.Success(original), access)
        try {
            val result = gateway.write(method, !original)
            assertEquals(ScanThrottleResult.Success(!original), result)
            assertEquals(!original, wifi.isScanThrottleEnabled)
        } finally {
            assertEquals("Restore the original system setting", ScanThrottleResult.Success(original),
                gateway.write(method, original))
            assertEquals(original, wifi.isScanThrottleEnabled)
        }
    }
}
