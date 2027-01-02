package com.rbn.qtsettings.feature.keepscreenon.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState

private val previewSettings = KeepScreenOnSettings()
private val previewSession = KeepScreenOnState(KeepScreenOnDuration.Minutes(10), endsAt = 0)

@Preview(showBackground = true, heightDp = 780)
@Preview(showBackground = true, heightDp = 900, fontScale = 1.5f, locale = "de")
@Composable
private fun KeepScreenOnOverviewPreview() = QuickTileSettingsTheme {
    KeepScreenOnOverviewScreen(previewSettings, previewSession, 9 * 60_000L + 41_000L, {}, {}, {}, {}, TileAddAction(null) {})
}

@Preview(showBackground = true, heightDp = 780)
@Preview(showBackground = true, heightDp = 780, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun KeepScreenOnTimeoutsPreview() = QuickTileSettingsTheme {
    KeepScreenOnTimeoutsScreen(previewSettings.withManualOrder(true), previewSession, {}, { true })
}

@Preview(showBackground = true, heightDp = 780)
@Composable
private fun KeepScreenOnEndingPreview() = QuickTileSettingsTheme { KeepScreenOnEndingScreen(previewSettings, {}, {}) }
