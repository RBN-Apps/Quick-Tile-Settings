package com.rbn.qtsettings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rbn.qtsettings.app.navigation.AppArea
import com.rbn.qtsettings.platform.permissions.PermissionUtils
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke tests of the installed app's entry screen; navigation details live in the shell tests. */
@AdaptiveLayout
@RunWith(AndroidJUnit4::class)
class AppEntryFlowInstrumentedTest : AppFlowTestFixture() {

    @Test
    fun appLaunchesOnDns_andBothAreasAreReachable() {
        composeTestRule.onNodeWithText(context.getString(R.string.tab_title_dns)).assertIsDisplayed()
        composeTestRule.assertNavigationAvailable(context)

        composeTestRule.selectNavigationArea(context, AppArea.Usb)
        composeTestRule.assertNavigationAreaSelected(context, AppArea.Usb)
        composeTestRule.onNodeWithText(context.getString(R.string.tab_title_usb)).assertIsDisplayed()

        composeTestRule.selectNavigationArea(context, AppArea.Dns)
        composeTestRule.assertNavigationAreaSelected(context, AppArea.Dns)
        composeTestRule.onNodeWithText(context.getString(R.string.tab_title_dns)).assertIsDisplayed()
    }

    @Test
    @androidx.test.filters.SdkSuppress(minSdkVersion = 30)
    fun wirelessAreaExposesTheDebuggingMenusAndShortcuts() {
        composeTestRule.selectNavigationArea(context, AppArea.Wireless)
        composeTestRule.assertNavigationAreaSelected(context, AppArea.Wireless)
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.status_current_state), substring = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.button_open_developer_options)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.privileged_access_title)).assertDoesNotExist()
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.setting_require_unlock))

        composeTestRule.safeScrollToAndAssert(context.getString(R.string.usb_menu_tile))
        composeTestRule.onNodeWithText(context.getString(R.string.usb_menu_tile)).performClick()
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.shortcut_wireless_on))
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.shortcut_wireless_off))
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.navigate_back_desc)).performClick()

        composeTestRule.safeScrollToAndAssert(context.getString(R.string.usb_menu_actions))
        composeTestRule.onNodeWithText(context.getString(R.string.usb_menu_actions)).performClick()
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.setting_allow_without_dev_options))
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.wireless_also_toggle_usb))
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.navigate_back_desc)).performClick()

        composeTestRule.safeScrollToAndAssert(context.getString(R.string.usb_menu_revert))
        composeTestRule.onNodeWithText(context.getString(R.string.usb_menu_revert)).performClick()
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.setting_enable_auto_revert))
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.setting_auto_revert_delay))
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.navigate_back_desc)).performClick()

        composeTestRule.safeScrollToAndAssert(context.getString(R.string.shortcut_settings_title))
        composeTestRule.onNodeWithText(context.getString(R.string.shortcut_settings_title)).performClick()
        composeTestRule.safeScrollToAndAssert(context.getString(R.string.shortcut_wireless_on))
    }

    @Test
    fun permissionWarningCard_matchesPermission_andOpensHelpWhenMissing() {
        // Upgrade/device runs can legitimately retain this permission; a fresh CI install cannot.
        if (PermissionUtils.hasWriteSecureSettingsPermission(context)) {
            composeTestRule.onNodeWithText(context.getString(R.string.warning_permission_missing_title))
                .assertDoesNotExist()
            return
        }

        composeTestRule.safeScrollToAndAssert(context.getString(R.string.warning_permission_missing_title))
        composeTestRule.onNodeWithText(context.getString(R.string.warning_permission_missing_desc))
            .assertIsDisplayed()

        composeTestRule.onNodeWithText(context.getString(R.string.button_show_permission_help))
            .performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.permission_page_explanation))
            .assertIsDisplayed()
    }
}
