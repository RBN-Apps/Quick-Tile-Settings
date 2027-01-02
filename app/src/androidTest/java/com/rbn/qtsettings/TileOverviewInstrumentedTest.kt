package com.rbn.qtsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.dns.presentation.DnsSettingsScreen
import com.rbn.qtsettings.feature.dns.presentation.DnsSettingsState
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.presentation.KeepScreenOnOverviewScreen
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.usb.domain.UsbSystemState
import com.rbn.qtsettings.feature.usb.presentation.UsbSettingsScreen
import com.rbn.qtsettings.feature.usb.presentation.UsbSettingsState
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState
import com.rbn.qtsettings.feature.wifiscan.presentation.ScanThrottleScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The four tile overviews are one page; a row all tiles share has to be on every one of them. */
class TileOverviewInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = context.getString(id)

    private var tile by mutableStateOf(0)
    private var added by mutableStateOf<Boolean?>(null)
    private var addRequests = 0
    private var shortcutsOpened = 0

    private val overviews: List<@Composable (TileAddAction) -> Unit> = listOf(
        { DnsSettingsScreen(DnsSettingsState(hasPermission = true), {}, { shortcutsOpened++ }, it) },
        { UsbSettingsScreen(UsbSettingsState(system = UsbSystemState(true, true, false), hasPermission = true),
            {}, onShortcuts = { shortcutsOpened++ }, addTile = it) },
        { ScanThrottleScreen(ScanThrottleState(PrivilegedAccessState(PrivilegedMethod.Root, verified = true), enabled = true),
            {}, {}, onShortcuts = { shortcutsOpened++ }, addTile = it) },
        { KeepScreenOnOverviewScreen(KeepScreenOnSettings(), KeepScreenOnState(), null, {}, {}, {}, { shortcutsOpened++ }, it) }
    )

    @Test fun everyTile_offersShortcutsUnlockAndAddTile_andReportsTheAddedTile() {
        compose.setContent {
            QuickTileSettingsTheme {
                key(tile) {
                    overviews[tile](TileAddAction(added) {
                        addRequests++
                        added = true
                    })
                }
            }
        }
        overviews.indices.forEach { index ->
            compose.runOnIdle {
                tile = index
                added = null
            }
            compose.onNodeWithText(text(R.string.shortcut_settings_title)).performScrollTo().performClick()
            compose.onNodeWithText(text(R.string.setting_require_unlock)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(text(R.string.tile_add_title)).performScrollTo().performClick()
            compose.onNodeWithText(text(R.string.onboarding_tile_added)).performScrollTo().assertIsDisplayed()
            // Once Android has placed the tile there is nothing left to ask for.
            compose.onNodeWithText(text(R.string.tile_add_title)).performClick()
            compose.runOnIdle {
                assertEquals(index + 1, addRequests)
                assertEquals(index + 1, shortcutsOpened)
            }
        }
    }
}
