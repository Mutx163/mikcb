package com.mutx163.qingyu.pages.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 超级岛预览「模型」单测：把渲染层用到的纯逻辑（窗口、摘要文本、展开标题/正文/详情行）
 * 单独钉住，期望值全部手推，不依赖 Compose。
 *
 * 用 `anchored = true` 的固定锚点让窗口可预测：
 * - 课前窗口 = [anchor, anchor + 1s]
 * - 课中/下课窗口 = [anchor - 2s, anchor + 28s]
 */
class LiveIslandPreviewModelTest {

    private val anchor = 1_000_000L

    private fun info(
        nextCourseName: String? = "大学物理",
        note: String? = "带教材与习题册",
    ) = LiveIslandPreviewInfo(
        courseName = "高等数学",
        courseShortName = "高数",
        location = "三教-401",
        teacher = "张老师",
        startTime = "08:00",
        endTime = "08:45",
        note = note,
        nextCourseName = nextCourseName,
        anchorMillis = anchor,
    )

    // ── 窗口 ──

    @Test
    fun `预览窗口静态与锚定两种口径`() {
        val beforeStatic = LiveDisplayLogic.previewBeforeWindow(0L, anchored = false)
        // start = 0 + 12分37秒 = 757_000ms；end = start + 45分。
        assertEquals(757_000L, beforeStatic.startMillis)
        assertEquals(757_000L + 45 * 60 * 1000L, beforeStatic.endMillis)

        val beforeAnchored = LiveDisplayLogic.previewBeforeWindow(anchor, anchored = true)
        assertEquals(anchor, beforeAnchored.startMillis)
        assertEquals(anchor + 1_000L, beforeAnchored.endMillis)

        val endStatic = LiveDisplayLogic.previewEndWindow(0L, anchored = false)
        // start = 0 - 41分40秒 = -2_500_000ms；end = start + 45分。
        assertEquals(-2_500_000L, endStatic.startMillis)
        assertEquals(-2_500_000L + 45 * 60 * 1000L, endStatic.endMillis)

        val endAnchored = LiveDisplayLogic.previewEndWindow(anchor, anchored = true)
        assertEquals(anchor - 2_000L, endAnchored.startMillis)
        assertEquals(anchor + 28_000L, endAnchored.endMillis)
    }

    @Test
    fun `剩余毫秒计算`() {
        val window = LiveDisplayLogic.previewEndWindow(anchor, anchored = true)
        assertEquals(29_000L, LiveDisplayLogic.remainingMillis(window, nowMillis = 999_000L))
        assertEquals(1_000L, LiveDisplayLogic.millisUntilStart(LiveDisplayLogic.previewBeforeWindow(anchor, true), 999_000L))
    }

    // ── 摘要态 ──

    @Test
    fun `摘要胶囊三段拼接为课程名地点状态`() {
        val state = LiveDisplayState()
        // now = 999_000：距课前窗口开始 1s（前置 true 不显示前缀）；地点开启。
        val text = LiveDisplayLogic.islandCriticalText(
            state = state,
            stage = LivePreviewStage.BEFORE_CLASS,
            info = info(),
            nowMillis = 999_000L,
        )
        assertEquals("高数 三教-401 1秒", text)
    }

    @Test
    fun `关掉地点后摘要不含地点`() {
        val state = LiveDisplayState(showLocation = false)
        val text = LiveDisplayLogic.islandCriticalText(state, LivePreviewStage.BEFORE_CLASS, info(), 999_000L)
        assertEquals("高数 1秒", text)
    }

    @Test
    fun `课中显示倒计时用裸倒计时`() {
        val state = LiveDisplayState()
        val status = LiveDisplayLogic.statusLine(state, LivePreviewStage.DURING_CLASS, info(), 999_000L)
        // end 窗口 end = anchor + 28s = 1_028_000；now = 999_000 → 29s。
        assertEquals("29秒", status)
    }

