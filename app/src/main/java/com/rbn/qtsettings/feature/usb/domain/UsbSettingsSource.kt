package com.rbn.qtsettings.feature.usb.domain

import kotlinx.coroutines.flow.StateFlow

interface UsbSettingsSource {
    val state: StateFlow<UsbSettings>
    val withoutDevOptionsUnsupported: StateFlow<Boolean>
    fun read(): UsbSettings
    fun isWithoutDevOptionsUnsupported(): Boolean
    fun setToggleEnable(value: Boolean)
    fun setToggleDisable(value: Boolean)
    fun setAlsoHideDevOptions(value: Boolean)
    fun setAllowWithoutDevOptions(value: Boolean)
    fun setAlsoDisableWirelessDebugging(value: Boolean)
    fun setEnableAutoRevert(value: Boolean)
    fun setAutoRevertDelaySeconds(value: Int)
    fun setWirelessRequireUnlock(value: Boolean)
    fun setRequireUnlock(value: Boolean)
    fun setWithoutDevOptionsUnsupported(value: Boolean)
}
