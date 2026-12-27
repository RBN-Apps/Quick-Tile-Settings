package com.rbn.qtsettings.feature.onboarding.domain

/** The tiles the first run can offer to place in the quick settings panel. */
enum class OnboardingTile { Dns, Usb, WifiScan, Wireless;

    companion object {
        fun available(wifiScanSupported: Boolean, wirelessSupported: Boolean): List<OnboardingTile> =
            entries.filter { (it != WifiScan || wifiScanSupported) && (it != Wireless || wirelessSupported) }
    }
}