    @Test
    fun `关倒计时时状态退化为阶段词或空`() {
        val offStageOn = LiveDisplayState(showCountdown = false, showStageText = true)
        assertEquals(
            "即将上课",
            LiveDisplayLogic.visibleStatusText(offStageOn, LivePreviewStage.BEFORE_CLASS, info(), 999_000L),
        )
        val offStageOff = LiveDisplayState(showCountdown = false, showStageText = false)
        assertEquals(
            "",
            LiveDisplayLogic.visibleStatusText(offStageOff, LivePreviewStage.BEFORE_CLASS, info(), 999_000L),
        )
    }

    @Test
    fun `前缀开关控制距上课字样`() {
        val noPrefix = LiveDisplayState(hidePrefixText = true)
        assertEquals(
            "1秒",
            LiveDisplayLogic.visibleStatusText(noPrefix, LivePreviewStage.BEFORE_CLASS, info(), 999_000L),
        )
        val withPrefix = LiveDisplayState(hidePrefixText = false)
        assertEquals(
            "距上课 1秒",
            LiveDisplayLogic.visibleStatusText(withPrefix, LivePreviewStage.BEFORE_CLASS, info(), 999_000L),
        )
    }

    @Test
    fun `岛课程名不截断且可切简称`() {
        val longInfo = LiveIslandPreviewInfo(
            courseName = "高等数学分析",
            courseShortName = null,
            location = "三教-401",
            teacher = "张老师",
            startTime = "08:00",
            endTime = "08:45",
            anchorMillis = anchor,
        )
        // 2026-11-15 口径：课名原样显示，放不下只由渲染层末尾省略，模型不再切字。
        // useShortName 但没简称 → 用全称（完整）。
        assertEquals("高等数学分析", LiveDisplayLogic.islandCourseName(LiveDisplayState(useShortName = true), longInfo))
        // 关掉简称 → 同样是完整全称。
        assertEquals("高等数学分析", LiveDisplayLogic.islandCourseName(LiveDisplayState(useShortName = false), longInfo))
        // 有简称时仍按开关切换。
        assertEquals(
            "高数",
            LiveDisplayLogic.islandCourseName(
                LiveDisplayState(useShortName = true),
                longInfo.copy(courseShortName = "高数"),
            ),
        )
        // 显示课程名关掉 → 空串。
        assertEquals("", LiveDisplayLogic.islandCourseName(LiveDisplayState(showCourseName = false), longInfo))
    }

    // ── 展开态 ──

    @Test
    fun `展开标题只放课名前缀走副标题`() {
        val state = LiveDisplayState()
        // 标题：完整课名；前缀不进标题（原来拼成「即将上课：高数」，已过期）。
        assertEquals("高数", LiveDisplayLogic.expandedTitle(state, LivePreviewStage.BEFORE_CLASS, info()))
        // 前缀改由副标题承接，复用既有阶段串（无冒号）。
        assertEquals("即将上课", LiveDisplayLogic.expandedSubtitle(LivePreviewStage.BEFORE_CLASS))
        assertEquals("下课提醒", LiveDisplayLogic.expandedSubtitle(LivePreviewStage.BEFORE_END))
        // 课中：标题只有课名，副标题为空（与真通知一致）。
        assertEquals("高数", LiveDisplayLogic.expandedTitle(state, LivePreviewStage.DURING_CLASS, info()))
        assertEquals("", LiveDisplayLogic.expandedSubtitle(LivePreviewStage.DURING_CLASS))
    }

    @Test
    fun `展开标题放完整课名不截断`() {
        val longInfo = LiveIslandPreviewInfo(
            courseName = "马克思主义基本原理概论",
            courseShortName = null,
            location = "三教-401",
            teacher = "张老师",
            startTime = "08:00",
            endTime = "08:45",
            anchorMillis = anchor,
        )
        // 2026-11-15：模型不再拼 ".."、不再切 8 字；省略由渲染层 `maxLines = 1 + Ellipsis` 负责。
        // 原断言「马克思主义基本原..」断言的是被删掉的手写截断内核，不是被削弱的判据。
        assertEquals(
            "马克思主义基本原理概论",
            LiveDisplayLogic.titleCourseName(LiveDisplayState(useShortName = false), longInfo),
        )
        // 括号内容不许删、不许劈开：整串原样返回。
        val bracketed = longInfo.copy(courseName = "人工智能(AIGC)")
        assertEquals(
            "人工智能(AIGC)",
            LiveDisplayLogic.titleCourseName(LiveDisplayState(useShortName = false), bracketed),
        )
    }

