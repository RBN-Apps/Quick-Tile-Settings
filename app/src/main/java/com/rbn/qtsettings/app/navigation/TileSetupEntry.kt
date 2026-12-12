package com.rbn.qtsettings.app.navigation

import android.content.Intent

/**
 * Set by a privileged tile whose access is missing or failing: the app opens the shared access page
 * on top of the tile's area instead of the tile's overview. Navigation only, so an exported entry
 * point accepting it from anyone grants nothing.
 */
const val EXTRA_OPEN_ACCESS_SETUP = "com.rbn.qtsettings.extra.OPEN_ACCESS_SETUP"

fun Intent.opensAccessSetup(): Boolean = getBooleanExtra(EXTRA_OPEN_ACCESS_SETUP, false)
