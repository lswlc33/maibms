package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class TopNoticeLayoutTest {
    @Test fun connectionNoticeDoesNotInsertRowsOrChangeScrollPosition() = runBlocking {
        val previousScale = uiScaleState.value
        try {
            setUiScale(1f)
            for (scale in listOf(.7f, .85f, 1f, 1.15f, 1.3f)) {
                val density = 3f * scale
                val scroll = ScrollState(0)
                var visible by mutableStateOf(false)
                var actionCalls = 0
                val scene = ImageComposeScene(width = 1156, height = 2510, density = Density(density), coroutineContext = Dispatchers.Unconfined) {
                    BmsTheme(darkTheme = false) {
                        CouiPageScaffold(
                            title = "顶部提示回归",
                            topBarStyle = CouiTopBarStyle.Small,
                            topNotice = {
                                if (visible) InfoBanner(
                                    "未连接设备 · 连接后自动读取", kind = "warn",
                                    action = "连接设备", onAction = { actionCalls++ },
                                )
                            },
                        ) { page ->
                            Column(Modifier.fillMaxSize().verticalScroll(scroll)
                                .padding(page.contentPadding).testTag("notice-test-scroll")) {
                                repeat(50) { index ->
                                    Text("设备项目 $index", Modifier.fillMaxWidth().height(48.dp).testTag("notice-row-$index"))
                                }
                            }
                        }
                    }
                }
                try {
                    var time = 0L
                    fun settle() = repeat(12) { time += 16_000_000L; scene.render(time).close() }
                    fun SemanticsNode.descendants(): Sequence<SemanticsNode> =
                        sequenceOf(this) + children.asSequence().flatMap { it.descendants() }
                    fun nodes() = scene.semanticsOwners.asSequence().flatMap { it.unmergedRootSemanticsNode.descendants() }
                    fun tagged(tag: String) = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
                    settle()
                    assertEquals(0, scroll.value, "Entering a page must start at the top: scale=$scale")
                    scroll.scrollTo((240f * density).roundToInt())
                    settle()
                    val savedOffset = scroll.value
                    val rowHeight = tagged("notice-row-8").size.height
                    val rowTop = tagged("notice-row-8").positionInWindow.y
                    val oldViewportTop = tagged("page-scroll-viewport").positionInWindow.y
                    val scrollBefore = tagged("notice-test-scroll")
                    visible = true
                    settle()
                    val notice = tagged("page-top-notice")
                    val viewport = tagged("page-scroll-viewport")
                    assertEquals(savedOffset, scroll.value, "Showing a notice must not change scroll offset: scale=$scale")
                    assertEquals(50, nodes().count { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("notice-row-") == true })
                    assertEquals(rowHeight, tagged("notice-row-8").size.height)
                    assertTrue(notice.size.height > 0 && notice.boundsInWindow.bottom <= viewport.boundsInWindow.top + 1f)
                    assertTrue(abs((tagged("notice-row-8").positionInWindow.y - rowTop) -
                        (viewport.positionInWindow.y - oldViewportTop)) <= 1f, "Only the viewport may move; rows must not be inserted")
                    assertTrue(notice.id !in tagged("notice-test-scroll").descendants().map { it.id }.toSet())
                    assertEquals(scrollBefore.id, tagged("notice-test-scroll").id, "Keep the existing scroll node")
                    val action = notice.descendants().first { node ->
                        node.config.getOrNull(SemanticsActions.OnClick)?.action != null
                    }
                    assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals(1, actionCalls)
                    val noticeTopBeforeScroll = notice.positionInWindow.y
                    scroll.scrollTo(savedOffset + (60f * density).roundToInt())
                    settle()
                    val movedOffset = scroll.value
                    val pinnedTop = tagged("page-top-notice").positionInWindow.y
                    assertTrue(abs(noticeTopBeforeScroll - pinnedTop) <= 1f, "The notice must not scroll with rows")
                    visible = false
                    settle()
                    assertEquals(movedOffset, scroll.value, "Hiding a notice must not change scroll offset: scale=$scale")
                    assertEquals(0, tagged("page-top-notice").size.height)
                } finally { scene.close() }
            }
        } finally { setUiScale(previousScale) }
    }
}