    @Test
    fun `展开正文课前为状态时间地点教师四段`() {
        val state = LiveDisplayState()
        val summary = LiveDisplayLogic.expandedSummaryLine(state, LivePreviewStage.BEFORE_CLASS, info(), 999_000L)
        assertEquals("1秒 · 08:00 - 08:45 · 三教-401 · 张老师", summary)
    }

    @Test
    fun `展开正文课中带进度只剩倒计时与地点`() {
        val state = LiveDisplayState()
        val summary = LiveDisplayLogic.expandedSummaryLine(state, LivePreviewStage.DURING_CLASS, info(), 999_000L)
        assertEquals("29秒 · 三教-401", summary)
    }

    @Test
    fun `课前默认展开详情六行`() {
        val state = LiveDisplayState()
        val lines = LiveDisplayLogic.expandedDetailLines(state, LivePreviewStage.BEFORE_CLASS, info(), 999_000L)
        assertEquals(
            listOf(
                LiveDetailLine("时间：08:00 - 08:45"),
                LiveDetailLine("地点：三教-401"),
                LiveDetailLine("教师：张老师"),
                LiveDetailLine("简称：高数"),
                LiveDetailLine("下一节：大学物理"),
                LiveDetailLine("备注：带教材与习题册"),
            ),
            lines,
        )
    }

    @Test
    fun `课中默认展开详情含两行进度`() {
        val state = LiveDisplayState()
        val lines = LiveDisplayLogic.expandedDetailLines(state, LivePreviewStage.DURING_CLASS, info(), 999_000L)
        assertEquals(8, lines.size)
        assertEquals(LiveDetailLine("下一节点：下课提醒"), lines[0])
        assertEquals(LiveDetailLine("整节下课：29秒"), lines[1])
    }

    @Test
    fun `缺失字段显示占位且标记 unfilled`() {
        val state = LiveDisplayState()
        val lines = LiveDisplayLogic.expandedDetailLines(
            state,
            LivePreviewStage.BEFORE_CLASS,
            info(nextCourseName = null, note = null),
            999_000L,
        )
        // 下一节 / 备注各为占位行。
        assertEquals(LiveDetailLine("下一节：无", unfilled = true), lines[4])
        assertEquals(LiveDetailLine("备注：无", unfilled = true), lines[5])
    }

