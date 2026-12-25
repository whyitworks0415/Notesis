package com.notesis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings, the pages and the agent open as one kind of panel: the same edge, header, handle and corner. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1480dp-h924dp-xhdpi")
class SideSheetScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, skin: Skin = Skin.MATERIAL, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
        val look = SkinSettings(themeMode = AppThemeMode.LIGHT, dynamicColor = false)
        compose.setContent {
            MaterialTheme(colorScheme = skinColors(lookScheme(null, look), look, skin), typography = chromeTypography()) {
                ProvideSkin(skin, look) {
                    CompositionLocalProvider(LocalMotionAllowed provides false) {
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(Color(0xFFE8E4DC), Color(0xFF7FB3E8), Color(0xFFF2B5C4))))) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun settings() = shoot("sheet_settings") {
        SettingsSidebarFrame("Settings", false, {}, {}, 420f, {}) { SettingsNote("Body", Modifier.padding(Ui.Space.l)) }
    }

    @Test fun pages() = shoot("sheet_pages") {
        SettingsSidebarFrame("Pages", false, {}, {}, SETTINGS_SIDEBAR_DEFAULT_DP, {}) { SettingsNote("Body", Modifier.padding(Ui.Space.l)) }
    }

    @Test fun agent() {
        AgentChat.open = true
        shoot("sheet_agent") { AgentSidebarHost() }
    }

    @Test fun glassmorphism() = shoot("sheet_glassmorphism", Skin.GLASSMORPHISM) {
        SettingsSidebarFrame("Settings", false, {}, {}, 420f, {}) { SettingsNote("Body", Modifier.padding(Ui.Space.l)) }
    }

    @Test fun liquidGlass() = shoot("sheet_liquid", Skin.LIQUID_GLASS) {
        SettingsSidebarFrame("Settings", false, {}, {}, 420f, {}) { SettingsNote("Body", Modifier.padding(Ui.Space.l)) }
    }

    /** The note's panel, with each part a line of text: what the tabs do, without a note behind them. */
    private class Panel {
        val open = androidx.compose.runtime.mutableStateListOf<SideSheetSlot>()
        val host = SidePanelHost({ open.toList() }, { open.remove(it) }) { slot -> open.clear(); open.add(slot) }
    }

    @After fun noPanel() { SidePanel.host = null; AgentChat.open = false }

    @Test fun aTabChangesWhatThePanelHoldsWithoutMovingIt() {
        val panel = Panel()
        SidePanel.host = panel.host
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme { ProvideSkin(SkinSettings(dynamicColor = false)) {
                CompositionLocalProvider(LocalMotionAllowed provides true) {
                    for (slot in listOf(SideSheetSlot.PAGES, SideSheetSlot.LAYERS)) SlideInSheet(slot in panel.open) { appear ->
                        SettingsSidebarFrame(slot.title, false, {}, {}, 380f, {}, appear = appear, slot = slot) {
                            Text("Body of ${slot.name}")
                            androidx.compose.runtime.SideEffect { seen = appear }
                        }
                    }
                }
            } }
        }
        compose.runOnIdle { panel.host.pick(SideSheetSlot.PAGES); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(100)
        assertTrue("it slides in", seen() < 1f)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(1f, seen())

        compose.onNodeWithText("Layers").performClick()
        compose.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        // A few frames, far short of a slide.
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Body of LAYERS").assertExists()
        compose.onNodeWithText("Body of PAGES").assertDoesNotExist()
        assertEquals(1f, seen())
    }

    private var seen: () -> Float = { 0f }

    private fun tabs(name: String, skin: Skin, slot: SideSheetSlot, width: Float = SETTINGS_SIDEBAR_DEFAULT_DP) {
        SidePanel.host = Panel().host
        shoot(name, skin) {
            SettingsSidebarFrame(slot.title, false, {}, {}, width, {}, slot = slot) { SettingsNote("Body", Modifier.padding(Ui.Space.l)) }
        }
    }

    @Test fun tabsMaterial() = tabs("side_tabs_material", Skin.MATERIAL, SideSheetSlot.PAGES)
    @Test fun tabsNarrowestInKorean() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        L10n.choose(context, AppLanguage.KOREAN)
        try { tabs("side_tabs_narrow", Skin.MATERIAL, SideSheetSlot.AGENT, SETTINGS_SIDEBAR_MIN_DP) }
        finally { L10n.choose(context, AppLanguage.ENGLISH) }
    }
    @Test fun tabsGlass() = tabs("side_tabs_glass", Skin.GLASSMORPHISM, SideSheetSlot.SETTINGS)
    @Test fun tabsLiquid() = tabs("side_tabs_liquid", Skin.LIQUID_GLASS, SideSheetSlot.LAYERS)

    @Test fun tabsWeb() {
        SidePanel.host = Panel().host
        val browser = androidx.compose.runtime.mutableStateOf<android.webkit.WebView?>(null)
        shoot("side_tabs_web") {
            Box(Modifier.align(androidx.compose.ui.Alignment.CenterEnd).width(SETTINGS_SIDEBAR_DEFAULT_DP.dp)) {
                WebPanel("about:blank", browser, 0, {}, popup = false, onTogglePopup = {}, desktop = false, onToggleDesktop = {},
                    log = mutableListOf(), showLog = false, onToggleLog = {}, onClose = {}, onFile = {}, onCaptureToChat = {})
            }
        }
    }
}
