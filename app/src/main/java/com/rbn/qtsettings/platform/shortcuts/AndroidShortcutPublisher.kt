package com.rbn.qtsettings.platform.shortcuts

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.UserManager
import android.util.Log
import com.rbn.qtsettings.R
import com.rbn.qtsettings.ShortcutActionActivity
import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutPublisher
import com.rbn.qtsettings.platform.tiles.TileAvailability
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_ADGUARD
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_AUTO
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_CLOUDFLARE
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_CUSTOM
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_QUAD9
import com.rbn.qtsettings.utils.Constants.ACTION_USB_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_USB_ON
import com.rbn.qtsettings.utils.Constants.ACTION_WIRELESS_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_WIRELESS_ON
import com.rbn.qtsettings.utils.Constants.ACTION_WIFI_SCAN_THROTTLE_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_WIFI_SCAN_THROTTLE_ON
import com.rbn.qtsettings.utils.Constants.EXTRA_DNS_ENTRY_ID

class AndroidShortcutPublisher(context: Context) : ShortcutPublisher {
    private val context = context.applicationContext
    private val TAG = "ShortcutPublisher"
    private val builtInShortcutDefinitions = listOf(
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_DNS_OFF,
            action = ACTION_DNS_OFF,
            iconRes = R.drawable.ic_shortcut_dns_off,
            shortLabelRes = R.string.shortcut_dns_off_short,
            longLabelRes = R.string.shortcut_dns_off_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
            action = ACTION_DNS_AUTO,
            iconRes = R.drawable.ic_shortcut_dns_auto,
            shortLabelRes = R.string.shortcut_dns_auto_short,
            longLabelRes = R.string.shortcut_dns_auto_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
            action = ACTION_DNS_ADGUARD,
            iconRes = R.drawable.ic_shortcut_adguard,
            shortLabelRes = R.string.shortcut_dns_adguard_short,
            longLabelRes = R.string.shortcut_dns_adguard_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE,
            action = ACTION_DNS_CLOUDFLARE,
            iconRes = R.drawable.ic_shortcut_cloudflare,
            shortLabelRes = R.string.shortcut_dns_cloudflare_short,
            longLabelRes = R.string.shortcut_dns_cloudflare_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
            action = ACTION_DNS_QUAD9,
            iconRes = R.drawable.ic_shortcut_quad9,
            shortLabelRes = R.string.shortcut_dns_quad9_short,
            longLabelRes = R.string.shortcut_dns_quad9_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_USB_ON,
            action = ACTION_USB_ON,
            iconRes = R.drawable.ic_shortcut_usb_on,
            shortLabelRes = R.string.shortcut_usb_on_short,
            longLabelRes = R.string.shortcut_usb_on_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_USB_OFF,
            action = ACTION_USB_OFF,
            iconRes = R.drawable.ic_shortcut_usb_off,
            shortLabelRes = R.string.shortcut_usb_off_short,
            longLabelRes = R.string.shortcut_usb_off_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_WIRELESS_ON,
            action = ACTION_WIRELESS_ON,
            iconRes = R.drawable.ic_wireless_debugging,
            shortLabelRes = R.string.shortcut_wireless_on,
            longLabelRes = R.string.shortcut_wireless_on_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_WIRELESS_OFF,
            action = ACTION_WIRELESS_OFF,
            iconRes = R.drawable.ic_wireless_debugging,
            shortLabelRes = R.string.shortcut_wireless_off,
            longLabelRes = R.string.shortcut_wireless_off_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON,
            action = ACTION_WIFI_SCAN_THROTTLE_ON,
            iconRes = R.drawable.ic_shortcut_wifi_scan_on,
            shortLabelRes = R.string.shortcut_wifi_scan_on_short,
            longLabelRes = R.string.shortcut_wifi_scan_on_long
        ),
        BuiltInShortcutDefinition(
            id = ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_OFF,
            action = ACTION_WIFI_SCAN_THROTTLE_OFF,
            iconRes = R.drawable.ic_shortcut_wifi_scan_off,
            shortLabelRes = R.string.shortcut_wifi_scan_off_short,
            longLabelRes = R.string.shortcut_wifi_scan_off_long
        )
    )

    override val wifiScanSupported: Boolean = TileAvailability.wifiScan(this.context)
    override val wirelessSupported: Boolean = TileAvailability.wireless(this.context)

    override fun maxCount(): Int {
        val shortcutManager = context.getSystemService(ShortcutManager::class.java)
            ?: return 7
        return shortcutManager.maxShortcutCountPerActivity.coerceAtLeast(1)
    }

    override fun publish(
        dnsHostnames: List<DnsHostnameEntry>,
        enabledShortcutIds: Set<String>,
        favoriteShortcutIds: Set<String>
    ) {
        val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return
        if (!wifiScanSupported) disableUnsupportedPinnedShortcuts(shortcutManager)
        if (!wirelessSupported) shortcutManager.disableShortcuts(ShortcutCatalog.wirelessShortcutIds.toList(),
            context.getString(R.string.shortcut_wireless_unsupported))
        val availableShortcutIds = ShortcutCatalog.getAvailableShortcutIds(dnsHostnames, wifiScanSupported, wirelessSupported)
        val effectiveEnabledIds = enabledShortcutIds.intersect(availableShortcutIds)
        val effectiveFavoriteIds = favoriteShortcutIds.intersect(availableShortcutIds)
        val builtInShortcutsById = builtInShortcutDefinitions
            .filter { effectiveEnabledIds.contains(it.id) }
            .associateBy { it.id }

        val customShortcutsById = dnsHostnames
            .filter { !it.isPredefined }
            .filter { effectiveEnabledIds.contains(ShortcutCatalog.getShortcutIdForDnsEntry(it)) }
            .associateBy { ShortcutCatalog.getShortcutIdForDnsEntry(it) }

        val orderedEnabledShortcutIds = ShortcutCatalog.getOrderedShortcutIds(
            hostnames = dnsHostnames,
            favoriteShortcutIds = effectiveFavoriteIds,
            wifiScanSupported = wifiScanSupported,
            wirelessSupported = wirelessSupported
        )
            .filter { shortcutId ->
                builtInShortcutsById.containsKey(shortcutId) ||
                        customShortcutsById.containsKey(shortcutId)
            }
            .take(shortcutManager.maxShortcutCountPerActivity)

        val orderedShortcutInfos = orderedEnabledShortcutIds
            .mapIndexedNotNull { rank, shortcutId ->
                val builtInDefinition = builtInShortcutsById[shortcutId]
                if (builtInDefinition != null) {
                    ShortcutInfo.Builder(context, builtInDefinition.id)
                        .setShortLabel(context.getString(builtInDefinition.shortLabelRes))
                        .setLongLabel(context.getString(builtInDefinition.longLabelRes))
                        .setIcon(Icon.createWithResource(context, builtInDefinition.iconRes))
                        .setIntent(Intent(context, ShortcutActionActivity::class.java).apply {
                            action = builtInDefinition.action
                        })
                        .setRank(rank)
                        .build()
                } else {
                    val entry = customShortcutsById[shortcutId] ?: return@mapIndexedNotNull null
                    ShortcutInfo.Builder(context, shortcutId)
                        .setShortLabel(entry.name)
                        .setLongLabel(
                            context.getString(
                                R.string.shortcut_dns_custom_long,
                                entry.name
                            )
                        )
                        .setIcon(Icon.createWithResource(context, R.drawable.ic_shortcut_dns_on))
                        .setIntent(Intent(context, ShortcutActionActivity::class.java).apply {
                            action = ACTION_DNS_CUSTOM
                            putExtra(EXTRA_DNS_ENTRY_ID, entry.id)
                        })
                        .setRank(rank)
                        .build()
                }
            }

        try {
            publishDynamicShortcuts(
                context = context,
                shortcutManager = shortcutManager,
                shortcuts = orderedShortcutInfos
            )
        } catch (e: IllegalArgumentException) {
            Log.e(
                TAG,
                "Unable to publish dynamic shortcuts. Falling back to custom DNS shortcuts only.",
                e
            )
            val customOnly =
                orderedShortcutInfos.filter { it.id.startsWith(ShortcutCatalog.CUSTOM_DNS_SHORTCUT_PREFIX) }
            try {
                publishDynamicShortcuts(
                    context = context,
                    shortcutManager = shortcutManager,
                    shortcuts = customOnly
                )
            } catch (fallbackError: IllegalArgumentException) {
                Log.e(
                    TAG,
                    "Fallback dynamic shortcut publish also failed.",
                    fallbackError
                )
            }
        }
    }

    private fun publishDynamicShortcuts(
        context: Context,
        shortcutManager: ShortcutManager,
        shortcuts: List<ShortcutInfo>
    ): Boolean {
        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager?.isUserUnlocked == false) {
            Log.w(TAG, "Skipping dynamic shortcut publish because the user is locked.")
            return false
        }

        return try {
            shortcutManager.setDynamicShortcuts(shortcuts).also { success ->
                if (!success) {
                    Log.w(TAG, "Skipping dynamic shortcut publish because updates are rate-limited.")
                }
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Unable to publish dynamic shortcuts because the user is locked.", e)
            false
        }
    }

    /**
     * Pinned shortcuts outlive the dynamic list, for example after a launcher restore from a newer
     * device. Greying them out tells the user why they no longer work.
     */
    private fun disableUnsupportedPinnedShortcuts(shortcutManager: ShortcutManager) {
        try {
            shortcutManager.disableShortcuts(ShortcutCatalog.wifiScanShortcutIds.toList(),
                context.getString(R.string.shortcut_wifi_scan_unsupported))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Unable to disable unsupported shortcuts while the user is locked.", e)
        }
    }

    private data class BuiltInShortcutDefinition(
        val id: String,
        val action: String,
        val iconRes: Int,
        val shortLabelRes: Int,
        val longLabelRes: Int
    )

}
