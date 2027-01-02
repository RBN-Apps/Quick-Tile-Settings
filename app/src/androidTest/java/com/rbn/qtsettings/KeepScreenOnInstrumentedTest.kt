package com.rbn.qtsettings

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnController
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettingsSource
import com.rbn.qtsettings.feature.keepscreenon.domain.keepScreenOnDurationOf
import com.rbn.qtsettings.feature.keepscreenon.domain.key
import com.rbn.qtsettings.feature.keepscreenon.domain.nextKeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.presentation.KeepScreenOnEndingScreen
import com.rbn.qtsettings.feature.keepscreenon.presentation.KeepScreenOnOverviewScreen
import com.rbn.qtsettings.feature.keepscreenon.presentation.KeepScreenOnTimeoutsScreen
import com.rbn.qtsettings.feature.keepscreenon.presentation.KeepScreenOnViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The page against the real view model and session owner; only the foreground service is replaced,
 * so these taps never hold the emulator's screen. The tile itself is checked on a device.
 */
class KeepScreenOnInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun minutes(value: Int) = text(R.string.keep_screen_on_duration_minutes, value)
    private fun status(id: Int) = compose.onNode(hasContentDescription(text(id), substring = true))
    private fun duration(minutes: Int) = checkNotNull(keepScreenOnDurationOf(minutes))
    // Same tags as the page; the constants are internal to the main source set.
    private fun actionsTag(duration: KeepScreenOnDuration) = "keep_screen_on_timeout_actions_${duration.key}"
    private fun deleteTag(duration: KeepScreenOnDuration) = "keep_screen_on_timeout_delete_${duration.key}"
    private companion object {
        const val ADD_TAG = "keep_screen_on_add_timeout"
        const val SORT_TAG = "keep_screen_on_sort_menu_button"
        const val SORT_MANUAL_TAG = "keep_screen_on_sort_manual"
        const val SORT_LENGTH_TAG = "keep_screen_on_sort_length"
    }

    private class MemorySettings : KeepScreenOnSettingsSource {
        override val state = MutableStateFlow(KeepScreenOnSettings())
        override fun read() = state.value
        override fun write(settings: KeepScreenOnSettings) { state.value = settings }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings = MemorySettings()
    private val controller = KeepScreenOnController(settings, { true }, scope, SystemClock::elapsedRealtime)
    private val viewModel = KeepScreenOnViewModel(settings, controller)

    @After fun tearDown() = scope.cancel()

    private enum class Page { Overview, Timeouts, Ending }
    private var page by mutableStateOf(Page.Overview)
    private val opened = mutableListOf<String>()

    private fun show() = compose.setContent {
        QuickTileSettingsTheme {
            val current by viewModel.settings.collectAsStateWithLifecycle()
            val session by viewModel.session.collectAsStateWithLifecycle()
            when (page) {
                Page.Overview -> KeepScreenOnOverviewScreen(current, session, session.remainingMillis(SystemClock.elapsedRealtime()),
                    viewModel::onAction, onTimeouts = { page = Page.Timeouts }, onEnding = { page = Page.Ending },
                    onShortcuts = { opened += "shortcuts" })
                Page.Timeouts -> KeepScreenOnTimeoutsScreen(current, session, viewModel::onAction, viewModel::reorder)
                Page.Ending -> KeepScreenOnEndingScreen(current, viewModel::onAction,
                    onNotificationSettings = { opened += "notifications" })
            }
        }
    }

    private fun goTo(target: Page) = compose.runOnIdle { page = target }

    @Test fun overview_offersTheCategoriesLikeTheOtherTiles() {
        show()
        compose.onNodeWithText(text(R.string.keep_screen_on_ending_on_lock_status)).assertExists()
        compose.onNodeWithText(text(R.string.shortcut_settings_title)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.setting_require_unlock)).performScrollTo().assertIsOff().performClick()
        compose.runOnIdle {
            assertEquals(listOf("shortcuts"), opened)
            assertTrue(settings.read().requireUnlock)
        }

        compose.onNodeWithText(text(R.string.keep_screen_on_menu_ending)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_turn_off_on_lock)).assertIsOn().performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_notification_settings)).performScrollTo().performClick()
        compose.runOnIdle {
            assertFalse(settings.read().turnOffOnLock)
            assertEquals(listOf("shortcuts", "notifications"), opened)
        }
        goTo(Page.Overview)
        compose.onNodeWithText(text(R.string.keep_screen_on_ending_manual_status)).assertExists()

        compose.onNodeWithText(text(R.string.keep_screen_on_menu_timeouts)).performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_cycle_title)).assertExists()
    }

    @Test fun statusRowStepsThroughTheCycleLikeTheTile() {
        show()
        status(R.string.keep_screen_on_status_off).performClick()
        compose.runOnIdle { assertEquals(KeepScreenOnDuration.Minutes(5), controller.state.value.active) }
        status(R.string.keep_screen_on_status_on).performClick()
        compose.runOnIdle { assertEquals(KeepScreenOnDuration.Minutes(10), controller.state.value.active) }

        goTo(Page.Timeouts)
        // The running timeout is marked in the list, and its menu no longer offers to start it.
        compose.onNodeWithContentDescription(text(R.string.keep_screen_on_running)).assertExists()
        compose.onNodeWithTag(actionsTag(KeepScreenOnDuration.Minutes(10))).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_running)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.keep_screen_on_start)).assertDoesNotExist()
        Espresso.pressBack()
        compose.onNodeWithTag(actionsTag(KeepScreenOnDuration.Unlimited)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_start)).performClick()

        goTo(Page.Overview)
        compose.onNodeWithText(text(R.string.keep_screen_on_status_unlimited), substring = true, useUnmergedTree = true)
            .assertExists()
        status(R.string.keep_screen_on_status_on).performClick()
        compose.runOnIdle { assertFalse(controller.state.value.isActive) }
    }

    @Test fun timeoutsCanBeAddedRemovedAndLeftOutOfTheCycle() {
        page = Page.Timeouts
        show()
        compose.onNodeWithTag(ADD_TAG).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("10")
        compose.onNodeWithText(text(R.string.keep_screen_on_timeout_duplicate_error)).assertExists()
        compose.onNodeWithText(text(R.string.keep_screen_on_add)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("90")
        compose.onNodeWithText(text(R.string.keep_screen_on_add)).assertIsEnabled().performClick()
        val ninety = text(R.string.keep_screen_on_duration_hours_minutes, 1, 30)
        compose.onNodeWithText(ninety).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            // Sorted by length, a new timeout lands in place, before unlimited.
            assertEquals(listOf(5, 10, 30, 60, 90, 0).map(::duration), settings.read().cycle)
        }

        compose.onNodeWithTag(actionsTag(KeepScreenOnDuration.Minutes(90))).performClick()
        compose.onNodeWithTag(deleteTag(KeepScreenOnDuration.Minutes(90))).performClick()
        compose.onNodeWithText(ninety).assertDoesNotExist()
        // Unlimited keeps the tile able to stay on: it can leave the cycle but not the list.
        compose.onNodeWithTag(actionsTag(KeepScreenOnDuration.Unlimited)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_start)).assertExists()
        compose.onNodeWithTag(deleteTag(KeepScreenOnDuration.Unlimited)).assertDoesNotExist()
        Espresso.pressBack()

        compose.onNodeWithText(minutes(5)).performScrollTo().performClick()
        compose.runOnIdle { assertFalse(KeepScreenOnDuration.Minutes(5) in settings.read().cycle) }
    }

    @Test fun manualOrder_movesTimeouts_andSortingByLengthPutsThemBack() {
        page = Page.Timeouts
        show()
        val moveUp = text(R.string.list_move_up)
        compose.onNodeWithText(text(R.string.keep_screen_on_manual_reorder_hint)).assertDoesNotExist()
        compose.onAllNodesWithContentDescription(text(R.string.keep_screen_on_reorder_timeout, minutes(10)))
            .assertCountEquals(0)

        compose.onNodeWithTag(SORT_TAG).performClick()
        compose.onNodeWithTag(SORT_MANUAL_TAG).performClick()
        compose.onNodeWithText(text(R.string.keep_screen_on_manual_reorder_hint)).assertExists()
        // Screen readers move a row with the handle's actions; dragging uses the same commit.
        val unlimitedHandle = compose.onNodeWithContentDescription(
            text(R.string.keep_screen_on_reorder_timeout, text(R.string.keep_screen_on_unlimited)))
        repeat(4) {
            val actions = unlimitedHandle.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            compose.runOnIdle { actions.single { it.label == moveUp }.action() }
        }
        compose.runOnIdle {
            assertTrue(settings.read().manualOrder)
            assertEquals(listOf(0, 5, 10, 30, 60).map(::duration), settings.read().cycle)
            // The tile now starts with unlimited.
            assertEquals(KeepScreenOnDuration.Unlimited, nextKeepScreenOnDuration(null, settings.read().cycle))
        }

        // A new timeout keeps the dragged order and goes to the end.
        compose.onNodeWithTag(ADD_TAG).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("2")
        compose.onNodeWithText(text(R.string.keep_screen_on_add)).performClick()
        compose.runOnIdle { assertEquals(listOf(0, 5, 10, 30, 60, 2).map(::duration), settings.read().cycle) }

        compose.onNodeWithTag(SORT_TAG).performClick()
        compose.onNodeWithTag(SORT_LENGTH_TAG).performClick()
        compose.runOnIdle {
            assertFalse(settings.read().manualOrder)
            assertEquals(listOf(2, 5, 10, 30, 60, 0).map(::duration), settings.read().cycle)
        }
        compose.onNodeWithText(text(R.string.keep_screen_on_manual_reorder_hint)).assertDoesNotExist()
    }

    @Test fun emptyCycle_warnsAndDisablesTheStatusAction() {
        compose.runOnIdle {
            settings.write(settings.read().timeouts.fold(settings.read()) { acc, t -> acc.withInCycle(t.duration, false) })
        }
        show()
        status(R.string.keep_screen_on_status_off).assertIsNotEnabled()
        goTo(Page.Timeouts)
        compose.onNodeWithText(text(R.string.keep_screen_on_no_timeouts)).performScrollTo().assertIsDisplayed()
    }
}
