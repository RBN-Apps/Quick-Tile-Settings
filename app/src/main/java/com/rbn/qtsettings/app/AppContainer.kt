package com.rbn.qtsettings.app

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import com.rbn.qtsettings.feature.wireless.WirelessActions
import com.rbn.qtsettings.platform.wireless.AndroidWirelessEndpoint
import com.rbn.qtsettings.platform.wireless.wirelessEndpoint
import com.rbn.qtsettings.utils.Constants
import android.net.wifi.WifiManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.rbn.qtsettings.feature.automation.domain.VpnAutomation
import com.rbn.qtsettings.feature.automation.presentation.AutomationViewModel
import com.rbn.qtsettings.feature.dns.domain.DnsActions
import com.rbn.qtsettings.feature.dns.domain.DnsAutoRevert
import com.rbn.qtsettings.feature.dns.presentation.DnsSettingsViewModel
import com.rbn.qtsettings.feature.onboarding.presentation.OnboardingViewModel
import com.rbn.qtsettings.feature.shortcuts.presentation.ShortcutSettingsViewModel
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.feature.usb.presentation.UsbSettingsViewModel
import com.rbn.qtsettings.platform.automation.AndroidVpnAutomationGateway
import com.rbn.qtsettings.platform.automation.AndroidWifiDiscoverySource
import com.rbn.qtsettings.platform.dns.AndroidDnsSystemGateway
import com.rbn.qtsettings.platform.usb.AndroidUsbSystemGateway
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleActions
import com.rbn.qtsettings.feature.wifiscan.presentation.ScanThrottleViewModel
import com.rbn.qtsettings.platform.privileged.AndroidPrivilegedAccessSettings
import com.rbn.qtsettings.platform.privileged.AndroidPrivilegedRunner
import com.rbn.qtsettings.platform.privileged.PrivilegedAccessWatcher
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessViewModel
import com.rbn.qtsettings.platform.wifiscan.AndroidScanThrottleGateway
import com.rbn.qtsettings.platform.wifiscan.AndroidScanThrottlePreferences
import com.rbn.qtsettings.feature.permissions.presentation.AppPermissionViewModel
import com.rbn.qtsettings.feature.settings.presentation.AppSettingsViewModel
import com.rbn.qtsettings.platform.permissions.AndroidPermissionGateway
import com.rbn.qtsettings.platform.backup.AndroidBackupDocuments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Application-scoped composition root. Never retain an Activity here.
 */
class AppContainer(context: Context) {
    private val applicationContext = context.applicationContext

    // A pending revert belongs to the process, not to whichever tile service armed it.
    private val revertScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val stores: AppStores by lazy { AppStores.getInstance(applicationContext) }
    val vpnAutomation by lazy {
        VpnAutomation(AndroidVpnAutomationGateway(applicationContext))
    }
    // Root/Shizuku tiles share one method choice, one live verdict and one privileged connection.
    private val privilegedAccessSettings by lazy { AndroidPrivilegedAccessSettings(applicationContext) }
    val privilegedRunner by lazy { AndroidPrivilegedRunner(applicationContext) }
    val privilegedAccess by lazy {
        PrivilegedAccessManager(privilegedAccessSettings, privilegedRunner)
            .also(PrivilegedAccessWatcher::attach)
    }
    val privilegedAccessViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == PrivilegedAccessViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return PrivilegedAccessViewModel(privilegedAccess) as T
        }
    }
    val scanThrottleActions by lazy {
        ScanThrottleActions(
            AndroidScanThrottlePreferences(applicationContext),
            privilegedAccess,
            AndroidScanThrottleGateway(privilegedRunner, applicationContext.getSystemService(WifiManager::class.java)))
    }
    val scanThrottleViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == ScanThrottleViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return ScanThrottleViewModel(scanThrottleActions) as T
        }
    }
    val usbSettingsStore get() = stores.usb
    val usbActions by lazy { UsbActions(AndroidUsbSystemGateway(applicationContext)) }
    val usbAutoRevert by lazy { UsbAutoRevert(usbActions, revertScope) }
    val wirelessActions by lazy {
        val context = applicationContext
        val endpoint = AndroidWirelessEndpoint(context)
        WirelessActions(stores.wireless, privilegedAccess, privilegedRunner, usbActions, usbAutoRevert,
            revertScope, { port -> endpoint.address()?.let { wirelessEndpoint(it, port) } }) { resource, address ->
            val message = if (address == null) context.getString(resource) else context.getString(resource, address)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }.also { actions ->
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = actions.onSystemChanged()
            }
            listOf(Constants.ADB_WIFI_ENABLED, Constants.DEVELOPMENT_SETTINGS_ENABLED, Constants.ADB_ENABLED).forEach {
                context.contentResolver.registerContentObserver(Settings.Global.getUriFor(it), false, observer)
            }
        }
    }
    val usbViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == UsbSettingsViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return UsbSettingsViewModel(usbSettingsStore, usbActions, usbAutoRevert) as T
        }
    }
    val dnsSettingsStore get() = stores.dns
    val dnsActions by lazy { DnsActions(AndroidDnsSystemGateway(applicationContext)) }
    val dnsAutoRevert by lazy { DnsAutoRevert(dnsActions, revertScope) }
    val dnsViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass == DnsSettingsViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return DnsSettingsViewModel(dnsSettingsStore, dnsActions, dnsAutoRevert, extras.createSavedStateHandle()) as T
        }
    }
    val automationViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == AutomationViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return AutomationViewModel(
                stores.automation,
                ::AndroidWifiDiscoverySource
            ) as T
        }
    }
    val shortcutSettingsStore get() = stores.shortcuts
    val shortcutViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass == ShortcutSettingsViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return ShortcutSettingsViewModel(
                shortcutSettingsStore, dnsSettingsStore.dnsHostnames, extras.createSavedStateHandle()
            ) as T
        }
    }
    val onboardingViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass == OnboardingViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return OnboardingViewModel(stores.app, extras.createSavedStateHandle()) as T
        }
    }
    val permissionViewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == AppPermissionViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return AppPermissionViewModel(stores.app, AndroidPermissionGateway(applicationContext)) as T
        }
    }
    fun settingsViewModelFactory(onBackupRestored: () -> Unit) = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass == AppSettingsViewModel::class.java)
            @Suppress("UNCHECKED_CAST")
            return AppSettingsViewModel(AndroidBackupDocuments(applicationContext, stores.backup),
                extras.createSavedStateHandle(), onBackupRestored) as T
        }
    }
}
