package com.rbn.qtsettings.feature.wireless

import android.content.SharedPreferences
import androidx.core.content.edit
import com.google.gson.annotations.SerializedName
import com.rbn.qtsettings.feature.usb.data.UsbSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WirelessSettings(
    @field:SerializedName("toggleEnable") val toggleEnable: Boolean = true,
    @field:SerializedName("toggleDisable") val toggleDisable: Boolean = true,
    @field:SerializedName("alsoHideDevOptions") val alsoHideDevOptions: Boolean = false,
    @field:SerializedName("allowWithoutDevOptions") val allowWithoutDevOptions: Boolean = false,
    @field:SerializedName("alsoToggleUsb") val alsoToggleUsb: Boolean = false,
    @field:SerializedName("enableAutoRevert") val enableAutoRevert: Boolean = false,
    @field:SerializedName("autoRevertDelaySeconds") val autoRevertDelaySeconds: Int = 5,
    // Backups already store this value in UsbSettingsBackup.wirelessRequireUnlock.
    @Transient val requireUnlock: Boolean = false
)

class WirelessSettingsStore(private val preferences: SharedPreferences) {
    private val mutableState = MutableStateFlow(read())
    val state = mutableState.asStateFlow()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        mutableState.value = read()
    }

    init { preferences.registerOnSharedPreferenceChangeListener(listener) }

    fun read() = WirelessSettings(
        toggleEnable = preferences.getBoolean("wireless_toggle_enable", true),
        toggleDisable = preferences.getBoolean("wireless_toggle_disable", true),
        alsoHideDevOptions = preferences.getBoolean("wireless_also_hide_dev_options", false),
        allowWithoutDevOptions = preferences.getBoolean("wireless_allow_without_dev_options", false),
        alsoToggleUsb = preferences.getBoolean("wireless_also_toggle_usb", false),
        enableAutoRevert = preferences.getBoolean("wireless_enable_auto_revert", false),
        autoRevertDelaySeconds = preferences.getInt("wireless_auto_revert_delay_seconds", 5),
        requireUnlock = preferences.getBoolean(UsbSettingsStore.KEY_WIRELESS_REQUIRE_UNLOCK, false)
    )

    fun update(change: (WirelessSettings) -> WirelessSettings) {
        val settings = change(read())
        preferences.edit { writeTo(this, settings) }
        mutableState.value = settings
    }

    fun writeTo(editor: SharedPreferences.Editor, settings: WirelessSettings) {
        editor.putBoolean("wireless_toggle_enable", settings.toggleEnable)
        editor.putBoolean("wireless_toggle_disable", settings.toggleDisable)
        editor.putBoolean("wireless_also_hide_dev_options", settings.alsoHideDevOptions)
        editor.putBoolean("wireless_allow_without_dev_options", settings.allowWithoutDevOptions)
        editor.putBoolean("wireless_also_toggle_usb", settings.alsoToggleUsb)
        editor.putBoolean("wireless_enable_auto_revert", settings.enableAutoRevert)
        editor.putInt("wireless_auto_revert_delay_seconds", settings.autoRevertDelaySeconds)
        editor.putBoolean(UsbSettingsStore.KEY_WIRELESS_REQUIRE_UNLOCK, settings.requireUnlock)
    }
}
