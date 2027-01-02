package com.rbn.qtsettings.feature.shortcuts.presentation

import android.content.ComponentName
import android.content.Context
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.dns.domain.DnsProvider
import com.rbn.qtsettings.feature.dns.domain.DnsSettings
import com.rbn.qtsettings.feature.dns.presentation.dnsIconForHostname
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.presentation.label
import com.rbn.qtsettings.feature.usb.domain.UsbSettings
import com.rbn.qtsettings.services.KeepScreenOnTileService
import com.rbn.qtsettings.services.PrivateDnsTileService
import com.rbn.qtsettings.services.UsbDebuggingTileService
import com.rbn.qtsettings.services.WifiScanThrottleTileService

internal enum class TileType {
    DNS,
    USB,
    WIFI_SCAN,
    KEEP_SCREEN_ON,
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
    data class ScanThrottle(val enable: Boolean) : QuickActionKind
    /** Starts [duration] right away; null lets the screen turn off again. */
    data class KeepScreenOn(val duration: KeepScreenOnDuration?) : QuickActionKind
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

            componentName?.className == PrivateDnsTileService::class.java.name ||
                    componentNameText?.contains(PrivateDnsTileService::class.java.name) == true ->
                TileType.DNS

            componentName?.className == WifiScanThrottleTileService::class.java.name ||
                    componentNameText?.contains(WifiScanThrottleTileService::class.java.name) == true ->
                TileType.WIFI_SCAN

            componentName?.className == KeepScreenOnTileService::class.java.name ||
                    componentNameText?.contains(KeepScreenOnTileService::class.java.name) == true ->
                TileType.KEEP_SCREEN_ON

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
        keepScreenOn: KeepScreenOnSettings = KeepScreenOnSettings()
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
        if (tileType == TileType.KEEP_SCREEN_ON) {
            actions += buildKeepScreenOnActions(context, keepScreenOn)
        }
        return actions
    }

    /** Every kept timeout, in or out of the tile cycle, then off: one tap instead of cycling there. */
    private fun buildKeepScreenOnActions(context: Context, keepScreenOn: KeepScreenOnSettings) =
        keepScreenOn.timeouts.map { timeout ->
            val duration = timeout.duration
            QuickAction(
                label = duration.label(context.resources),
                description = if (duration == KeepScreenOnDuration.Unlimited) context.getString(R.string.shortcut_keep_screen_on_unlimited_long)
                    else context.getString(R.string.keep_screen_on_quick_action_timed, duration.label(context.resources)),
                iconRes = R.drawable.ic_keep_screen_on_active,
                kind = QuickActionKind.KeepScreenOn(duration)
            )
        } + QuickAction(
            label = context.getString(R.string.shortcut_keep_screen_on_off_short),
            description = context.getString(R.string.shortcut_keep_screen_on_off_long),
            iconRes = R.drawable.ic_keep_screen_on_inactive,
            kind = QuickActionKind.KeepScreenOn(null)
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
