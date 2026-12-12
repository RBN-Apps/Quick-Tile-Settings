package com.rbn.qtsettings.feature.wifiscan.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessActions
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessScreen
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedSetupCompletion
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedTileUse
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState

@Preview(showBackground = true)
@Preview(showBackground = true, locale = "de", fontScale = 1.5f)
@Composable
private fun ScanThrottleOverviewPreview() {
    QuickTileSettingsTheme {
        ScanThrottleScreen(ScanThrottleState(PrivilegedAccessState(PrivilegedMethod.Root, verified = true), enabled = true), {}, {})
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, locale = "de", fontScale = 1.5f)
@Composable
private fun ShizukuStoppedPreview() {
    QuickTileSettingsTheme {
        PrivilegedAccessScreen(PrivilegedAccessState(PrivilegedMethod.Shizuku, failure = PrivilegedFailure.ShizukuStopped),
            PrivilegedAccessActions({}, {}, {}, {}, {}),
            usedBy = listOf(PrivilegedTileUse(R.string.wifi_scan_title, Icons.Default.Wifi) {}))
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, locale = "de", fontScale = 1.5f)
@Composable
private fun SetupCompletedPreview() {
    QuickTileSettingsTheme {
        PrivilegedAccessScreen(PrivilegedAccessState(PrivilegedMethod.Root, verified = true),
            PrivilegedAccessActions({}, {}, {}, {}, {}),
            completion = PrivilegedSetupCompletion(R.string.wifi_scan_title, {}, {}, tileAdded = null))
    }
}
