package com.rbn.qtsettings.feature.privileged.presentation

import androidx.annotation.StringRes
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod

@StringRes
fun PrivilegedFailure.message(): Int = when (this) {
    PrivilegedFailure.SetupRequired -> R.string.privileged_failure_setup_required
    PrivilegedFailure.Unsupported -> R.string.privileged_failure_unsupported
    PrivilegedFailure.ShizukuStopped -> R.string.privileged_failure_shizuku_stopped
    PrivilegedFailure.ShizukuPermission -> R.string.privileged_failure_shizuku_permission
    PrivilegedFailure.RootDenied -> R.string.privileged_failure_root_denied
    PrivilegedFailure.ConnectionFailed -> R.string.privileged_failure_connection
    PrivilegedFailure.TimedOut -> R.string.privileged_failure_timeout
    PrivilegedFailure.VerificationFailed -> R.string.privileged_failure_not_applied
}

@get:StringRes
val PrivilegedMethod.title: Int get() = when (this) {
    PrivilegedMethod.Shizuku -> R.string.privileged_method_shizuku
    PrivilegedMethod.Root -> R.string.privileged_method_root
}
