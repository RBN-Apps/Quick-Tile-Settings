package com.rbn.qtsettings.feature.shortcuts.presentation

import android.content.ComponentName
import android.content.Context
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.dns.domain.DnsProvider
import com.rbn.qtsettings.feature.dns.domain.DnsSettings
import com.rbn.qtsettings.feature.dns.presentation.dnsIconForHostname
import com.rbn.qtsettings.feature.usb.domain.UsbSettings
import com.rbn.qtsettings.services.PrivateDnsTileService
import com.rbn.qtsettings.services.UsbDebuggingTileService
import com.rbn.qtsettings.services.WirelessDebuggingTileService
import com.rbn.qtsettings.feature.wireless.WirelessSettings
import com.rbn.qtsettings.services.WifiScanThrottleTileService

internal enum class TileType {
    DNS,
    USB,
    WIRELESS,
    WIFI_SCAN,
    ALL
}

internal data class QuickAction(
    val label: String,
    val description: String,
    val iconRes: Int,
    val kind: QuickActionKind
)

internal sealed interface QuickActionKind {
    data object DnsOff : QuickActionKind
    data object DnsAuto : QuickActionKind
    data class DnsHostname(val entry: DnsProvider) : QuickActionKind
    data class UsbDebugging(val enable: Boolean) : QuickActionKind
    data class WirelessDebugging(val enable: Boolean) : QuickActionKind
    data class ScanThrottle(val enable: Boolean) : QuickActionKind
}

internal object QuickActionResolver {

    fun resolveTileType(
        componentName: ComponentName?,
        componentNameText: String?
    ): TileType {
        return when {
            componentName?.className == UsbDebuggingTileService::class.java.name ||
                    componentNameText?.contains(UsbDebuggingTileService::class.java.name) == true ->
                TileType.USB

            componentName?.className == WirelessDebuggingTileService::class.java.name ||
                    componentNameText?.contains(WirelessDebuggingTileService::class.java.name) == true ->
                TileType.WIRELESS

            componentName?.className == PrivateDnsTileService::class.java.name ||
                    componentNameText?.contains(PrivateDnsTileService::class.java.name) == true ->
                TileType.DNS

            componentName?.className == WifiScanThrottleTileService::class.java.name ||
                    componentNameText?.contains(WifiScanThrottleTileService::class.java.name) == true ->
                TileType.WIFI_SCAN

            else -> TileType.ALL
        }
    }

    fun buildQuickActions(
        context: Context,
        dns: DnsSettings,
        usb: UsbSettings,
        tileType: TileType,
        // The general list only offers Root/Shizuku actions once a method has been chosen.
        scanThrottleConfigured: Boolean = false,
        // Android 10 cannot run the Wi-Fi scan tile at all, whatever method is chosen.
        wifiScanSupported: Boolean = true,
        wireless: WirelessSettings? = null
    ): List<QuickAction> {
        val actions = mutableListOf<QuickAction>()
        if (tileType == TileType.DNS || tileType == TileType.ALL) {
            actions += buildDnsActions(context, dns)
        }
        if (tileType == TileType.USB || tileType == TileType.ALL) {
            actions += buildUsbActions(context, usb)
        }
        if (wifiScanSupported && (tileType == TileType.WIFI_SCAN || (tileType == TileType.ALL && scanThrottleConfigured))) {
            actions += buildScanThrottleActions(context)
        }
        if (wireless != null && (tileType == TileType.WIRELESS || tileType == TileType.ALL)) {
            if (wireless.toggleEnable) actions += wirelessAction(context, true)
            if (wireless.toggleDisable) actions += wirelessAction(context, false)
        }
        return actions
    }

    private fun wirelessAction(context: Context, enable: Boolean) = QuickAction(
        label = context.getString(if (enable) R.string.shortcut_wireless_on else R.string.shortcut_wireless_off),
        description = context.getString(if (enable) R.string.shortcut_wireless_on_long else R.string.shortcut_wireless_off_long),
        iconRes = R.drawable.ic_wireless_debugging,
        kind = QuickActionKind.WirelessDebugging(enable)
    )

    /** The tile is a plain switch, so both states are always on offer. */
    private fun buildScanThrottleActions(context: Context) = listOf(true, false).map { enable ->
        QuickAction(
            label = context.getString(if (enable) R.string.shortcut_wifi_scan_on_short else R.string.shortcut_wifi_scan_off_short),
            description = context.getString(if (enable) R.string.shortcut_wifi_scan_on_long else R.string.shortcut_wifi_scan_off_long),
            iconRes = if (enable) R.drawable.ic_wifi_scan else R.drawable.ic_wifi_scan_off,
            kind = QuickActionKind.ScanThrottle(enable)
        )
    }

    private fun buildDnsActions(
        context: Context,
        dns: DnsSettings
    ): List<QuickAction> {
        val actions = mutableListOf<QuickAction>()
        if (dns.toggleOff) {
            actions += QuickAction(
                label = context.getString(R.string.shortcut_dns_off_short),
                description = context.getString(R.string.shortcut_dns_off_long),
                iconRes = R.drawable.ic_dns_off,
                kind = QuickActionKind.DnsOff
            )
        }
        if (dns.toggleAuto) {
            actions += QuickAction(
                label = context.getString(R.string.shortcut_dns_auto_short),
                description = context.getString(R.string.shortcut_dns_auto_long),
                iconRes = R.drawable.ic_dns_auto,
                kind = QuickActionKind.DnsAuto
            )
        }
        dns.providers.filter { it.selectedForCycle }.forEach { entry ->
            actions += QuickAction(
                label = entry.name,
                description = entry.target.value,
                iconRes = getDnsIcon(entry),
                kind = QuickActionKind.DnsHostname(entry)
            )
        }
        return actions
    }

    private fun buildUsbActions(
        context: Context,
        usb: UsbSettings
    ): List<QuickAction> {
        val actions = mutableListOf<QuickAction>()
        if (usb.toggleEnable) {
            actions += QuickAction(
                label = context.getString(R.string.shortcut_usb_on_short),
                description = context.getString(R.string.shortcut_usb_on_long),
                iconRes = R.drawable.ic_usb_on,
                kind = QuickActionKind.UsbDebugging(enable = true)
            )
        }
        if (usb.toggleDisable) {
            actions += QuickAction(
                label = context.getString(R.string.shortcut_usb_off_short),
                description = context.getString(R.string.shortcut_usb_off_long),
                iconRes = R.drawable.ic_usb_off,
                kind = QuickActionKind.UsbDebugging(enable = false)
            )
        }
        return actions
    }

    private fun getDnsIcon(entry: DnsProvider): Int = dnsIconForHostname(entry.target.value)
}
