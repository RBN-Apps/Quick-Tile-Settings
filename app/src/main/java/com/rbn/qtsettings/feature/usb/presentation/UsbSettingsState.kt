package com.rbn.qtsettings.feature.usb.presentation

import com.rbn.qtsettings.feature.usb.domain.UsbSettings
import com.rbn.qtsettings.feature.usb.domain.UsbSystemState

data class UsbSettingsState(
    val settings: UsbSettings = UsbSettings(),
    val system: UsbSystemState = UsbSystemState(false, false, false),
    val hasPermission: Boolean = false,
    val withoutDevOptionsUnsupported: Boolean = false,
    val showEnableDevOptionsSuggestion: Boolean = false
) {
    val isUsbActive: Boolean get() = system.usb
    val isConfigurationEnabled: Boolean
        get() = system.developerOptions || settings.alsoHideDevOptions || settings.allowWithoutDevOptions

    /** ADB that is already on can be turned off even while the configuration is locked. */
    fun canActivate(enabled: Boolean): Boolean =
        hasPermission && (isConfigurationEnabled || (system.usb && !enabled))
}

sealed interface UsbSettingsAction {
    data class ToggleEnable(val value: Boolean) : UsbSettingsAction
    data class ToggleDisable(val value: Boolean) : UsbSettingsAction
    data class AlsoHideDevOptions(val value: Boolean) : UsbSettingsAction
    data class AllowWithoutDevOptions(val value: Boolean) : UsbSettingsAction
    data class AlsoDisableWirelessDebugging(val value: Boolean) : UsbSettingsAction
    data class EnableAutoRevert(val value: Boolean) : UsbSettingsAction
    data class AutoRevertDelaySeconds(val value: Int) : UsbSettingsAction
    data class RequireUnlock(val value: Boolean) : UsbSettingsAction
    data class SetActive(val enabled: Boolean) : UsbSettingsAction
    data object Cycle : UsbSettingsAction
    data object EnableDeveloperOptions : UsbSettingsAction
    data object DismissEnableDevOptionsSuggestion : UsbSettingsAction
}
