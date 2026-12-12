package com.rbn.qtsettings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessActions
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessScreen
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessWarningCard
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedSetupCompletion
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedTileUse
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedWarningActions
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState
import com.rbn.qtsettings.feature.wifiscan.presentation.ScanThrottleAction
import com.rbn.qtsettings.feature.wifiscan.presentation.ScanThrottleScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** UI proof only: privileged access is exercised separately on a prepared emulator. */
class ScanThrottleScreenInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun node(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun node(id: Int, vararg args: Any) = compose.onNodeWithText(context.getString(id, *args))
    /** Status rows speak as one description: state label, lines and action. */
    private fun status(id: Int) = compose.onNode(hasContentDescription(context.getString(id), substring = true))

    private fun access(method: PrivilegedMethod?, failure: PrivilegedFailure? = null, verified: Boolean = false,
        checking: Boolean = false) = PrivilegedAccessState(method, checking, verified,
            failure ?: if (method == null) PrivilegedFailure.SetupRequired else null)

    @Test fun overviewTogglesOnlyVerifiedIdleState_andRoutesSettingsActions() {
        val actions = mutableListOf<ScanThrottleAction>()
        var state by mutableStateOf(ScanThrottleState(access(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped)))
        var accessOpened = false
        var shortcutsOpened = false
        compose.setContent {
            QuickTileSettingsTheme {
                ScanThrottleScreen(state, actions::add, onAccess = { accessOpened = true },
                    onShortcuts = { shortcutsOpened = true })
            }
        }
        status(R.string.wifi_scan_unknown).assertIsNotEnabled()
        node(R.string.privileged_access_title).performScrollTo().performClick()
        assertEquals(true, accessOpened)
        compose.runOnIdle {
            state = ScanThrottleState(access(PrivilegedMethod.Root, verified = true), enabled = true, busy = true)
        }
        status(R.string.wifi_scan_enabled).performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(busy = false) }
        status(R.string.wifi_scan_enabled).assertIsEnabled().performClick()
        compose.runOnIdle { state = state.copy(enabled = false) }
        status(R.string.wifi_scan_disabled).assertIsEnabled().performClick()
        node(R.string.shortcut_settings_title).performScrollTo().performClick()
        assertEquals(true, shortcutsOpened)
        node(R.string.setting_require_unlock).performScrollTo().assertIsOn().performClick()
        assertEquals(listOf(ScanThrottleAction.Toggle, ScanThrottleAction.Toggle,
            ScanThrottleAction.RequireUnlock(false)), actions)
    }

    @Test fun unavailableStatusDoesNotAnnounceTheToggleAction() {
        var state by mutableStateOf(ScanThrottleState(access(null)))
        compose.setContent { QuickTileSettingsTheme { ScanThrottleScreen(state, {}, onAccess = {}) } }
        val toggle = hasContentDescription(context.getString(R.string.wifi_scan_toggle), substring = true)
        compose.onAllNodes(toggle).assertCountEquals(0)
        compose.runOnIdle { state = ScanThrottleState(access(PrivilegedMethod.Root, verified = true), enabled = true) }
        compose.onAllNodes(toggle).assertCountEquals(1)
    }

    @Test fun accessPageExplainsOngoingAccess_andOffersOnlyTheNextStep() {
        val selected = mutableListOf<PrivilegedMethod>()
        var opened = false
        var checks = 0
        var permissionRequests = 0
        var tileOpened = false
        var state by mutableStateOf(access(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped))
        compose.setContent {
            QuickTileSettingsTheme {
                PrivilegedAccessScreen(
                    state,
                    PrivilegedAccessActions(selected::add, { checks++ }, { opened = true }, {}, { permissionRequests++ }),
                    usedBy = listOf(PrivilegedTileUse(R.string.wifi_scan_title, Icons.Default.Wifi) { tileOpened = true }))
            }
        }
        node(R.string.access_explanation).performScrollTo().assertIsDisplayed()
        status(R.string.privileged_failure_shizuku_stopped).assertIsDisplayed()
        compose.onAllNodesWithText(context.getString(R.string.access_allow_shizuku)).assertCountEquals(0)
        node(R.string.privileged_open_shizuku).performScrollTo().performClick()
        assertEquals(true, opened)
        status(R.string.privileged_status_unavailable).performClick()
        assertEquals(1, checks)
        compose.runOnIdle { state = state.copy(failure = PrivilegedFailure.ShizukuPermission) }
        node(R.string.privileged_open_shizuku).assertDoesNotExist()
        node(R.string.privileged_shizuku_guide).assertDoesNotExist()
        node(R.string.access_allow_shizuku).performScrollTo().performClick()
        assertEquals(1, permissionRequests)
        compose.runOnIdle { state = state.copy(method = PrivilegedMethod.Root, failure = PrivilegedFailure.RootDenied) }
        node(R.string.access_check_again).performScrollTo().performClick()
        assertEquals(2, checks)
        compose.runOnIdle { state = state.copy(checking = true) }
        node(R.string.access_check_again).assertDoesNotExist()
        status(R.string.privileged_status_checking).performScrollTo().assertIsNotEnabled()
        node(R.string.privileged_method_shizuku).performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(checking = false, failure = null, verified = true) }
        status(R.string.privileged_status_verified).performScrollTo().assertIsEnabled()
        node(R.string.privileged_method_shizuku).performScrollTo().performClick()
        assertEquals(listOf(PrivilegedMethod.Shizuku), selected)
        node(R.string.wifi_scan_title).performScrollTo().performClick()
        assertEquals(true, tileOpened)
    }

    @Test fun successfulSetupLeadsBackToTheTile_andOffersToAddIt() {
        var state by mutableStateOf(access(PrivilegedMethod.Root, checking = true))
        var tileAdded by mutableStateOf<Boolean?>(null)
        var backToTile = 0
        var addRequests = 0
        compose.setContent {
            QuickTileSettingsTheme {
                PrivilegedAccessScreen(state, PrivilegedAccessActions({}, {}, {}, {}, {}),
                    completion = PrivilegedSetupCompletion(R.string.wifi_scan_title, { backToTile++ },
                        { addRequests++ }, tileAdded))
            }
        }
        val tile = context.getString(R.string.wifi_scan_title)
        // Not before access is verified: nothing has been set up yet.
        node(R.string.access_back_to_tile, tile).assertDoesNotExist()
        compose.runOnIdle { state = state.copy(checking = false, verified = true) }
        node(R.string.access_back_to_tile, tile).performScrollTo().performClick()
        assertEquals(1, backToTile)
        node(R.string.access_add_tile).performScrollTo().performClick()
        assertEquals(1, addRequests)
        compose.runOnIdle { tileAdded = false }
        node(R.string.access_tile_not_added).assertIsDisplayed()
        compose.runOnIdle { tileAdded = true }
        node(R.string.access_tile_added).performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(verified = false, failure = PrivilegedFailure.RootDenied) }
        node(R.string.access_back_to_tile, tile).assertDoesNotExist()
    }

    @Test fun warningCardOffersTheActionThatFitsTheFailure() {
        var failure by mutableStateOf(PrivilegedFailure.SetupRequired)
        val calls = mutableListOf<String>()
        compose.setContent {
            QuickTileSettingsTheme {
                PrivilegedAccessWarningCard(failure, PrivilegedWarningActions(
                    onSetUp = { calls += "setup" }, onOpenShizuku = { calls += "shizuku" },
                    onRequestShizukuPermission = { calls += "permission" }, onCheck = { calls += "check" }))
            }
        }
        val expected = listOf(
            PrivilegedFailure.SetupRequired to (R.string.privileged_setup_action to "setup"),
            PrivilegedFailure.ShizukuStopped to (R.string.privileged_open_shizuku to "shizuku"),
            PrivilegedFailure.ShizukuPermission to (R.string.access_allow_shizuku to "permission"),
            PrivilegedFailure.RootDenied to (R.string.access_check_again to "check"),
            PrivilegedFailure.TimedOut to (R.string.access_check_again to "check"),
            PrivilegedFailure.VerificationFailed to (R.string.access_check_state to "check"))
        for ((reason, action) in expected) {
            compose.runOnIdle { failure = reason }
            node(action.first).performClick()
            compose.runOnIdle { assertEquals(action.second, calls.last()) }
        }
        compose.runOnIdle { failure = PrivilegedFailure.Unsupported; calls.clear() }
        node(R.string.access_unsupported_title).assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }
}
