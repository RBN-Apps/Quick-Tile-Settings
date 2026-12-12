package com.rbn.qtsettings.feature.wifiscan

import android.net.wifi.WifiManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleResult
import com.rbn.qtsettings.platform.wifiscan.AndroidScanThrottleGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWifiManager

/** Adapter contract only; the runner is substituted, so this does not prove Root/Shizuku access. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AndroidScanThrottleGatewayTest {
    private class Runner : PrivilegedRunner {
        var result: PrivilegedResult = PrivilegedResult.Success(1)
        val requests = mutableListOf<Triple<PrivilegedMethod, String, Int>>()
        override suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult {
            requests += Triple(method, operation, argument)
            return result
        }
    }

    private val wifi get() = RuntimeEnvironment.getApplication().getSystemService(WifiManager::class.java)

    /** Robolectric does not model this setting; stands in for what Android answers any app. */
    @Implements(WifiManager::class)
    class LiveScanThrottle : ShadowWifiManager() {
        @Implementation fun isScanThrottleEnabled() = enabled
        companion object { var enabled = false }
    }

    @Test @Config(shadows = [LiveScanThrottle::class])
    fun peekReadsAndroidsLiveValue_withoutAcquiringPrivileges() = runBlocking {
        val runner = Runner()
        val gateway = AndroidScanThrottleGateway(runner, wifi)
        for (enabled in listOf(true, false)) {
            LiveScanThrottle.enabled = enabled
            assertEquals(enabled, gateway.peek())
        }
        assertNull("Without the system service only a privileged read can tell",
            AndroidScanThrottleGateway(runner, null).peek())
        assertTrue(runner.requests.isEmpty())
    }

    @Test fun readsAndWritesUseTheChosenIdentity_andTheScanThrottleProtocol() = runBlocking {
        for (method in PrivilegedMethod.entries) {
            val runner = Runner()
            val gateway = AndroidScanThrottleGateway(runner, wifi)
            assertTrue(gateway.supported)
            assertEquals(ScanThrottleResult.Success(true), gateway.read(method))
            runner.result = PrivilegedResult.Success(0)
            assertEquals(ScanThrottleResult.Success(false), gateway.write(method, false))
            runner.result = PrivilegedResult.Success(1)
            assertEquals(ScanThrottleResult.Success(true), gateway.write(method, true))
            // Literal wire values deliberately do not reuse the implementation's constants.
            assertEquals(listOf(Triple(method, "wifi_scan_throttle", -1),
                Triple(method, "wifi_scan_throttle", 0), Triple(method, "wifi_scan_throttle", 1)), runner.requests)
        }
    }

    @Test fun invalidAnswersNeverBecomeAConfirmedState() = runBlocking {
        val runner = Runner()
        val gateway = AndroidScanThrottleGateway(runner, wifi)
        for (value in listOf(-1, 2)) {
            runner.result = PrivilegedResult.Success(value)
            assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.ConnectionFailed),
                gateway.read(PrivilegedMethod.Root))
        }
    }

    @Test fun runnerFailuresReachTheCaller_withoutRetryingOrChangingIdentity() = runBlocking {
        val runner = Runner()
        val gateway = AndroidScanThrottleGateway(runner, wifi)
        for (failure in listOf(PrivilegedFailure.RootDenied, PrivilegedFailure.VerificationFailed,
            PrivilegedFailure.TimedOut)) {
            runner.result = PrivilegedResult.Failure(failure)
            runner.requests.clear()
            assertEquals(ScanThrottleResult.Failure(failure), gateway.write(PrivilegedMethod.Root, false))
            assertEquals(listOf(Triple(PrivilegedMethod.Root, "wifi_scan_throttle", 0)), runner.requests)
        }
    }

    @Test @Config(sdk = [29])
    fun android10RejectsReadsAndWrites_withoutAcquiringPrivileges() = runBlocking {
        val runner = Runner()
        val gateway = AndroidScanThrottleGateway(runner, wifi)
        assertFalse("Known before any setup, so Android 10 is never sent through it", gateway.supported)
        for (method in PrivilegedMethod.entries) {
            assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.Unsupported), gateway.read(method))
            assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.Unsupported), gateway.write(method, false))
        }
        assertNull(gateway.peek())
        assertTrue(runner.requests.isEmpty())
    }
}
