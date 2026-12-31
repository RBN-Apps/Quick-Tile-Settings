package com.rbn.qtsettings.feature.usb.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.usb.domain.UsbActionResult
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.feature.usb.domain.UsbSettings
import com.rbn.qtsettings.feature.usb.domain.UsbSettingsSource
import com.rbn.qtsettings.feature.usb.domain.UsbWithoutDevOptionsSupport
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class UsbSettingsViewModel(
    private val store: UsbSettingsSource,
    private val actions: UsbActions,
    private val autoRevert: UsbAutoRevert
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        UsbSettingsState(
            settings = store.read(),
            withoutDevOptionsUnsupported = store.isWithoutDevOptionsUnsupported()
        )
    )
    val state = mutableState.asStateFlow()
    private val messages = Channel<Int>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()
    init {
        refresh()
        viewModelScope.launch { store.state.collect { settings -> mutableState.update { it.copy(settings = settings) } } }
        viewModelScope.launch {
            store.withoutDevOptionsUnsupported.collect { unsupported ->
                mutableState.update { it.copy(withoutDevOptionsUnsupported = unsupported) }
            }
        }
    }
    fun refresh() {
        val system = actions.read()
        if (system.developerOptions && store.isWithoutDevOptionsUnsupported()) {
            store.setWithoutDevOptionsUnsupported(false)
        }
        mutableState.update {
            it.copy(
                system = system,
                hasPermission = actions.hasPermission(),
                settings = store.read(),
                withoutDevOptionsUnsupported = store.isWithoutDevOptionsUnsupported(),
                showEnableDevOptionsSuggestion = if (system.developerOptions) false else it.showEnableDevOptionsSuggestion
            )
        }
    }
    fun onAction(action: UsbSettingsAction) {
        when (action) {
            is UsbSettingsAction.ToggleEnable -> store.setToggleEnable(action.value)
            is UsbSettingsAction.ToggleDisable -> store.setToggleDisable(action.value)
            is UsbSettingsAction.AlsoHideDevOptions -> {
                store.setAlsoHideDevOptions(action.value)
                if (action.value) {
                    mutableState.update { it.copy(showEnableDevOptionsSuggestion = false) }
                }
            }
            is UsbSettingsAction.AllowWithoutDevOptions -> {
                store.setAllowWithoutDevOptions(action.value)
                if (action.value) {
                    when (actions.probeWithoutDeveloperOptions()) {
                        UsbWithoutDevOptionsSupport.Unsupported -> {
                            store.setWithoutDevOptionsUnsupported(true)
                            mutableState.update { it.copy(showEnableDevOptionsSuggestion = true) }
                        }
                        UsbWithoutDevOptionsSupport.Supported -> {
                            store.setWithoutDevOptionsUnsupported(false)
                        }
                        UsbWithoutDevOptionsSupport.Unknown -> Unit
                    }
                } else {
                    mutableState.update { it.copy(showEnableDevOptionsSuggestion = false) }
                }
            }
            is UsbSettingsAction.AlsoDisableWirelessDebugging -> store.setAlsoDisableWirelessDebugging(action.value)
            is UsbSettingsAction.EnableAutoRevert -> store.setEnableAutoRevert(action.value)
            is UsbSettingsAction.AutoRevertDelaySeconds -> store.setAutoRevertDelaySeconds(action.value)
            is UsbSettingsAction.WirelessRequireUnlock -> store.setWirelessRequireUnlock(action.value)
            is UsbSettingsAction.RequireUnlock -> store.setRequireUnlock(action.value)
            is UsbSettingsAction.SetActive -> {
                val settings = store.read()
                val result = actions.set(
                    enabled = action.enabled,
                    toggleDeveloperOptions = settings.alsoHideDevOptions,
                    toggleWireless = settings.alsoDisableWirelessDebugging,
                    allowWithoutDeveloperOptions = settings.allowWithoutDevOptions
                )
                handleActionOutcome(result)
                messages.trySend(when (result) {
                    UsbActionResult.Success -> if (action.enabled) R.string.shortcut_toast_usb_on else R.string.shortcut_toast_usb_off
                    else -> errorFor(result)
                })
            }
            UsbSettingsAction.ToggleWireless -> {
                val result = autoRevert.toggleWireless()
                if (result != UsbActionResult.Success) messages.trySend(errorFor(result))
            }
            UsbSettingsAction.Cycle -> {
                val settings = store.read()
                val cycle = actions.cycle(settings)
                handleActionOutcome(cycle.result)
                messages.trySend(if (cycle.result == UsbActionResult.Success) {
                    armRevert(settings, cycle)
                    if (actions.read().isActive(settings)) R.string.shortcut_toast_usb_on else R.string.shortcut_toast_usb_off
                } else errorFor(cycle.result))
            }
            UsbSettingsAction.EnableDeveloperOptions -> {
                val result = actions.enableDeveloperOptions()
                mutableState.update { it.copy(showEnableDevOptionsSuggestion = false) }
                if (result == UsbActionResult.Success) {
                    store.setAllowWithoutDevOptions(false)
                    store.setWithoutDevOptionsUnsupported(false)
                    messages.trySend(R.string.toast_developer_options_enabled)
                } else {
                    messages.trySend(errorFor(result))
                }
            }
            UsbSettingsAction.DismissEnableDevOptionsSuggestion -> {
                mutableState.update { it.copy(showEnableDevOptionsSuggestion = false) }
            }
        }
        refresh()
    }

    private fun handleActionOutcome(result: UsbActionResult) {
        when (result) {
            UsbActionResult.UnsupportedWithoutDeveloperOptions -> {
                store.setWithoutDevOptionsUnsupported(true)
                mutableState.update { it.copy(showEnableDevOptionsSuggestion = true) }
            }
            UsbActionResult.Success -> {
                if (store.isWithoutDevOptionsUnsupported()) {
                    store.setWithoutDevOptionsUnsupported(false)
                }
                mutableState.update { it.copy(showEnableDevOptionsSuggestion = false) }
            }
            else -> Unit
        }
    }

    /** The tile's revert is process-wide, so an in-app cycle gets exactly the same one. */
    private fun armRevert(settings: UsbSettings, cycle: UsbActions.CycleResult) {
        val previous = cycle.previous ?: return
        if (settings.enableAutoRevert && settings.autoRevertDelaySeconds > 0) {
            autoRevert.schedule(previous, cycle.generation, settings.autoRevertDelaySeconds, store::read) { restored, _ ->
                if (restored == UsbActionResult.UnsupportedWithoutDeveloperOptions) handleActionOutcome(restored)
                refresh()
            }
        } else {
            autoRevert.cancel()
        }
    }

    private fun errorFor(result: UsbActionResult) = when (result) {
        UsbActionResult.PermissionMissing -> R.string.toast_permission_not_granted_adb
        UsbActionResult.DeveloperOptionsDisabled -> R.string.toast_developer_options_disabled
        UsbActionResult.UnsupportedWithoutDeveloperOptions -> R.string.toast_usb_without_dev_options_unsupported
        UsbActionResult.NoCycleStates -> R.string.toast_no_states_enabled_usb
        else -> R.string.toast_error_saving_settings
    }
}
