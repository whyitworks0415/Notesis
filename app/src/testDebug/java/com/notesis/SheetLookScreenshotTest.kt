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

/** Each sheet look's panels, bars, buttons and titles, light and dark, as the theme and the chrome draw them together. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w900dp-h560dp-xhdpi")
class SheetLookScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, skin: Skin, mode: AppThemeMode) {
        val look = SkinSettings(themeMode = mode, dynamicColor = false)
        val sheet = skin.sheet!!
        compose.setContent {
            val scheme = sheet.schemeFor(mode == AppThemeMode.DARK, false)
            val inked = if (sheet.alwaysDark) look.copy(themeMode = AppThemeMode.DARK) else look
            MaterialTheme(colorScheme = skinColors(scheme, inked, skin), typography = sheet.type(chromeTypography()),
                shapes = sheet.shapes) {
                ProvideSkin(skin, look) {
                    CompositionLocalProvider(LocalMotionAllowed provides false) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                Text("Library · ${skin.label}", style = MaterialTheme.typography.headlineLarge)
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

    @Test fun paper() { shoot("sheet_paper_light", Skin.PAPER, AppThemeMode.LIGHT) }
    @Test fun paperDark() { shoot("sheet_paper_dark", Skin.PAPER, AppThemeMode.DARK) }
    @Test fun folio() { shoot("sheet_folio_light", Skin.FOLIO, AppThemeMode.LIGHT) }
    @Test fun folioDark() { shoot("sheet_folio_dark", Skin.FOLIO, AppThemeMode.DARK) }
    @Test fun slate() { shoot("sheet_slate_light", Skin.SLATE, AppThemeMode.LIGHT) }
    @Test fun slateDark() { shoot("sheet_slate_dark", Skin.SLATE, AppThemeMode.DARK) }
    @Test fun linen() { shoot("sheet_linen_light", Skin.LINEN, AppThemeMode.LIGHT) }
    @Test fun linenDark() { shoot("sheet_linen_dark", Skin.LINEN, AppThemeMode.DARK) }
    @Test fun noir() { shoot("sheet_noir", Skin.NOIR, AppThemeMode.LIGHT) }
}
