package yy.daniel.yyplayerforandroid

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import yy.daniel.yyplayerforandroid.playback.*
import yy.daniel.yyplayerforandroid.ui.*
import yy.daniel.yyplayerforandroid.ui.theme.YYPlayerTheme
import java.io.File

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class VideoPlayerUiTest {
    private val compose = createComposeRule()
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(QaForegroundRule()).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val base = instrumentation.targetContext
    private val context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("v15_ui_$name", mode)
    }
    private lateinit var backend: AndroidMedia3PlaybackBackend
    private var compactLargeText by mutableStateOf(false)
    private var shortLandscape by mutableStateOf(false)
    private var landscapeVideoBounds by mutableStateOf(false)
    private var animatedSettings by mutableStateOf(false)
    @Before fun setup() {

        val file = File(context.cacheDir, "v15-ui.mp4")
        instrumentation.context.assets.open("v15-video.mp4").use { input -> file.outputStream().use(input::copyTo) }
        compose.runOnUiThread {
            backend = AndroidMedia3PlaybackBackend(context)
            backend.setVideoEngine(VideoEngine.MEDIA3)
            backend.play(listOf(LocalMedia(Uri.fromFile(file), "色彩与节奏 · 测试短片", MediaKind.VIDEO, "video/mp4")))
        }
        compose.setContent {
            val snapshot by backend.state.collectAsState()
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (compactLargeText || shortLandscape) 2f else density.fontScale)) {
                Box(if (compactLargeText) Modifier.width(360.dp).fillMaxHeight()
                    else if (shortLandscape) Modifier.fillMaxWidth().height(360.dp)
                    else if (landscapeVideoBounds) Modifier.fillMaxWidth().aspectRatio(1.5f) else Modifier.fillMaxSize()) {
                    YYPlayerTheme(ColorSchemeMode.Dark, captureGlassPage = false) {
                        VideoPlayerPage(backend, snapshot, !animatedSettings, {}, {}, true, null)
                    }
                }
            }
        }
        compose.waitUntil(15000) { backend.state.value.isPlaying }
        compose.runOnIdle { backend.exoPlayer().pause(); backend.seekTo(1000) }
        compose.waitForIdle()
    }
    @After fun teardown() { compose.runOnUiThread { backend.close() } }
    private fun openTool(label: String) {
        compose.onNodeWithContentDescription("播放工具").performClick()
        compose.onNodeWithText(label).performScrollTo().performClick()
    }
    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        Thread.sleep(300) // Wait for the hardware layer to submit the matrix to SurfaceFlinger.
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(base.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
    private fun formerBarBrightness(): Int {
        val image = instrumentation.uiAutomation.takeScreenshot()
        val x = if (image.width > image.height) image.width / 12 else image.width / 2
        val y = if (image.width > image.height) image.height / 2 else image.height / 4
        val pixel = image.getPixel(x, y)
        image.recycle()
        return android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)
    }
    @Test fun customSpeedUsesTenthsAndEightTimesWithoutChangingEngine() {
        fun awaitSpeed(expected: Float) {
            compose.waitUntil(15000) {
                compose.runOnUiThread { backend.refreshPosition() }
                kotlin.math.abs(backend.state.value.speed - expected) < .002f
            }
            compose.runOnIdle { assertNull(backend.state.value.error) }
        }
        compose.onNodeWithContentDescription("播放工具").performClick()
        compose.onNodeWithText("播放倍速").performClick()
        val slider = compose.onNodeWithContentDescription("自由调节播放倍速")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.1f) }
        awaitSpeed(.1f)
        compose.onNodeWithText("减 0.1×").assertIsNotEnabled()
        compose.onNodeWithText("加 0.1×").performClick()
        awaitSpeed(.2f)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(7.43f) }
        awaitSpeed(7.4f)
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("7.4×").performClick()
        listOf("0.5×", "1×", "1.25×", "1.5×", "2×", "3×").forEach {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(it))
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("1.25×"))
        compose.onNodeWithText("1.25×").performClick()
        awaitSpeed(1.25f)
        compose.onNodeWithContentDescription("播放工具").performClick()
        compose.onNodeWithText("播放倍速").performClick()
        compose.onNodeWithText("加 0.1×").performClick()
        awaitSpeed(1.3f)
        // Actual pointer drag and release must apply the maximum, not just update its label.
        slider.performTouchInput { swipe(center, Offset(width - 1f, center.y), durationMillis = 500) }
        awaitSpeed(8f)
        compose.runOnIdle {
            assertEquals(VideoEngine.MEDIA3, backend.state.value.videoEngine)
            assertFalse(backend.state.value.isPlaying)
            assertTrue(kotlin.math.abs(backend.state.value.positionMs - 1000L) < 200L)
        }
        compose.onNodeWithText("加 0.1×").assertIsNotEnabled()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        awaitSpeed(8f)
        compose.runOnIdle {
            backend.setSpeed(10f)
            assertEquals(8f, backend.state.value.speed, .001f)
            assertEquals(VideoEngine.MEDIA3, backend.state.value.videoEngine)
        }
        capture("v20-custom-speed")
        var token: Long? = null
        compose.runOnIdle { token = backend.beginSpeedBoost() }
        awaitSpeed(3f)
        compose.runOnIdle { backend.endSpeedBoost(token!!, 8f) }
        awaitSpeed(8f)
        compose.onNodeWithText("恢复正常速度").performScrollTo().performClick()
        awaitSpeed(1f)
    }
    @Test fun landscapeSettingsStayOnRightAndDismissWithoutChangingPlayback() {
        val player = compose.onNodeWithTag("video-player").fetchSemanticsNode().boundsInRoot
        assertTrue("测试设备应为横屏", player.width > player.height)
        compose.onNodeWithContentDescription("播放工具").performClick()
        val drawer = compose.onNodeWithTag("video-settings-drawer").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(player.right, drawer.right, 1f)
        assertTrue("抽屉只占右侧", drawer.left > player.center.x)
        compose.onNodeWithContentDescription("播放").assertDoesNotExist() // Modal accessibility.
        capture("v17-landscape-tools")
        compose.onNodeWithText("字幕与音轨").performScrollTo().performClick()
        compose.onNodeWithTag("video-settings-drawer").assertIsDisplayed()
        compose.onNodeWithText("字幕兼容性").performScrollTo().assertIsDisplayed()
        capture("v17-landscape-tracks")
        compose.onNodeWithText("完成").assertIsDisplayed().performClick()
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
        compose.onNodeWithText("1×").performClick()
        compose.onNodeWithText("1.5×").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1.5f, backend.state.value.speed, .001f) }
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
        openTool("画面与方向")
        compose.onNodeWithTag("video-settings-drawer").assertIsDisplayed()
        compose.waitForIdle()
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText("视频后端").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回上一级").assertDoesNotExist()
        compose.onNodeWithTag("video-settings-scrim").performTouchInput { click(Offset(24f, center.y)) }
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
        compose.onNodeWithContentDescription("播放").assertIsDisplayed()
        compose.runOnIdle { assertFalse(backend.state.value.isPlaying) }
    }
    @Test fun drawerBlursMovingMedia3Video() = checkMovingDrawer(VideoEngine.MEDIA3)
    @Test fun drawerBlursMovingMpvVideo() = checkMovingDrawer(VideoEngine.MPV)
    @Test fun portraitSheetBlursMovingMedia3Video() = checkMovingDrawer(VideoEngine.MEDIA3, portrait = true)
    @Test fun portraitSheetBlursMovingMpvVideo() = checkMovingDrawer(VideoEngine.MPV, portrait = true)

    private fun checkMovingDrawer(engine: VideoEngine, portrait: Boolean = false) {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 31)
        val initial = compose.onNodeWithTag("video-player").fetchSemanticsNode().boundsInWindow
        if (portrait) org.junit.Assume.assumeTrue(initial.height > initial.width)
        else if (initial.height > initial.width) compose.runOnIdle { landscapeVideoBounds = true }
        val file = File(context.cacheDir, if (portrait) "glass-video-stripes-portrait.mp4" else "glass-video-stripes.mp4")
        instrumentation.context.assets.open(file.name).use { input -> file.outputStream().use(input::copyTo) }
        compose.runOnIdle {
            backend.setVideoEngine(engine)
            backend.play(listOf(LocalMedia(Uri.fromFile(file), "动态色条", MediaKind.VIDEO, "video/mp4")))
        }
        compose.waitUntil(15000) {
            backend.state.value.let { it.videoEngine == engine && it.isPlaying && it.videoWidth == (if (portrait) 216 else 480) }
        }
        compose.runOnIdle { backend.exoPlayer().pause(); backend.seekTo(500) }
        val player = compose.onNodeWithTag("video-player").fetchSemanticsNode().boundsInWindow
        compose.onNodeWithContentDescription("播放工具").performClick()
        val tag = if (portrait) "video-settings-sheet" else "video-settings-drawer"
        val mainPanel = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        if (portrait) {
            assertTrue(mainPanel.top > player.top && mainPanel.center.y > player.center.y)
            assertEquals(player.center.x, mainPanel.center.x, 2f)
        }
        // The fixture switches from red to blue during playback. Each frame has fine vertical
        // stripes. The source must retain those stripes while the glass averages adjacent pixels.
        fun sample(blue: Boolean, drawer: androidx.compose.ui.geometry.Rect = mainPanel): Boolean {
            val image = instrumentation.uiAutomation.takeScreenshot()
            try {
                fun channels(y: Int, start: Int, end: Int) = (start until end step 2).map { x ->
                    val pixel = image.getPixel(x, y)
                    val difference = android.graphics.Color.red(pixel) - android.graphics.Color.blue(pixel)
                    if (blue) -difference else difference
                }.sorted()
                fun spread(values: List<Int>) = values[values.size * 8 / 10] - values[values.size / 5]
                // Include both sides of the former seam under the title, as well as the footer.
                val bands = listOf(.008f, .035f, .075f, .13f, .50f, .85f, .99f)
                val measurements = bands.map { fraction ->
                    val y = (drawer.top + fraction * drawer.height).toInt()
                    // Both original fixtures have the same vertical stripes from top to bottom.
                    val outside = if (portrait) channels((player.top + (drawer.top - player.top) * .6f).toInt(),
                        (player.left + player.width * .3f).toInt(), (player.left + player.width * .7f).toInt())
                    else channels(y, (player.left + (drawer.left - player.left) * .25f).toInt(),
                        (player.left + (drawer.left - player.left) * .85f).toInt())
                    // The smaller speed sheet places its sharp title at the centre of the header.
                    val span = if (drawer != mainPanel && fraction < .15f) .67f.. .85f else .4f.. .7f
                    val inside = channels(y, (drawer.left + drawer.width * span.start).toInt(),
                        (drawer.left + drawer.width * span.endInclusive).toInt())
                    Triple(spread(outside), spread(inside), inside[inside.size / 2])
                }
                val passed = measurements.all { (outside, inside, hue) -> outside > 80 && inside < outside * .18f && hue > 18 }
                android.util.Log.d("YYDrawerBlur", "$tag $engine blue=$blue outside/inside/hue $measurements")
                if (passed && portrait && drawer == mainPanel && InstrumentationRegistry.getArguments().getString("u34Evidence") == "true") {
                    val name = "u34-$engine-${if (blue) "blue" else "red"}.png"
                    File(base.getExternalFilesDir(null), name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                return passed
            } finally { image.recycle() }
        }
        compose.waitUntil(8000) { sample(blue = false) }
        compose.runOnIdle { backend.exoPlayer().play() }
        compose.waitUntil(12000) { sample(blue = true) }
        compose.runOnIdle { backend.exoPlayer().pause() }
        if (portrait) {
            compose.onNodeWithText("播放倍速").performScrollTo().performClick()
            compose.onNodeWithContentDescription("自由调节播放倍速").assertIsDisplayed()
            val speedPanel = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
            compose.waitUntil(8000) { sample(blue = true, drawer = speedPanel) }
            compose.onNodeWithText("完成").performClick()
            compose.onNodeWithTag(tag).assertDoesNotExist()
            compose.onNodeWithContentDescription("播放").assertIsDisplayed()
        }
    }
    @Test fun fingerSwipeScrollsSettingsAndHeaderReturnsToParent() {
        compose.runOnIdle { shortLandscape = true }
        compose.onNodeWithContentDescription("播放工具").performClick()
        val content = compose.onNodeWithTag("video-settings-content")
        val initialOffset = content.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        content.performTouchInput { swipeUp(durationMillis = 600) }
        val movedOffset = content.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("真实手指拖动必须滚动列表", movedOffset > initialOffset + 30f)
        repeat(12) {
            if (!compose.onNodeWithText("媒体信息").isDisplayed()) content.performTouchInput { swipeUp(durationMillis = 300) }
        }
        compose.onNodeWithText("媒体信息").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("返回上一级").assertIsDisplayed()
        capture("v18-media-back")
        compose.onNodeWithContentDescription("返回上一级").performClick()
        compose.onNodeWithText("视频后端").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回上一级").assertDoesNotExist()
        content.performTouchInput { swipeUp(durationMillis = 600) }
        val beforeDown = content.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        content.performTouchInput { swipeDown(durationMillis = 600) }
        val afterDown = content.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("反向拖动也必须滚动列表", afterDown < beforeDown)
        compose.onNodeWithText("字幕与音轨").performScrollTo().performClick()
        compose.onNodeWithContentDescription("返回上一级").assertIsDisplayed().performClick()
        compose.onNodeWithText("视频后端").assertIsDisplayed()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
    }
    @Test fun drawerSlidesFromRightAndBlocksInputWhileClosing() {
        compose.runOnIdle { animatedSettings = true }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription("播放工具").performClick()
            compose.mainClock.advanceTimeBy(64)
            val entering = compose.onNodeWithTag("video-settings-drawer").fetchSemanticsNode().boundsInRoot
            compose.mainClock.advanceTimeBy(400)
            val opened = compose.onNodeWithTag("video-settings-drawer").fetchSemanticsNode().boundsInRoot
            assertTrue("抽屉应由右边滑入", entering.left > opened.left)
            compose.onNodeWithText("完成").performClick()
            compose.mainClock.advanceTimeBy(64)
            compose.onNodeWithText("视频后端").assertDoesNotExist()
            compose.onNodeWithTag("video-settings-scrim").performTouchInput { click(Offset(24f, center.y)) }
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
            compose.runOnIdle { assertFalse(backend.state.value.isPlaying) }
        } finally { compose.mainClock.autoAdvance = true }
    }
    @Test fun settingsAdaptBetweenPortraitAndShortLandscapeAtLargeText() {
        compose.runOnIdle { compactLargeText = true }
        openTool("字幕与音轨")
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
        compose.onNodeWithText("完成").assertIsDisplayed()
        capture("v17-portrait-dialog")
        // Resize the actual content bounds while settings remain open (no global device settings).
        compose.runOnIdle { compactLargeText = false; shortLandscape = true }
        compose.onNodeWithTag("video-settings-drawer").assertIsDisplayed()
        compose.onNodeWithText("字幕兼容性").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsDisplayed()
        capture("v17-short-large-text")
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithTag("video-settings-drawer").assertDoesNotExist()
    }
    @Test fun viewportIsFullSizeAndResetReturnsAfterPinch() {
        compose.onNodeWithTag("video-reset").assertDoesNotExist()
        onView(isAssignableFrom(TextureView::class.java)).check { view, error ->
            if (error != null) throw error
            assertEquals("texture must span parent width", (view.parent as android.view.View).width, view.width)
            assertEquals("texture must span parent height", (view.parent as android.view.View).height, view.height)
        }
        capture("v15-player")
        assertTrue("原始画面边缘是黑边", formerBarBrightness() < 35)
        compose.onNodeWithTag("video-surface").performTouchInput {
            down(0, center + Offset(-50f, 0f)); down(1, center + Offset(50f, 0f))
            updatePointerTo(0, center + Offset(-110f, -25f)); updatePointerTo(1, center + Offset(110f, 25f)); move()
            up(0); up(1)
        }
        compose.onNodeWithTag("video-reset").assertIsDisplayed()
        onView(isAssignableFrom(TextureView::class.java)).check { view, error ->
            if (error != null) throw error
            val values = FloatArray(9)
            (view as TextureView).getTransform(android.graphics.Matrix()).getValues(values)
            println("V15_TRANSFORM ${values.toList()} viewport=${view.width}x${view.height}")
            assertTrue("真实视频纹理矩阵应放大", values[0] > 1.2f)
        }
        capture("v15-transformed")
        assertTrue("放大后的真实视频像素必须覆盖原黑边", formerBarBrightness() > 70)
        compose.onNodeWithTag("video-reset").performClick()
        compose.onNodeWithTag("video-reset").assertDoesNotExist()
        capture("v15-restored")
        assertTrue("还原后的画面保持原始比例", formerBarBrightness() < 35)
        openTool("锁定屏幕")
        compose.onNodeWithText("解锁").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("播放工具").assertIsDisplayed()
    }
    @Test fun subtitleAndPicturePanelsHaveRealChoices() {
        openTool("字幕与音轨")
        compose.onNodeWithText("导入字幕").assertExists()
        capture("v15-tracks")
        compose.onNodeWithText("完成").performClick()
        openTool("画面与方向")
        compose.onNodeWithText("画面比例").assertExists()
        capture("v15-picture")
    }
    @Test fun compactViewportAtTwoHundredPercentKeepsActionsReachable() {
        compose.runOnIdle { compactLargeText = true }
        compose.onNodeWithContentDescription("播放工具").assertIsDisplayed()
        compose.onNodeWithContentDescription("播放").assertIsDisplayed()
        capture("v15-large-text")
    }
}
