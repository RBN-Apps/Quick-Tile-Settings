package com.rbn.qtsettings.feature.shortcuts.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutConfiguration
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

internal enum class ShortcutDialog { None, Limit, FavoriteLimit, PinnedInfo, PinnedWarning }
internal data class ShortcutSettingsState(
    val configuration: ShortcutConfiguration,
    val dnsItems: List<ShortcutUiItem>,
    val usbItems: List<ShortcutUiItem> = buildUsbShortcutItems(),
    val wifiScanItems: List<ShortcutUiItem> =
        if (configuration.wifiScanSupported) buildScanThrottleShortcutItems() else emptyList(),
    val keepScreenOnItems: List<ShortcutUiItem> =
        buildKeepScreenOnShortcutItems(KeepScreenOnSettings.DEFAULT_TIMEOUTS.map { it.duration }),
    val dialog: ShortcutDialog = ShortcutDialog.None
) {
    /** Sections this device can run; Android 10 has no Wi-Fi scan section. */
    val sections: List<ShortcutSection> get() = ShortcutSection.entries
        .filter { it != ShortcutSection.WifiScan || configuration.wifiScanSupported }
}
internal sealed interface ShortcutSettingsAction {
    data class Toggle(val id: String, val enabled: Boolean) : ShortcutSettingsAction
    data class Favorite(val id: String, val enabled: Boolean) : ShortcutSettingsAction
    data class SetPinnedFallback(val enabled: Boolean) : ShortcutSettingsAction
    data class ShowDialog(val dialog: ShortcutDialog) : ShortcutSettingsAction
    data object DismissDialog : ShortcutSettingsAction
}

class ShortcutSettingsViewModel(
    private val settings: ShortcutSettings,
    providers: StateFlow<List<DnsHostnameEntry>>,
    private val saved: SavedStateHandle,
    keepScreenOn: StateFlow<KeepScreenOnSettings> = MutableStateFlow(KeepScreenOnSettings())
) : ViewModel() {
    private val dialog = saved.getStateFlow("shortcut.dialog", ShortcutDialog.None.name)
    internal val state = combine(settings.state, providers, keepScreenOn, dialog) { config, entries, keepScreenOnSettings, openDialog ->
        state(config, entries, keepScreenOnSettings, openDialog)
    }.stateIn(viewModelScope, SharingStarted.Eagerly,
        state(settings.state.value, providers.value, keepScreenOn.value, dialog.value))

    private fun state(config: ShortcutConfiguration, entries: List<DnsHostnameEntry>, keepScreenOn: KeepScreenOnSettings, openDialog: String) =
        ShortcutSettingsState(config, buildPrivateDnsShortcutItems(entries),
            keepScreenOnItems = buildKeepScreenOnShortcutItems(keepScreenOn.timeouts.map { it.duration }),
            dialog = ShortcutDialog.valueOf(openDialog))

    internal fun onAction(action: ShortcutSettingsAction) {
        when (action) {
            is ShortcutSettingsAction.Toggle -> if (!settings.setShortcutExposureEnabled(action.id, action.enabled))
                saved["shortcut.dialog"] = ShortcutDialog.Limit.name
            is ShortcutSettingsAction.Favorite -> if (!settings.setShortcutFavorite(action.id, action.enabled))
                saved["shortcut.dialog"] = ShortcutDialog.FavoriteLimit.name
            is ShortcutSettingsAction.SetPinnedFallback -> settings.setAllowPinnedShortcutsWhenDisabled(action.enabled)
            is ShortcutSettingsAction.ShowDialog -> saved["shortcut.dialog"] = action.dialog.name
            ShortcutSettingsAction.DismissDialog -> saved["shortcut.dialog"] = ShortcutDialog.None.name
        }
    }
}
