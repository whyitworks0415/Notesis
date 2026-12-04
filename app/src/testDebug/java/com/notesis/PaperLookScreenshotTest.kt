package com.notesis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Paper's sheets, bars, buttons and titles, light and dark, as the theme and the chrome draw them together. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w900dp-h560dp-xhdpi")
class PaperLookScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, mode: AppThemeMode) {
        val look = SkinSettings(themeMode = mode, dynamicColor = false)
        compose.setContent {
            val scheme = paperScheme(mode == AppThemeMode.DARK, false)
            MaterialTheme(colorScheme = skinColors(scheme, look, Skin.PAPER), typography = paperTypography(chromeTypography()),
                shapes = PAPER_SHAPES) {
                ProvideSkin(Skin.PAPER, look) {
                    CompositionLocalProvider(LocalMotionAllowed provides false) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                Text("Library", style = MaterialTheme.typography.headlineLarge)
                                Row(Modifier.skinMaterial(RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    listOf("Pen", "Marker", "Eraser", "Lasso", "Text").forEach { Text(it) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                    SkinSurface(Modifier.width(300.dp)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Pen settings", style = MaterialTheme.typography.titleLarge)
                                            Text("Width, colour and pressure for this pen.", style = MaterialTheme.typography.bodyMedium)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = {}) { Text("Save") }
                                                OutlinedButton(onClick = {}) { Text("Cancel") }
                                            }
                                        }
                                    }
                                    Box(Modifier.size(56.dp).skinMaterial(CircleShape), contentAlignment = Alignment.Center) { Text("+") }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun light() = shoot("paper_light", AppThemeMode.LIGHT)
    @Test fun dark() = shoot("paper_dark", AppThemeMode.DARK)
}
