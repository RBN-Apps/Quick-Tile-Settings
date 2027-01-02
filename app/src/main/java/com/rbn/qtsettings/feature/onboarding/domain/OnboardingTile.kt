package com.rbn.qtsettings.feature.onboarding.domain

/** The tiles the first run can offer to place in the quick settings panel. */
enum class OnboardingTile { Dns, Usb, WifiScan, KeepScreenOn;

    companion object {
        /** The tiles this device can run; Android 10 has no Wi-Fi scan tile to introduce or place. */
        fun available(wifiScanSupported: Boolean): List<OnboardingTile> =
            OnboardingTile.entries.filter { it != OnboardingTile.WifiScan || wifiScanSupported }
    }
}
