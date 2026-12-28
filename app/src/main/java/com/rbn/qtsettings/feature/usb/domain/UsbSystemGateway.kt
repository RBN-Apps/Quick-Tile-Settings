package com.rbn.qtsettings.feature.usb.domain

/** [usb] mirrors adb_enabled alone: other apps and adb can enable it while Developer Options are off. */
data class UsbSystemState(val usb: Boolean, val developerOptions: Boolean, val wireless: Boolean)
enum class UsbSetting { Usb, DeveloperOptions, Wireless }
enum class UsbActionResult {
    Success,
    PermissionMissing,
    DeveloperOptionsDisabled,
    UnsupportedWithoutDeveloperOptions,
    NoCycleStates,
    Failed,
    PartialFailure
}
enum class UsbWithoutDevOptionsSupport { Supported, Unsupported, Unknown }

interface UsbSystemGateway {
    fun hasPermission(): Boolean
    fun read(): UsbSystemState
    fun write(setting: UsbSetting, enabled: Boolean): Boolean
    fun generation(): Long
    fun invalidateRevert()
}
