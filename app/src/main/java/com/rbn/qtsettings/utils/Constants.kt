package com.rbn.qtsettings.utils

object Constants {
    const val PRIVATE_DNS_MODE = "private_dns_mode"
    const val PRIVATE_DNS_SPECIFIER = "private_dns_specifier" // Hostname for DNS_MODE_ON
    const val ADB_ENABLED = "adb_enabled" // USB Debugging (0 or 1)
    const val ADB_WIFI_ENABLED = "adb_wifi_enabled" // Wireless Debugging (0 or 1)
    const val DEVELOPMENT_SETTINGS_ENABLED =
        "development_settings_enabled" // Developer Options (0 or 1)

    const val DNS_MODE_OFF = "off"
    const val DNS_MODE_AUTO = "opportunistic"
    const val DNS_MODE_ON = "hostname"

    const val TILE_ONLY_DETECTION = "tile_only"
    const val BACKGROUND_DETECTION = "background"

    // Per-network DNS actions
    const val WIFI_DNS_ACTION_DEFAULT = "default"

    // Network type constants
    const val NETWORK_TYPE_WIFI = "wifi"
    const val NETWORK_TYPE_MOBILE = "mobile"
    const val NETWORK_TYPE_NONE = "none"

    // Shortcut actions
    const val ACTION_DNS_OFF = "com.rbn.qtsettings.action.DNS_OFF"
    const val ACTION_DNS_AUTO = "com.rbn.qtsettings.action.DNS_AUTO"
    const val ACTION_DNS_ADGUARD = "com.rbn.qtsettings.action.DNS_ADGUARD"
    const val ACTION_DNS_CLOUDFLARE = "com.rbn.qtsettings.action.DNS_CLOUDFLARE"
    const val ACTION_DNS_QUAD9 = "com.rbn.qtsettings.action.DNS_QUAD9"
    const val ACTION_DNS_CUSTOM = "com.rbn.qtsettings.action.DNS_CUSTOM"
    const val ACTION_USB_ON = "com.rbn.qtsettings.action.USB_ON"
    const val ACTION_USB_OFF = "com.rbn.qtsettings.action.USB_OFF"
    const val ACTION_WIFI_SCAN_THROTTLE_ON = "com.rbn.qtsettings.action.WIFI_SCAN_THROTTLE_ON"
    const val ACTION_WIFI_SCAN_THROTTLE_OFF = "com.rbn.qtsettings.action.WIFI_SCAN_THROTTLE_OFF"
    /** Only the Keep screen on tile sends this, for a locked tap; it is not a launcher shortcut. */
    const val ACTION_KEEP_SCREEN_ON_NEXT = "com.rbn.qtsettings.action.KEEP_SCREEN_ON_NEXT"
    /** Starts the timeout named by [EXTRA_KEEP_SCREEN_ON_MINUTES]. */
    const val ACTION_KEEP_SCREEN_ON_START = "com.rbn.qtsettings.action.KEEP_SCREEN_ON_START"
    const val ACTION_KEEP_SCREEN_ON_OFF = "com.rbn.qtsettings.action.KEEP_SCREEN_ON_OFF"

    // Shortcut intent extras
    const val EXTRA_DNS_ENTRY_ID = "extra_dns_entry_id"
    /** Minutes of a Keep screen on timeout, `0` for unlimited. */
    const val EXTRA_KEEP_SCREEN_ON_MINUTES = "extra_keep_screen_on_minutes"
    /** A tile tap that needs the unlock first; only this app can reach the unexported target. */
    const val EXTRA_FROM_TILE = "extra_from_tile"
}
