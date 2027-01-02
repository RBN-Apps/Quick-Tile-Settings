package com.rbn.qtsettings.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The keep-screen-on tile's own glyph for places that take an [ImageVector], such as the navigation.
 * Same path as `ic_keep_screen_on_inactive.xml`: a phone with thin bezels and a punch-hole camera.
 */
val KeepScreenOnIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "KeepScreenOn", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes("M8.25,1.5h7.5a2.75,2.75 0 0 1 2.75,2.75v15.5a2.75,2.75 0 0 1 -2.75,2.75h-7.5a2.75,2.75 0 0 1 -2.75,-2.75v-15.5a2.75,2.75 0 0 1 2.75,-2.75zM8.25,3a1.25,1.25 0 0 0 -1.25,1.25v15.5a1.25,1.25 0 0 0 1.25,1.25h7.5a1.25,1.25 0 0 0 1.25,-1.25v-15.5a1.25,1.25 0 0 0 -1.25,-1.25zM12,4.9a1,1 0 1 1 0,2a1,1 0 1 1 0,-2z"),
        fill = SolidColor(Color.Black)
    ).build()
}
