package com.rbn.qtsettings.platform.privileged

import android.content.Context
import androidx.core.content.edit
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessSettings
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod

/** Device-local setup, deliberately outside portable and Android backups. Never stores readiness. */
class AndroidPrivilegedAccessSettings(context: Context) : PrivilegedAccessSettings {
    private val preferences = context.getSharedPreferences("privileged_access", Context.MODE_PRIVATE)
    override var method: PrivilegedMethod?
        get() = PrivilegedMethod.entries.firstOrNull { it.name == preferences.getString("method", null) }
        set(value) { preferences.edit { putString("method", value?.name) } }
}
