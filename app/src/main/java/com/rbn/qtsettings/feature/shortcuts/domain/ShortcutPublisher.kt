package com.rbn.qtsettings.feature.shortcuts.domain

import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration

interface ShortcutPublisher {
    /** False where the platform cannot run the Wi-Fi scan tile, so its actions are never offered. */
    val wifiScanSupported: Boolean
    fun maxCount(): Int
    fun publish(
        dnsHostnames: List<DnsHostnameEntry>,
        keepScreenOnTimeouts: List<KeepScreenOnDuration>,
        enabledShortcutIds: Set<String>,
        favoriteShortcutIds: Set<String>
    )
}
