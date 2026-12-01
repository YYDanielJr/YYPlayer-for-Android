package yy.daniel.yyplayerforandroid

import android.net.Uri
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import yy.daniel.yyplayerforandroid.playback.*
import yy.daniel.yyplayerforandroid.ui.*
import yy.daniel.yyplayerforandroid.ui.theme.YYPlayerTheme

/** Production library UI, isolated test items/callbacks; no user media modified. */
class LibraryManagementUiTest {
    val compose = createComposeRule()
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(QaForegroundRule()).around(compose)
    private val songs = listOf("管理测试甲", "管理测试乙").map {
        LocalMedia(Uri.parse("content://yyplayer-u07-test/$it"), "$it.wav", MediaKind.AUDIO, "audio/wav", songTitle = it, metadataRead = true)
    }
    private var plays = 0
    private var batch: Pair<List<LocalMedia>, MusicBatchAction>? = null

    /** Mirrors the real page: header actions and tabs live outside the scrolling content. */
    private fun show() {
        compose.setContent { YYPlayerTheme {
            val page = remember { LibraryPageController() }
            HyperPage(title = "音乐", tabs = { LibraryTabs(0, {}) }, actions = {
                LibraryHeaderActions(isMusic = true, managing = page.managing, onSearch = {}, onOnline = null,
                    onSettings = {}, onImport = {}, onExitManagement = page::finish)
            }) { padding ->
                LibraryContent(MediaKind.AUDIO, page, rememberLazyListState(), rememberLazyGridState(), padding,
                    songs, PlaybackSnapshot(), emptySet(), false, false, "", {}, {}, {},
                    { plays++ }, {}, {}, 24.dp, onBatch = { items, action -> batch = items to action })
            }
        } }
    }

    @Test fun longPressSelectsWithoutPlayingAndBatchUsesBothSelections() {
        show()
        compose.onNodeWithText("管理测试甲").performTouchInput { longClick() }
        assertEquals(0, plays)
        compose.onNodeWithText("已选择 1 首").assertIsDisplayed()
        compose.onNodeWithText("管理测试乙").performClick()
        compose.onNodeWithText("已选择 2 首").assertIsDisplayed()
        compose.onNodeWithText("播放所选").performClick()
        assertEquals(songs, batch!!.first)
        assertEquals(MusicBatchAction.PLAY, batch!!.second)
        compose.onNodeWithContentDescription("添加音乐").assertIsDisplayed()
    }
    @Test fun removeNeedsExplicitConfirmationAndCancelRetainsSelection() {
        show()
        compose.onNodeWithText("管理测试甲").performTouchInput { longClick() }
        compose.onNodeWithText("全选当前列表").performClick()
        compose.onNodeWithText("从媒体库移除").performClick()
        assertNull(batch)
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("已选择 2 首").assertIsDisplayed()
        assertNull(batch)
        compose.onNodeWithText("从媒体库移除").performClick()
        compose.onNodeWithText("移除 2 首歌曲").performClick()
        assertEquals(songs, batch!!.first)
        assertEquals(MusicBatchAction.REMOVE, batch!!.second)
    }
    @Test fun accessibleMenuCanStartManagementAndExitKeepsPlaybackUntouched() {
        show()
        val anchor = compose.onNodeWithContentDescription("管理测试甲.wav 的选项")
        val right = anchor.fetchSemanticsNode().boundsInWindow.right
        anchor.performClick()
        val option = compose.onNodeWithText("多选管理").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue("Menu should open next to the tapped row", kotlin.math.abs(right - option.right) < with(compose.density) { 120.dp.toPx() })
        compose.onNodeWithText("多选管理").performClick()
        compose.onNodeWithText("已选择 1 首").assertIsDisplayed()
        compose.onNodeWithContentDescription("退出多选").performClick()
        assertNull(batch); assertEquals(0, plays)
        compose.onNodeWithContentDescription("添加音乐").assertIsDisplayed()
    }

    @Test fun glassMenuExpandsFromSongAndReleasesOverlayOnDismiss() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        show()
        val anchor = compose.onNodeWithContentDescription("管理测试甲.wav 的选项")
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        anchor.performClick()
        val fullWidth = compose.onNodeWithText("播放").assertIsDisplayed().fetchSemanticsNode().boundsInWindow.width
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("song-glass-menu").assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        try {
            anchor.performClick()
            var fraction = 0f
            for (frame in 1..40) {
                compose.mainClock.advanceTimeByFrame()
                val row = compose.onAllNodesWithText("播放").fetchSemanticsNodes().singleOrNull()
                fraction = (row?.boundsInWindow?.width ?: 0f) / fullWidth
                if (fraction in 0.32f..0.78f) break
            }
            assertTrue("Expected an intermediate menu width, got $fraction", fraction in 0.32f..0.78f)
            captureMenu("u31-menu-enter")
            compose.mainClock.advanceTimeBy(1600)
            val settled = compose.onNodeWithText("播放").assertIsDisplayed().fetchSemanticsNode().boundsInWindow.width
            assertEquals(fullWidth, settled, 1f)
            captureMenu("u31-menu-open")
        } finally { compose.mainClock.autoAdvance = true }
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("song-glass-menu").assertDoesNotExist()
        anchor.performClick()
        compose.onNodeWithText("加入歌单").performClick()
        compose.onNodeWithText("新建歌单").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        anchor.performClick()
        compose.onNodeWithText("播放").performClick()
        assertEquals(1, plays)
    }

    private fun captureMenu(name: String) {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("u07Evidence") != "true") return
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        // The Compose clock is paused. Let RenderThread present this measured frame before reading it.
        Thread.sleep(100)
        val image = instrumentation.uiAutomation.takeScreenshot()
        try {
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { image.recycle() }
    }
}