    @Test
    fun `全部隐藏时详情为空`() {
        val state = LiveDisplayState(expandedDetailFields = emptyList())
        val lines = LiveDisplayLogic.expandedDetailLines(state, LivePreviewStage.BEFORE_CLASS, info(), 999_000L)
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `阶段文案与阶段列表`() {
        assertEquals("即将上课", LiveDisplayLogic.stageWord(LivePreviewStage.BEFORE_CLASS))
        assertEquals("上课中", LiveDisplayLogic.stageWord(LivePreviewStage.DURING_CLASS))
        assertEquals("下课提醒", LiveDisplayLogic.stageWord(LivePreviewStage.BEFORE_END))
        assertEquals(listOf(LivePreviewStage.BEFORE_CLASS), LiveDisplayLogic.stagesFor(forDuringEnd = false))
        assertEquals(
            listOf(LivePreviewStage.DURING_CLASS, LivePreviewStage.BEFORE_END),
            LiveDisplayLogic.stagesFor(forDuringEnd = true),
        )
    }

    @Test
    fun `简称等于全名时不单独出行`() {
        val sameName = LiveIslandPreviewInfo(
            courseName = "高数",
            courseShortName = "高数",
            location = "三教-401",
            teacher = "张老师",
            startTime = "08:00",
            endTime = "08:45",
            anchorMillis = anchor,
        )
        assertEquals(null, LiveDisplayLogic.shortNameLabel(sameName))
        val lines = LiveDisplayLogic.expandedDetailLines(LiveDisplayState(), LivePreviewStage.BEFORE_CLASS, sameName, 999_000L)
        assertFalse(lines.any { it.text.startsWith("简称：") })
    }

    @Test
    fun `真实课程窗口优先于演示窗口`() {
        val start = 1_000_000L
        val end = start + 45 * 60 * 1000L
        val real = LiveIslandPreviewInfo(
            courseName = "高等数学",
            courseShortName = "高数",
            location = "三教-401",
            teacher = "张老师",
            startTime = "08:10",
            endTime = "09:50",
            startMillis = start,
            endMillis = end,
            moment = LivePreviewMoment.IN_CLASS,
        )
        val nowMillis = start + 30 * 60 * 1000L

        val window = LiveDisplayLogic.previewWindowFor(real, LivePreviewStage.DURING_CLASS, nowMillis)
        assertEquals(start, window.startMillis)
        assertEquals(end, window.endMillis)
        // 默认 SMART + hidePrefixText：剩余 15 分钟 →「15分钟」。
        assertEquals(
            "15分钟",
            LiveDisplayLogic.statusLine(LiveDisplayState(), LivePreviewStage.DURING_CLASS, real, nowMillis),
        )
        // 课前按真实开始时刻倒数：距上课 10 分钟。
        assertEquals(
            "10分钟",
            LiveDisplayLogic.statusLine(
                LiveDisplayState(),
                LivePreviewStage.BEFORE_CLASS,
                real,
                start - 10 * 60 * 1000L,
            ),
        )
    }

    @Test
    fun `速览锚点优先于真实课程窗口`() {
        val real = LiveIslandPreviewInfo(
            courseName = "高等数学",
            location = "三教-401",
            teacher = "张老师",
            startTime = "08:10",
            endTime = "09:50",
            anchorMillis = anchor,
            startMillis = 1L,
            endMillis = 2L,
        )
        val window = LiveDisplayLogic.previewWindowFor(real, LivePreviewStage.DURING_CLASS, 999_000L)
        assertEquals(anchor - 2_000L, window.startMillis)
        assertEquals(anchor + 28_000L, window.endMillis)
    }

    @Test
    fun `编辑页没有真实课程时用示例预览各阶段`() {
        val state = LiveDisplayState(promoteDuringClass = true, endSecondsCountdownThreshold = 45)
        val preview = LiveDisplayLogic.settingsPreviewInfo(course = null, state = state)

        assertEquals(DisplaySettingsStrings.sampleCourse.text, preview.courseName)
        assertEquals(listOf(LivePreviewStage.BEFORE_CLASS), LiveDisplayLogic.stagesFor(false, preview.moment))
        assertEquals(
            listOf(LivePreviewStage.DURING_CLASS, LivePreviewStage.BEFORE_END),
            LiveDisplayLogic.stagesFor(true, preview.moment),
        )
        assertTrue(preview.promoteDuringClass)
        assertEquals(45, preview.endSecondsCountdownThresholdSeconds)
    }

    @Test
    fun `编辑页优先预览真实课程`() {
        val course = info().copy(
            courseName = "自选课程",
            moment = LivePreviewMoment.BETWEEN_CLASSES,
            startMillis = 2_000_000L,
            endMillis = 4_700_000L,
        )
        val state = LiveDisplayState(promoteDuringClass = true, endSecondsCountdownThreshold = 45)

        assertEquals(
            course.copy(promoteDuringClass = true, endSecondsCountdownThresholdSeconds = 45),
            LiveDisplayLogic.settingsPreviewInfo(course, state),
        )
    }

    @Test
    fun `真实课堂时刻决定预览阶段`() {
        assertEquals(
            listOf(LivePreviewStage.DURING_CLASS, LivePreviewStage.BEFORE_END),
            LiveDisplayLogic.stagesFor(forDuringEnd = false, moment = LivePreviewMoment.IN_CLASS),
        )
        assertEquals(
            listOf(LivePreviewStage.BEFORE_CLASS),
            LiveDisplayLogic.stagesFor(forDuringEnd = true, moment = LivePreviewMoment.BETWEEN_CLASSES),
        )
        assertTrue(
            LiveDisplayLogic.stagesFor(forDuringEnd = true, moment = LivePreviewMoment.NO_COURSE).isEmpty(),
        )
        // 内置示例按编辑页类型选择阶段。
        assertEquals(
            LiveDisplayLogic.stagesFor(forDuringEnd = true),
            LiveDisplayLogic.stagesFor(forDuringEnd = true, moment = null),
        )
    }
}
