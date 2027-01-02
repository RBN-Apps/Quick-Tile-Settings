package com.rbn.qtsettings.data

import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.normalizeKeepScreenOnTimeouts
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import com.rbn.qtsettings.utils.Constants.BACKGROUND_DETECTION
import com.rbn.qtsettings.utils.Constants.DNS_MODE_AUTO
import com.rbn.qtsettings.utils.Constants.DNS_MODE_OFF
import com.rbn.qtsettings.utils.Constants.DNS_MODE_ON
import com.rbn.qtsettings.utils.Constants.TILE_ONLY_DETECTION
import com.rbn.qtsettings.utils.WifiNetworkRuleUtils

internal data class ValidatedSettingsBackup(
    val dns: DnsSettingsBackup,
    val usb: UsbSettingsBackup,
    val shortcuts: ShortcutSettingsBackup,
    /** Null for a backup made before the Keep screen on tile: the current settings stay as they are. */
    val keepScreenOn: KeepScreenOnSettings? = null
)

internal class SettingsBackupValidator(
    private val shortcutMaxCount: Int,
    /** Timeout shortcuts of a backup without Keep screen on settings are checked against these. */
    private val currentKeepScreenOnTimeouts: List<KeepScreenOnDuration> = ShortcutCatalog.defaultKeepScreenOnTimeouts
) {
    private val validDnsModes = setOf(DNS_MODE_OFF, DNS_MODE_AUTO, DNS_MODE_ON)
    private val validDetectionModes = setOf(TILE_ONLY_DETECTION, BACKGROUND_DETECTION)
    fun validate(backup: SettingsBackup): ValidatedSettingsBackup {
        val dns = backup.dns ?: throw IllegalArgumentException("Backup is missing DNS settings")
        val usb = backup.usb ?: throw IllegalArgumentException("Backup is missing USB settings")
        val shortcuts = backup.shortcuts
            ?: throw IllegalArgumentException("Backup is missing shortcut settings")

        val restoredHostnames = DnsHostnamePolicy.reconcile(
            storedHostnames = dns.hostnames,
            normalizeCustomEntries = true,
            maxCustomEntries = MAX_RESTORED_CUSTOM_HOSTNAMES
        )
        val restoredSortMode = DnsListSortMode.fromPersistedValue(dns.sortMode)
        val effectiveRestoredHostnames = DnsHostnamePolicy.sort(restoredHostnames, restoredSortMode)
        val availableHostnames = restoredHostnames.map { it.hostname }.toSet()
        // Unreadable timeouts are dropped one by one; unlimited always comes back.
        val keepScreenOn = backup.keepScreenOn?.let { keepScreenOn ->
            KeepScreenOnSettings(
                timeouts = normalizeKeepScreenOnTimeouts(keepScreenOn.timeouts.filterNotNull().map { it.minutes to it.inCycle },
                    keepScreenOn.manualOrder),
                turnOffOnLock = keepScreenOn.turnOffOnLock,
                requireUnlock = keepScreenOn.requireUnlock,
                manualOrder = keepScreenOn.manualOrder
            )
        }
        val keepScreenOnTimeouts = keepScreenOn?.timeouts?.map { it.duration } ?: currentKeepScreenOnTimeouts
        val availableShortcutIds = ShortcutCatalog.getAvailableShortcutIds(restoredHostnames,
            keepScreenOnTimeouts = keepScreenOnTimeouts)
        val favoriteShortcutIds = normalizeFavoriteShortcutIds(
            favoriteShortcutIds = shortcuts.favoriteShortcutIds,
            enabledShortcutIds = shortcuts.enabledShortcutIds,
            availableShortcutIds = availableShortcutIds,
            restoredHostnames = effectiveRestoredHostnames,
            keepScreenOnTimeouts = keepScreenOnTimeouts
        )
        val enabledShortcutIds = normalizeEnabledShortcutIds(
            shortcutIds = shortcuts.enabledShortcutIds,
            favoriteShortcutIds = favoriteShortcutIds,
            availableShortcutIds = availableShortcutIds,
            restoredHostnames = effectiveRestoredHostnames,
            keepScreenOnTimeouts = keepScreenOnTimeouts
        )
        val wifiState = normalizeDnsState(dns.dnsStateOnWifi, DNS_MODE_OFF)
        val mobileState = normalizeDnsState(dns.dnsStateOnMobile, DNS_MODE_AUTO)
        val wifiNetworkRules = normalizeWifiNetworkRules(dns.wifiNetworkRules)
            .take(MAX_RESTORED_WIFI_RULES)
        val knownWifiNetworks = normalizeKnownWifiNetworks(dns.knownWifiNetworks)
            .take(MAX_RESTORED_KNOWN_WIFI_NETWORKS)

        return ValidatedSettingsBackup(
            dns = dns.copy(
                hostnames = restoredHostnames,
                sortMode = restoredSortMode.persistedValue,
                autoRevertDelaySeconds = normalizeDelaySeconds(dns.autoRevertDelaySeconds),
                vpnDetectionMode = normalizeDetectionMode(dns.vpnDetectionMode),
                networkTypeDetectionMode = normalizeDetectionMode(dns.networkTypeDetectionMode),
                dnsStateOnWifi = wifiState,
                dnsHostnameOnWifi = DnsHostnamePolicy.normalizeStateHostname(
                    wifiState,
                    dns.dnsHostnameOnWifi,
                    availableHostnames,
                    DNS_MODE_ON
                ),
                wifiNetworkRules = wifiNetworkRules,
                knownWifiNetworks = knownWifiNetworks,
                dnsStateOnMobile = mobileState,
                dnsHostnameOnMobile = DnsHostnamePolicy.normalizeStateHostname(
                    mobileState,
                    dns.dnsHostnameOnMobile,
                    availableHostnames,
                    DNS_MODE_ON
                )
            ),
            usb = usb.copy(
                allowWithoutDevOptions = usb.allowWithoutDevOptions && !usb.alsoHideDevOptions,
                autoRevertDelaySeconds = normalizeDelaySeconds(usb.autoRevertDelaySeconds)
            ),
            shortcuts = ShortcutSettingsBackup(
                enabledShortcutIds = enabledShortcutIds,
                favoriteShortcutIds = favoriteShortcutIds.intersect(enabledShortcutIds),
                allowPinnedShortcutsWhenDisabled = shortcuts.allowPinnedShortcutsWhenDisabled
            ),
            keepScreenOn = keepScreenOn
        )
    }

    private fun normalizeEnabledShortcutIds(
        shortcutIds: Set<String>?,
        favoriteShortcutIds: Set<String>,
        availableShortcutIds: Set<String>,
        restoredHostnames: List<DnsHostnameEntry>,
        keepScreenOnTimeouts: List<KeepScreenOnDuration>
    ): Set<String> {
        val migratedIds = normalizeShortcutIdSet(shortcutIds)
        return ShortcutCatalog.getOrderedShortcutIds(restoredHostnames, favoriteShortcutIds,
            keepScreenOnTimeouts = keepScreenOnTimeouts)
            .filter { it in migratedIds && it in availableShortcutIds }
            .take(shortcutMaxCount)
            .toSet()
    }

    private fun normalizeFavoriteShortcutIds(
        favoriteShortcutIds: Set<String>?,
        enabledShortcutIds: Set<String>?,
        availableShortcutIds: Set<String>,
        restoredHostnames: List<DnsHostnameEntry>,
        keepScreenOnTimeouts: List<KeepScreenOnDuration>
    ): Set<String> {
        val migratedFavorites = normalizeShortcutIdSet(favoriteShortcutIds)
        val migratedEnabled = normalizeShortcutIdSet(enabledShortcutIds)
        return ShortcutCatalog.getOrderedShortcutIds(restoredHostnames, keepScreenOnTimeouts = keepScreenOnTimeouts)
            .filter { it in migratedFavorites && it in migratedEnabled && it in availableShortcutIds }
            .take(ShortcutCatalog.MAX_FAVORITE_SHORTCUTS)
            .toSet()
    }

    private fun normalizeShortcutIdSet(shortcutIds: Set<String>?): Set<String> {
        @Suppress("SENSELESS_COMPARISON")
        return ShortcutCatalog.migrateLegacyShortcutIds(
            shortcutIds.orEmpty()
                .mapNotNull { shortcutId ->
                    if (shortcutId == null || shortcutId.isBlank()) null else shortcutId
                }
                .toSet()
        )
    }

    private fun normalizeDnsState(value: String?, defaultValue: String): String =
        DnsHostnamePolicy.normalizeDnsState(value, validDnsModes, defaultValue)

    private fun normalizeDetectionMode(value: String?): String =
        value?.takeIf(validDetectionModes::contains) ?: TILE_ONLY_DETECTION

    private fun normalizeWifiNetworkRules(values: List<WifiDnsRule>?): List<WifiDnsRule> {
        @Suppress("SENSELESS_COMPARISON")
        return values.orEmpty()
            .mapNotNull { rule -> if (rule == null) null else WifiNetworkRuleUtils.normalizeRule(rule) }
            .distinctBy { "${it.ssid.orEmpty()}|${it.bssid.orEmpty()}" }
            .distinctBy(WifiDnsRule::id)
    }

    private fun normalizeKnownWifiNetworks(
        values: List<KnownWifiNetwork>?
    ): List<KnownWifiNetwork> {
        @Suppress("SENSELESS_COMPARISON")
        return values.orEmpty()
            .mapNotNull { network ->
                if (network == null) return@mapNotNull null
                WifiNetworkRuleUtils.normalizeIdentity(network.identity)?.let { identity ->
                    network.copy(ssid = identity.ssid, bssid = identity.bssid)
                }
            }
            .distinctBy { "${it.ssid.orEmpty()}|${it.bssid.orEmpty()}" }
            .sortedByDescending(KnownWifiNetwork::lastSeenEpochMillis)
    }

    private fun normalizeDelaySeconds(value: Int): Int =
        value.coerceIn(MIN_AUTO_REVERT_DELAY_SECONDS, MAX_AUTO_REVERT_DELAY_SECONDS)

    private companion object {
        const val MIN_AUTO_REVERT_DELAY_SECONDS = 1
        const val MAX_AUTO_REVERT_DELAY_SECONDS = 86_400
        const val MAX_RESTORED_CUSTOM_HOSTNAMES = 250
        const val MAX_RESTORED_WIFI_RULES = 250
        const val MAX_RESTORED_KNOWN_WIFI_NETWORKS = 100
    }
}
