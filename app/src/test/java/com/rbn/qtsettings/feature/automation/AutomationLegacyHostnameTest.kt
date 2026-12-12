package com.rbn.qtsettings.feature.automation

import android.content.Context
import androidx.core.content.edit
import com.rbn.qtsettings.feature.automation.data.AutomationSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutomationLegacyHostnameTest {
    @Test
    fun savedTargetsWithRetiredAdGuardHostname_readAsCurrentHostname() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("automation_legacy_hostname_test", Context.MODE_PRIVATE)
        prefs.edit(commit = true) {
            putString("dns_hostname_on_wifi", "dns.adguard.com")
            putString("dns_hostname_on_mobile", "dns.adguard.com")
            putString(
                "wifi_network_dns_rules_v1",
                """[{"id":"home","ssid":"Home","actionMode":"hostname","dnsHostname":"dns.adguard.com"}]"""
            )
        }

        val store = AutomationSettingsStore(prefs)

        assertEquals("dns.adguard-dns.com", store.dnsHostnameOnWifi.value)
        assertEquals("dns.adguard-dns.com", store.dnsHostnameOnMobile.value)
        assertEquals("dns.adguard-dns.com", store.getWifiNetworkRules().single().dnsHostname)
    }
}
