package com.rbn.qtsettings.platform.wifiscan

import android.net.wifi.WifiManager
import android.os.Build
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleGateway
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The tile's privileged operation; acquiring root or shell identity is the runner's business. */
class AndroidScanThrottleGateway(
    private val runner: PrivilegedRunner,
    private val wifi: WifiManager?
) : ScanThrottleGateway {
    override val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Reading is public API since Android 11; only the change needs another identity. */
    override suspend fun peek(): Boolean? {
        if (wifi == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withContext(Dispatchers.IO) {
            try {
                wifi.isScanThrottleEnabled
            } catch (_: RuntimeException) {
                null // A vendor build that guards it differently: the privileged read still works.
            }
        }
    }

    override suspend fun read(method: PrivilegedMethod) = execute(method, ScanThrottleOperation.READ)
    override suspend fun write(method: PrivilegedMethod, enabled: Boolean) =
        execute(method, if (enabled) ScanThrottleOperation.ON else ScanThrottleOperation.OFF)

    private suspend fun execute(method: PrivilegedMethod, request: Int): ScanThrottleResult {
        if (!supported) return ScanThrottleResult.Failure(PrivilegedFailure.Unsupported)
        return when (val result = runner.run(method, ScanThrottleOperation.ID, request)) {
            is PrivilegedResult.Success -> when (result.value) {
                ScanThrottleOperation.OFF -> ScanThrottleResult.Success(false)
                ScanThrottleOperation.ON -> ScanThrottleResult.Success(true)
                else -> ScanThrottleResult.Failure(PrivilegedFailure.ConnectionFailed)
            }
            is PrivilegedResult.Failure -> ScanThrottleResult.Failure(result.reason)
        }
    }
}
