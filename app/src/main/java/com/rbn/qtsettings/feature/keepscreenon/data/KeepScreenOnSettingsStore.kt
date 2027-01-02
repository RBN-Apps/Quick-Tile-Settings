package com.rbn.qtsettings.feature.keepscreenon.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettingsSource
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnTimeoutCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lives in the shared preference file, so Android backup and the JSON backup both carry it along. */
class KeepScreenOnSettingsStore(private val preferences: SharedPreferences) : KeepScreenOnSettingsSource {
    private val mutableState = MutableStateFlow(read())
    override val state = mutableState.asStateFlow()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key.startsWith(KEY_PREFIX)) refresh()
    }
    init { preferences.registerOnSharedPreferenceChangeListener(listener) }

    /** Called when timeouts are added, removed or reordered, so their launcher shortcuts follow. */
    var onTimeoutsChanged: (() -> Unit)? = null

    override fun read(): KeepScreenOnSettings {
        val manualOrder = preferences.getBoolean(KEY_MANUAL_ORDER, false)
        return KeepScreenOnSettings(
            timeouts = KeepScreenOnTimeoutCodec.decode(preferences.getString(KEY_TIMEOUTS, null), manualOrder),
            turnOffOnLock = preferences.getBoolean(KEY_TURN_OFF_ON_LOCK, true),
            requireUnlock = preferences.getBoolean(KEY_REQUIRE_UNLOCK, false),
            manualOrder = manualOrder
        )
    }

    override fun write(settings: KeepScreenOnSettings) {
        preferences.edit { writeTo(this, settings) }
        refresh()
    }

    /** For a restore that writes every feature in one editor; call [refresh] after it is applied. */
    fun writeTo(editor: SharedPreferences.Editor, settings: KeepScreenOnSettings) {
        editor.putString(KEY_TIMEOUTS, KeepScreenOnTimeoutCodec.encode(settings.timeouts))
        editor.putBoolean(KEY_TURN_OFF_ON_LOCK, settings.turnOffOnLock)
        editor.putBoolean(KEY_REQUIRE_UNLOCK, settings.requireUnlock)
        editor.putBoolean(KEY_MANUAL_ORDER, settings.manualOrder)
    }

    fun refresh() {
        val before = mutableState.value.timeouts.map { it.duration }
        mutableState.value = read()
        if (mutableState.value.timeouts.map { it.duration } != before) onTimeoutsChanged?.invoke()
    }

    private companion object {
        const val KEY_PREFIX = "keep_screen_on_"
        const val KEY_TIMEOUTS = "keep_screen_on_timeouts_v1"
        const val KEY_TURN_OFF_ON_LOCK = "keep_screen_on_turn_off_on_lock"
        const val KEY_REQUIRE_UNLOCK = "keep_screen_on_require_unlock"
        const val KEY_MANUAL_ORDER = "keep_screen_on_manual_order"
    }
}
