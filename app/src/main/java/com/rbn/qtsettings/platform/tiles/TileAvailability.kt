package com.rbn.qtsettings.platform.tiles

import android.content.Context
import com.rbn.qtsettings.R

/**
 * Which tiles this Android release can run. The manifest enables the tile services from the same
 * resources, so code and the Quick Settings editor never disagree.
 */
object TileAvailability {
    fun wireless(context: Context): Boolean = context.resources.getBoolean(R.bool.wireless_debugging_tile_supported)

    /** Android 10 has no Wi-Fi scan throttling control that Root or Shizuku could drive. */
    fun wifiScan(context: Context): Boolean = context.resources.getBoolean(R.bool.wifi_scan_tile_supported)
}
