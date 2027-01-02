package com.rbn.qtsettings.feature.usb.domain

/** Shared execution policy for UI, tile, quick actions, shortcuts, and restoration. */
class UsbActions(private val gateway: UsbSystemGateway) {
    fun read() = gateway.read()
    fun hasPermission() = gateway.hasPermission()
    fun generation() = gateway.generation()

    fun set(
        enabled: Boolean,
        toggleDeveloperOptions: Boolean,
        toggleWireless: Boolean,
        allowWithoutDeveloperOptions: Boolean = false
    ): UsbActionResult =
        synchronized(lock) {
            if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
            val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbActionResult.Failed }
            val withoutDevOptions = !toggleDeveloperOptions && !before.developerOptions
            // Developer Options guard enabling only; ADB that is already on can always be turned off.
            val turnsOff = before.usb && !enabled
            if (withoutDevOptions && !allowWithoutDeveloperOptions && !turnsOff) {
                return@synchronized UsbActionResult.DeveloperOptionsDisabled
            }
            transact(
                before = before,
                target = before.copy(
                    usb = enabled,
                    developerOptions = if (toggleDeveloperOptions) enabled else before.developerOptions,
                    wireless = if (toggleWireless) enabled else before.wireless
                ),
                dev = toggleDeveloperOptions,
                wireless = toggleWireless,
                verifyWithoutDevOptions = withoutDevOptions
            )
        }

    /** [previous] is null when Developer Options would block restoring it, so no revert is armed. */
    data class CycleResult(val result: UsbActionResult, val previous: UsbSystemState? = null, val generation: Long = 0)

    fun cycle(settings: UsbSettings): CycleResult = synchronized(lock) {
        if (!gateway.hasPermission()) return@synchronized CycleResult(UsbActionResult.PermissionMissing)
        val before = runCatching { gateway.read() }.getOrElse { return@synchronized CycleResult(UsbActionResult.Failed) }
        val enablingBlocked =
            !settings.alsoHideDevOptions && !settings.allowWithoutDevOptions && !before.developerOptions
        if (enablingBlocked && !before.usb) {
            return@synchronized CycleResult(UsbActionResult.DeveloperOptionsDisabled)
        }
        val choices = buildList {
            if (settings.toggleEnable) add(true)
            if (settings.toggleDisable) add(false)
        }
        if (choices.isEmpty()) return@synchronized CycleResult(UsbActionResult.NoCycleStates)
        val next = choices[(choices.indexOf(before.usb) + 1) % choices.size]
        CycleResult(
            set(
                enabled = next,
                toggleDeveloperOptions = settings.alsoHideDevOptions,
                toggleWireless = settings.alsoDisableWirelessDebugging,
                allowWithoutDeveloperOptions = settings.allowWithoutDevOptions
            ),
            before.takeUnless { enablingBlocked },
            gateway.generation()
        )
    }

    /** A later successful direct action always wins over a pending timer. */
    fun restore(previous: UsbSystemState, expectedGeneration: Long, settings: UsbSettings): UsbActionResult? =
        synchronized(lock) {
            if (gateway.generation() != expectedGeneration) return@synchronized null
            if (!gateway.hasPermission()) return@synchronized UsbActionResult.PermissionMissing
            val before = runCatching { gateway.read() }.getOrElse { return@synchronized UsbActionResult.Failed }
            val withoutDevOptions = !settings.alsoHideDevOptions && !before.developerOptions
            val enablingBlocked = withoutDevOptions && !settings.allowWithoutDevOptions
            val turnsOff = before.usb && !previous.usb
            if (enablingBlocked && !turnsOff) {
                return@synchronized UsbActionResult.DeveloperOptionsDisabled
            }
            val target = previous.copy(
                developerOptions = if (settings.alsoHideDevOptions) previous.usb || previous.developerOptions else before.developerOptions,
                wireless = when {
                    !settings.alsoDisableWirelessDebugging -> before.wireless
                    // The same guard: without Developer Options a revert must not turn wireless back on.
                    enablingBlocked -> previous.wireless && before.wireless
                    else -> previous.wireless
                }
            )
            transact(
                before = before,
                target = target,
                dev = settings.alsoHideDevOptions,
                wireless = settings.alsoDisableWirelessDebugging,
                verifyWithoutDevOptions = withoutDevOptions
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
