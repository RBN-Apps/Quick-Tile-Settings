package com.rbn.qtsettings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.filters.SdkSuppress
import com.rbn.qtsettings.app.navigation.AppArea
import com.rbn.qtsettings.app.navigation.AppRailTarget
import org.junit.Test

/** Exercise both entry points in the real app without requesting privileges or changing a setting. */
@SdkSuppress(minSdkVersion = 30)
class PrivilegedNavigationInstrumentedTest : AppFlowTestFixture() {
    private fun text(id: Int) = composeTestRule.onNodeWithText(context.getString(id))

    private fun openAccessAndReturn() {
        text(R.string.privileged_access_title).performScrollTo().performClick()
        text(R.string.privileged_methods_title).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.navigate_back_desc))
            .performClick()
    }

    @Test fun sharedAccessReturnsToThePageThatOpenedIt() {
        composeTestRule.selectNavigationTarget(context, AppRailTarget.Permissions)
        openAccessAndReturn()
        text(R.string.permission_page_explanation).performScrollTo().assertIsDisplayed()

        composeTestRule.selectNavigationArea(context, AppArea.WifiScan)
        openAccessAndReturn()
        text(R.string.wifi_scan_description).performScrollTo().assertIsDisplayed()
    }
}
