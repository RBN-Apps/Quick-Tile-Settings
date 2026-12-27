package com.rbn.qtsettings.feature.usb.domain

/** Shared execution policy for UI, tile, quick actions, shortcuts, and restoration. */
class UsbActions(private val gateway: UsbSystemGateway) {
    fun read() = gateway.read()
    fun hasPermission() = gateway.hasPermission()
    fun generation() = gateway.generation()

    fun toggleWireless(): UsbActionResult = synchronized(lock) {
        if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
        val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbActionResult.Failed }
        if (!before.developerOptions && !before.wireless) return@synchronized UsbActionResult.DeveloperOptionsDisabled
        val enabled = !before.wireless
        val changed = runCatching {
            gateway.write(UsbSetting.Wireless, enabled) && gateway.read().wireless == enabled
        }.getOrDefault(false)
        if (changed) UsbActionResult.Success else UsbActionResult.Failed
    }

    fun set(
        enabled: Boolean,
        toggleDeveloperOptions: Boolean,
        toggleWireless: Boolean,
        allowWithoutDeveloperOptions: Boolean = false
    ): UsbActionResult =
        synchronized(lock) {
            if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
            val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbActionResult.Failed }
            if (!toggleDeveloperOptions && !allowWithoutDeveloperOptions && !before.developerOptions) {
                return@synchronized UsbActionResult.DeveloperOptionsDisabled
            }
            val verifyWithoutDevOptions =
                !toggleDeveloperOptions && allowWithoutDeveloperOptions && !before.developerOptions
            transact(
                before = before,
                target = before.copy(
                    usb = enabled,
                    developerOptions = if (toggleDeveloperOptions) enabled else before.developerOptions,
                    wireless = if (toggleWireless) enabled else before.wireless
                ),
                dev = toggleDeveloperOptions,
                wireless = toggleWireless,
                verifyWithoutDevOptions = verifyWithoutDevOptions
            )
        }

    data class CycleResult(val result: UsbActionResult, val previous: UsbSystemState? = null, val generation: Long = 0)

    fun cycle(settings: UsbSettings): CycleResult = synchronized(lock) {
        if (!gateway.hasPermission()) return@synchronized CycleResult(UsbActionResult.PermissionMissing)
        val before = runCatching { gateway.read() }.getOrElse { return@synchronized CycleResult(UsbActionResult.Failed) }
        if (!settings.alsoHideDevOptions && !settings.allowWithoutDevOptions && !before.developerOptions) {
            return@synchronized CycleResult(UsbActionResult.DeveloperOptionsDisabled)
        }
        val choices = buildList {
            if (settings.toggleEnable) add(true)
            if (settings.toggleDisable) add(false)
        }
        if (choices.isEmpty()) return@synchronized CycleResult(UsbActionResult.NoCycleStates)
        val effective = before.isActive(settings)
        val next = choices[(choices.indexOf(effective) + 1) % choices.size]
        CycleResult(
            set(
                enabled = next,
                toggleDeveloperOptions = settings.alsoHideDevOptions,
                toggleWireless = settings.alsoDisableWirelessDebugging,
                allowWithoutDeveloperOptions = settings.allowWithoutDevOptions
            ),
            before,
            gateway.generation()
        )
    }

    /** A later successful direct action always wins over a pending timer. */
    fun restore(previous: UsbSystemState, expectedGeneration: Long, settings: UsbSettings): UsbActionResult? =
        synchronized(lock) {
            if (gateway.generation() != expectedGeneration) return@synchronized null
            if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
            val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbActionResult.Failed }
            if (!settings.alsoHideDevOptions && !settings.allowWithoutDevOptions && !before.developerOptions) {
                return@synchronized UsbActionResult.DeveloperOptionsDisabled
            }
            val verifyWithoutDevOptions =
                !settings.alsoHideDevOptions && settings.allowWithoutDevOptions && !before.developerOptions
            val target = previous.copy(
                developerOptions = if (settings.alsoHideDevOptions) previous.usb || previous.developerOptions else before.developerOptions,
                wireless = if (settings.alsoDisableWirelessDebugging) previous.wireless else before.wireless
            )
            transact(
                before = before,
                target = target,
                dev = settings.alsoHideDevOptions,
                wireless = settings.alsoDisableWirelessDebugging,
                verifyWithoutDevOptions = verifyWithoutDevOptions
            )
        }

    /**
     * Probes whether this ROM allows changing adb_enabled while Developer Options are off.
     * Never disables Developer Options; only writes when Dev Options and USB debugging are off,
     * and restores adb_enabled to off immediately.
     */
    fun probeWithoutDeveloperOptions(): UsbWithoutDevOptionsSupport = synchronized(lock) {
        if (!gateway.hasPermission()) return@synchronized UsbWithoutDevOptionsSupport.Unknown
        val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbWithoutDevOptionsSupport.Unknown }
        if (before.developerOptions) return@synchronized UsbWithoutDevOptionsSupport.Unknown
        if (before.usb) return@synchronized UsbWithoutDevOptionsSupport.Supported
        val supported = runCatching {
            gateway.write(UsbSetting.Usb, true) && gateway.read().usb
        }.getOrDefault(false)
        // A ROM that accepts enabling but not disabling cannot toggle without Developer Options either.
        val restored = runCatching {
            gateway.write(UsbSetting.Usb, false) && !gateway.read().usb
        }.getOrDefault(false)
        if (supported && restored) UsbWithoutDevOptionsSupport.Supported else UsbWithoutDevOptionsSupport.Unsupported
    }

    fun enableDeveloperOptions(): UsbActionResult = synchronized(lock) {
        if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
        val enabled = runCatching {
            gateway.write(UsbSetting.DeveloperOptions, true) && gateway.read().developerOptions
        }.getOrDefault(false)
        if (enabled) UsbActionResult.Success else UsbActionResult.Failed
    }

    private fun transact(
        before: UsbSystemState,
        target: UsbSystemState,
        dev: Boolean,
        wireless: Boolean,
        verifyWithoutDevOptions: Boolean = false
    ): UsbActionResult {
        val devEnabledFirst = runCatching {
            !dev || !target.developerOptions || gateway.write(UsbSetting.DeveloperOptions, true)
        }.getOrDefault(false)
        val usbWritten = devEnabledFirst && runCatching {
            gateway.write(UsbSetting.Usb, target.usb)
        }.getOrDefault(false)
        val usbVerified = if (usbWritten && verifyWithoutDevOptions) {
            runCatching { gateway.read().usb == target.usb }.getOrDefault(false)
        } else {
            usbWritten
        }
        val usbRejectedWithoutDevOptions = verifyWithoutDevOptions && !usbVerified
        val success = usbVerified && runCatching {
            (!wireless || gateway.write(UsbSetting.Wireless, target.wireless)) &&
                (!dev || target.developerOptions || gateway.write(UsbSetting.DeveloperOptions, false))
        }.getOrDefault(false)
        if (success) {
            gateway.invalidateRevert()
            return UsbActionResult.Success
        }
        // Attempt every rollback write even if one fails; never report a partial write as success.
        val restored = mutableListOf<Boolean>()
        fun rollback(setting: UsbSetting, enabled: Boolean) {
            restored += runCatching { gateway.write(setting, enabled) }.getOrDefault(false)
        }
        if (dev && before.developerOptions) rollback(UsbSetting.DeveloperOptions, true)
        rollback(UsbSetting.Usb, before.usb)
        if (wireless) rollback(UsbSetting.Wireless, before.wireless)
        if (dev) rollback(UsbSetting.DeveloperOptions, before.developerOptions)
        if (usbRejectedWithoutDevOptions) {
            return UsbActionResult.UnsupportedWithoutDeveloperOptions
        }
        return if (restored.all { it }) UsbActionResult.Failed else {
            gateway.invalidateRevert()
            UsbActionResult.PartialFailure
        }
    }

    private companion object { val lock = Any() }
}
