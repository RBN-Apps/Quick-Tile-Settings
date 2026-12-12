package com.rbn.qtsettings.platform.wifiscan

import android.content.Context
import androidx.core.content.edit
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottlePreferences

/** Device-local, like the privileged method it depends on; outside portable and Android backups. */
class AndroidScanThrottlePreferences(context: Context) : ScanThrottlePreferences {
    private val preferences = context.getSharedPreferences("wifi_scan_throttle", Context.MODE_PRIVATE)
    override var requireUnlock: Boolean
        get() = preferences.getBoolean("require_unlock", true)
        set(value) { preferences.edit { putBoolean("require_unlock", value) } }
}
