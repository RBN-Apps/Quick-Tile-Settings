package com.rbn.qtsettings.feature.shortcuts.domain

import com.rbn.qtsettings.data.DnsHostnameEntry

interface ShortcutPublisher {
    /** False where the platform cannot run the Wi-Fi scan tile, so its actions are never offered. */
    val wifiScanSupported: Boolean
    val wirelessSupported: Boolean get() = false
    fun maxCount(): Int
    fun publish(dnsHostnames: List<DnsHostnameEntry>, enabledShortcutIds: Set<String>, favoriteShortcutIds: Set<String>)
}
