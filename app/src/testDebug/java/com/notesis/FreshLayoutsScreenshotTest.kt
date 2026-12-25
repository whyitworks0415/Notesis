package com.notesis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** The parts drawn anew: the library, the functions menu and the pen's two rows, with real notes on disk. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1000dp-h700dp-land-xhdpi")
class FreshLayoutsScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun ready() {
        Onboarding.finishWelcome(app)
        Onboarding.finishHomeTips(app)
        L10n.choose(app, AppLanguage.ENGLISH)
    }

    @After fun english() = L10n.choose(app, AppLanguage.ENGLISH)

    /** A page with a few written-looking lines, so a card shows what one looks like. */
    private fun page(seed: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AColor.rgb(253, 252, 248))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f; color = AColor.rgb(40, 44, 56); strokeCap = Paint.Cap.ROUND
        }
        for (line in 0 until 9) {
            var x = 44f
            val y = 80f + line * 56f
            val end = 250f + (seed * 53 + line * 71) % 190
            while (x < end) { canvas.drawLine(x, y, x + 12f, y - 18f, pen); canvas.drawLine(x + 12f, y - 18f, x + 20f, y, pen); x += 26f }
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun library(store: NoteStore, count: Int = 9): List<String> {
        val titles = listOf("Linear algebra, week 6", "Thesis outline", "Physics lab: pendulum", "Meeting notes", "Reading list",
            "Biology: the cell", "Sketches", "Trip plan", "Korean history")
        listOf("Maths", "Science", "Personal").forEach { store.createFolder(it) }
        return titles.take(count).mapIndexed { i, title ->
            store.create(title).id.also { id ->
                store.setThumbnail(id, ByteArrayInputStream(page(i)))
                if (i == 5) store.setFolder(id, "Science")
            }
        }
    }

    private fun show(dark: Boolean = isNight(), skin: Skin = Skin.MATERIAL, content: @Composable () -> Unit) {
        val look = SkinSettings(dynamicColor = false,
            themeMode = if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT)
        compose.setContent {
            MaterialTheme(colorScheme = skinColors(lookScheme(null, skin, look), look)) {
                ProvideSkin(skin, look) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } }
            }
        }
    }

    private fun isNight() = app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun home(name: String, count: Int = 9, variant: DesignVariant = DesignVariant.FRESH) {
        val store = NoteStore(app)
        val ids = library(store, count)
        if (count > 3) listOf(ids[3], ids[1], ids[0]).forEach { RecentlyOpened.note(app, it) }
        DesignChoices.set(app, DesignArea.HOME, variant)
        show { HomeScreen(store, rememberLazyGridState(), {}, {}, {}) }
        settle()
        compose.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    /** The pictures are decoded off the main thread; wait for them rather than for Compose alone. */
    private fun settle() {
        repeat(12) { compose.waitForIdle(); Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        compose.waitForIdle()
    }

    @Test fun library() {
        home("fresh_home")
        compose.onNodeWithText("Continue writing").assertIsDisplayed()
    }

    @Test @Config(sdk = [34], qualifiers = "w700dp-h1050dp-port-night-xhdpi") fun libraryPortraitDark() {
        home("fresh_home_portrait_dark")
        compose.onNodeWithText("Continue writing").assertIsDisplayed()
    }

    @Test @Config(sdk = [34], qualifiers = "w400dp-h850dp-port-xhdpi") fun libraryPhoneKorean() {
        L10n.choose(app, AppLanguage.KOREAN)
        home("fresh_home_phone")
        compose.onNodeWithText(L10n.tr("Continue writing")).assertIsDisplayed()
    }

    @Test fun aShortLibraryHasNoBoard() {
        // Two and the guide, which a fresh install adds by itself a moment later: three, one short of a board.
        home("fresh_home_short", count = 2)
        assertEquals(0, compose.onAllNodesWithText("Continue writing").fetchSemanticsNodes().size)
    }

    @Test fun libraryAsItWas() {
        home("fresh_home_before", variant = DesignVariant.CURRENT)
        assertEquals(0, compose.onAllNodesWithText("Continue writing").fetchSemanticsNodes().size)
    }

    @Test fun functions() {
        fun a(id: String, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean = false) =
            GlassToolbarAction(label, icon, selected = on, id = id) {}
        val ids = FUNCTION_GROUPS.flatMap { it.ids }
        val icons = listOf(AppIcons.zoom, AppIcons.rotate, AppIcons.note, AppIcons.search, AppIcons.settings, AppIcons.functions)
        val actions = ids.mapIndexed { i, id -> a(id, id.replaceFirstChar(Char::uppercase), icons[i % icons.size], on = i == 1) }
        show {
            Column(Modifier.padding(24.dp).width(320.dp).background(MaterialTheme.colorScheme.surfaceContainer)
                .verticalScroll(rememberScrollState()).padding(12.dp)) {
                FunctionsCandidate(DesignVariant.FRESH, 2, EditMode.PEN, ToolbarConfig(), listOf(actions), {}, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/fresh_functions.png")
    }

    /** The two rows with one animation: caught part way, their names and pictures must stand at the same point of it. */
    @Test fun penRows() {
        show {
            PenDialog(EditMode.PEN, PenPreset(Tool.PEN, 0xFF1B1B1F.toInt(), 2.5f), false, {}, false, {}, {}, {})
        }
        compose.waitForIdle()
        compose.onNodeWithText("Setting").performClick()
        compose.waitForIdle()
        val root = { name: String -> compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$name.png") }
        root("fresh_pen_rows_rest")
        compose.mainClock.autoAdvance = false
        for (label in listOf("Fountain", "Dash")) {
            compose.onNodeWithText(label, useUnmergedTree = true).performMouseInput { if (label == "Fountain") enter(center) else moveTo(center) }
            compose.mainClock.advanceTimeBy(2_000)
            root("fresh_pen_rows_${label.take(4).trim()}")
        }
    }
}
