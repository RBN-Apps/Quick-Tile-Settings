package com.rbn.qtsettings

import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutCatalogTest {

    // === getShortcutIdForDnsEntry ===

    @Test
    fun getShortcutIdForDnsEntry_predefinedAdGuard_returnsAdGuardId() {
        val entry = DnsHostnameEntry(
            id = "adguard_default",
            name = "AdGuard DNS",
            hostname = "dns.adguard-dns.com",
            isPredefined = true
        )
        assertEquals(
            ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
            ShortcutCatalog.getShortcutIdForDnsEntry(entry)
        )
    }

    @Test
    fun getShortcutIdForDnsEntry_predefinedCloudflare_returnsCloudflareId() {
        val entry = DnsHostnameEntry(
            id = "cloudflare_default",
            name = "Cloudflare DNS",
            hostname = "one.one.one.one",
            isPredefined = true
        )
        assertEquals(
            ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE,
            ShortcutCatalog.getShortcutIdForDnsEntry(entry)
        )
    }

    @Test
    fun getShortcutIdForDnsEntry_predefinedQuad9_returnsQuad9Id() {
        val entry = DnsHostnameEntry(
            id = "quad9_default",
            name = "Quad9",
            hostname = "dns.quad9.net",
            isPredefined = true
        )
        assertEquals(
            ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
            ShortcutCatalog.getShortcutIdForDnsEntry(entry)
        )
    }

    @Test
    fun getShortcutIdForDnsEntry_predefinedWithUnmappedId_fallsBackToCustomFormat() {
        val uuid = "some-unknown-predefined-id"
        val entry = DnsHostnameEntry(
            id = uuid,
            name = "Unknown Provider",
            hostname = "unknown.example.com",
            isPredefined = true
        )
        assertEquals("dns_custom_$uuid", ShortcutCatalog.getShortcutIdForDnsEntry(entry))
    }

    @Test
    fun getShortcutIdForDnsEntry_customEntry_returnsCustomFormatId() {
        val uuid = "abc-123-def"
        val entry = DnsHostnameEntry(
            id = uuid,
            name = "My DNS",
            hostname = "my.dns.com",
            isPredefined = false
        )
        assertEquals("dns_custom_$uuid", ShortcutCatalog.getShortcutIdForDnsEntry(entry))
    }

    // === migrateLegacyShortcutIds ===

    @Test
    fun migrateLegacyShortcutIds_allSevenLegacyIds_mappedToNewFormat() {
        val legacyIds = setOf(
            "dns_off",
            "dns_auto",
            "dns_adguard",
            "dns_cloudflare",
            "dns_quad9",
            "usb_on",
            "usb_off"
        )
        val expected = setOf(
            ShortcutCatalog.SHORTCUT_ID_DNS_OFF,
            ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
            ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
            ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE,
            ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
            ShortcutCatalog.SHORTCUT_ID_USB_ON,
            ShortcutCatalog.SHORTCUT_ID_USB_OFF
        )
        assertEquals(expected, ShortcutCatalog.migrateLegacyShortcutIds(legacyIds))
    }

    @Test
    fun migrateLegacyShortcutIds_alreadyNewFormatIds_returnedUnchanged() {
        val newIds = setOf(ShortcutCatalog.SHORTCUT_ID_DNS_OFF, ShortcutCatalog.SHORTCUT_ID_USB_ON)
        assertEquals(newIds, ShortcutCatalog.migrateLegacyShortcutIds(newIds))
    }

    @Test
    fun migrateLegacyShortcutIds_unknownIds_returnedUnchanged() {
        val unknownIds = setOf("custom_something", "dns_custom_abc123")
        assertEquals(unknownIds, ShortcutCatalog.migrateLegacyShortcutIds(unknownIds))
    }

    @Test
    fun migrateLegacyShortcutIds_mixedInput_convertsOnlyLegacyIds() {
        val mixed = setOf("dns_off", ShortcutCatalog.SHORTCUT_ID_USB_ON, "dns_custom_abc")
        val result = ShortcutCatalog.migrateLegacyShortcutIds(mixed)

        assertTrue(
            "Legacy 'dns_off' must be migrated",
            result.contains(ShortcutCatalog.SHORTCUT_ID_DNS_OFF)
        )
        assertTrue(
            "New-format USB On must be preserved",
            result.contains(ShortcutCatalog.SHORTCUT_ID_USB_ON)
        )
        assertTrue("Custom ID must be preserved unchanged", result.contains("dns_custom_abc"))
        assertFalse("Legacy 'dns_off' must not remain in result", result.contains("dns_off"))
    }

    @Test
    fun migrateLegacyShortcutIds_emptySet_returnsEmptySet() {
        assertTrue(ShortcutCatalog.migrateLegacyShortcutIds(emptySet()).isEmpty())
    }

    // === getAvailableShortcutIds ===

    @Test
    fun getAvailableShortcutIds_emptyHostnames_containsBuiltInsAndDefaultKeepScreenOnTimeouts() {
        val result = ShortcutCatalog.getAvailableShortcutIds(emptyList())
        val expected = setOf(
            ShortcutCatalog.SHORTCUT_ID_DNS_OFF,
            ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
            ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
            ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE,
            ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
            ShortcutCatalog.SHORTCUT_ID_USB_ON,
            ShortcutCatalog.SHORTCUT_ID_USB_OFF,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_OFF,
            "keep_screen_on_timeout_5",
            "keep_screen_on_timeout_10",
            "keep_screen_on_timeout_30",
            "keep_screen_on_timeout_60",
            ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_UNLIMITED,
            ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF
        )
        assertEquals(expected, result)
    }

    @Test
    fun getAvailableShortcutIds_predefinedHostnamesOnly_noNewIdsAdded() {
        // Predefined entries map to IDs already in the built-in set -> no new IDs
        val predefined = listOf(
            DnsHostnameEntry(
                id = "adguard_default",
                name = "AdGuard",
                hostname = "dns.adguard-dns.com",
                isPredefined = true
            ),
            DnsHostnameEntry(
                id = "cloudflare_default",
                name = "Cloudflare",
                hostname = "one.one.one.one",
                isPredefined = true
            )
        )
        val result = ShortcutCatalog.getAvailableShortcutIds(predefined)
        assertEquals("Predefined entries must not grow the ID set beyond 15", 15, result.size)
    }

    @Test
    fun getAvailableShortcutIds_singleCustomHostname_addsOneCustomId() {
        val uuid = "my-custom-uuid"
        val custom = listOf(
            DnsHostnameEntry(
                id = uuid,
                name = "My DNS",
                hostname = "my.dns.com",
                isPredefined = false
            )
        )
        val result = ShortcutCatalog.getAvailableShortcutIds(custom)

        assertEquals("Expected 16 IDs (15 built-in + 1 custom)", 16, result.size)
        assertTrue(
            "Custom ID 'dns_custom_$uuid' must be present",
            result.contains("dns_custom_$uuid")
        )
    }

    @Test
    fun getAvailableShortcutIds_multipleCustomHostnames_addsAllCustomIds() {
        val customs = (1..3).map { i ->
            DnsHostnameEntry(
                id = "uuid-$i",
                name = "DNS $i",
                hostname = "dns$i.example.com",
                isPredefined = false
            )
        }
        val result = ShortcutCatalog.getAvailableShortcutIds(customs)

        assertEquals("Expected 18 IDs (15 built-in + 3 custom)", 18, result.size)
        customs.forEach { entry ->
            assertTrue(
                "Custom ID for '${entry.name}' must be present",
                result.contains("dns_custom_${entry.id}")
            )
        }
    }

    @Test
    fun getAvailableShortcutIds_wifiScanUnsupported_omitsOnlyWifiScanActions() {
        val supported = ShortcutCatalog.getAvailableShortcutIds(emptyList())
        val unsupported = ShortcutCatalog.getAvailableShortcutIds(emptyList(), wifiScanSupported = false)
        assertEquals(supported - ShortcutCatalog.wifiScanShortcutIds, unsupported)
        assertEquals(13, unsupported.size)
    }

    @Test
    fun getOrderedShortcutIds_wifiScanUnsupported_keepsOrderWithoutWifiScanActions() {
        val supported = ShortcutCatalog.getOrderedShortcutIds(emptyList())
        val unsupported = ShortcutCatalog.getOrderedShortcutIds(emptyList(),
            favoriteShortcutIds = setOf(ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON), wifiScanSupported = false)
        assertEquals(supported.filterNot { it in ShortcutCatalog.wifiScanShortcutIds }, unsupported)
    }

    @Test
    fun keepScreenOnShortcutIds_followTheKeptTimeoutsInListOrder_thenOff() {
        val timeouts = listOf(KeepScreenOnDuration.Minutes(90), KeepScreenOnDuration.Unlimited, KeepScreenOnDuration.Minutes(2))
        val expected = listOf("keep_screen_on_timeout_90", ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_UNLIMITED,
            "keep_screen_on_timeout_2", ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF)

        assertEquals(expected, ShortcutCatalog.getOrderedShortcutIds(emptyList(), keepScreenOnTimeouts = timeouts).takeLast(4))
        val available = ShortcutCatalog.getAvailableShortcutIds(emptyList(), keepScreenOnTimeouts = timeouts)
        assertTrue(available.containsAll(expected))
        // A removed timeout is no longer an action anywhere.
        assertFalse("keep_screen_on_timeout_5" in available)
    }

    // === getOrderedShortcutIds ===

    @Test
    fun getOrderedShortcutIds_emptyHostnames_returnsBuiltInsInCorrectOrder() {
        val result = ShortcutCatalog.getOrderedShortcutIds(emptyList())
        val expectedOrder = listOf(
            ShortcutCatalog.SHORTCUT_ID_DNS_OFF,
            ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
            ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
            ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE,
            ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
            ShortcutCatalog.SHORTCUT_ID_USB_ON,
            ShortcutCatalog.SHORTCUT_ID_USB_OFF,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_OFF,
            "keep_screen_on_timeout_5",
            "keep_screen_on_timeout_10",
            "keep_screen_on_timeout_30",
            "keep_screen_on_timeout_60",
            ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_UNLIMITED,
            ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF
        )
        assertEquals(expectedOrder, result)
    }

    @Test
    fun getOrderedShortcutIds_withCustomHostname_customEntryUsesEffectiveDnsOrder() {
        val custom = DnsHostnameEntry(
            id = "abc",
            name = "My DNS",
            hostname = "my.dns.com",
            isPredefined = false
        )
        val result = ShortcutCatalog.getOrderedShortcutIds(listOf(custom))

        val dnsAutoIndex = result.indexOf(ShortcutCatalog.SHORTCUT_ID_DNS_AUTO)
        val customIndex = result.indexOf("dns_custom_abc")
        val adGuardIndex = result.indexOf(ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD)

        assertTrue(
            "Custom entry must follow the fixed DNS modes",
            dnsAutoIndex < customIndex
        )
        assertTrue("Custom entry must preserve its effective DNS position", customIndex < adGuardIndex)
        assertEquals("Total entries: 15 built-in + 1 custom", 16, result.size)
    }

    @Test
    fun getOrderedShortcutIds_multipleCustomHostnames_preservesEffectiveInputOrder() {
        val customs = listOf(
            DnsHostnameEntry(
                id = "z",
                name = "Zebra DNS",
                hostname = "z.example.com",
                isPredefined = false
            ),
            DnsHostnameEntry(
                id = "a",
                name = "alpha dns",
                hostname = "a.example.com",
                isPredefined = false
            ),
            DnsHostnameEntry(
                id = "m",
                name = "Middle DNS",
                hostname = "m.example.com",
                isPredefined = false
            )
        )
        val result = ShortcutCatalog.getOrderedShortcutIds(customs)
        val customPart = result.filter { it.startsWith("dns_custom_") }

        assertEquals(
            "Custom entries must preserve the selected effective DNS order",
            listOf("dns_custom_z", "dns_custom_a", "dns_custom_m"),
            customPart
        )
    }

    @Test
    fun getOrderedShortcutIds_mixedDnsEntries_preservesPredefinedAndCustomInputOrder() {
        val entries = listOf(
            DnsHostnameEntry("custom", "Custom", "custom.example.com", false),
            DnsHostnameEntry("quad9_default", "Quad9", "dns.quad9.net", true),
            DnsHostnameEntry("adguard_default", "AdGuard", "dns.adguard-dns.com", true),
            DnsHostnameEntry(
                "cloudflare_default",
                "Cloudflare",
                "one.one.one.one",
                true
            )
        )

        val orderedDnsEntries = ShortcutCatalog.getOrderedShortcutIds(entries)
            .drop(2)
            .take(4)

        assertEquals(
            listOf(
                "dns_custom_custom",
                ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9,
                ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD,
                ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE
            ),
            orderedDnsEntries
        )
    }

    @Test
    fun getOrderedShortcutIds_predefinedHostnames_notDuplicated() {
        // Predefined entries are filtered out of the custom section -> no duplication with built-ins
        val predefined = listOf(
            DnsHostnameEntry(
                id = "adguard_default",
                name = "AdGuard",
                hostname = "dns.adguard-dns.com",
                isPredefined = true
            )
        )
        val result = ShortcutCatalog.getOrderedShortcutIds(predefined)

        assertEquals(
            "Predefined entries must not duplicate built-in IDs",
            1,
            result.count { it == ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD }
        )
        assertEquals("Total must still be 15", 15, result.size)
    }

    @Test
    fun getOrderedShortcutIds_withFavorites_favoritesAreMovedToFrontInCanonicalOrder() {
        val custom = listOf(
            DnsHostnameEntry(
                id = "custom-a",
                name = "Alpha DNS",
                hostname = "a.example.com",
                isPredefined = false
            ),
            DnsHostnameEntry(
                id = "custom-z",
                name = "Zeta DNS",
                hostname = "z.example.com",
                isPredefined = false
            )
        )
        val favorites = setOf(
            "dns_custom_custom-z",
            ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
            ShortcutCatalog.SHORTCUT_ID_USB_OFF
        )

        val result = ShortcutCatalog.getOrderedShortcutIds(custom, favorites)

        assertEquals(
            listOf(
                ShortcutCatalog.SHORTCUT_ID_DNS_AUTO,
                "dns_custom_custom-z",
                ShortcutCatalog.SHORTCUT_ID_USB_OFF
            ),
            result.take(3)
        )
    }

    @Test
    fun getOrderedShortcutIds_withUnknownFavoriteIds_ignoresUnknownIds() {
        val result = ShortcutCatalog.getOrderedShortcutIds(
            hostnames = emptyList(),
            favoriteShortcutIds = setOf("unknown_shortcut_id", ShortcutCatalog.SHORTCUT_ID_DNS_AUTO)
        )

        assertEquals(ShortcutCatalog.SHORTCUT_ID_DNS_AUTO, result.first())
        assertFalse(result.contains("unknown_shortcut_id"))
    }

}
