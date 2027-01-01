package com.mutx163.qingyu.pages.topbar

import com.mutx163.qingyu.testutil.stripKotlinComments
import com.mutx163.qingyu.testutil.SourceSlice
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 顶栏动作与返回键共用玻璃圆底。仅核对顶栏槽，跳过官方展示页、文字按钮和卡片内的同名参数。 */
class TopBarActionGlassGuardTest {

    /**
     * 一颗动作键该长什么样。
     *
     * 两种形态：
     * - **图标键**：[icon] 非空，钉图标语义 + 无障碍文案；
     * - **内容槽键**（加载中 / 导出中换转圈的）：`icon = null`，只钉无障碍文案，不要求图标
     *   （那种键按下时画的是转圈，`icon` 参数只是共享件的必填位，钉它没有意义）。
     */
    data class ExpectedAction(
        val icon: String?,
        val contentDescription: String,
        val usesContentSlot: Boolean = icon == null,
    ) {
        override fun toString(): String =
            if (usesContentSlot) "(内容槽) / $contentDescription" else "$icon / $contentDescription"
    }

    /**
     * 已完成批次：文件 → **按源码顺序**的每一颗动作键。
     *
     * 为什么逐颗钉：文件级合计计数对「同文件删一颗、别处加一颗」是瞎的；
     * 图标名与无障碍文案对「换成别的图标」「`contentDescription = null`」也是瞎的
     * （2026-11-05 成员三 复核抓到的假绿点）。
     */
    private val expectedActions: Map<String, List<ExpectedAction>> = mapOf(
        "pages/about/AboutUpdatePage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Tune.toImageVector()", "AboutUpdatePageStrings.advancedOptionsTitle"),
        ),
        "pages/course/AddCoursePage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Ok.toImageVector()", "AddCourseStrings.saveAction.text"),
            ExpectedAction(null, "AddCourseStrings.moreActionsTooltip.text"),
        ),
        "pages/course/CourseOverviewPage.kt" to listOf(
            ExpectedAction(null, "CourseOverviewStrings.sortAction.text"),
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "CourseOverviewStrings.addNewCourseTooltip.text"),
        ),
        "pages/diagnostics/LiveDiagnosticsLogPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Tune.toImageVector()", "DiagnosticsStrings.diagnosticsDisplayOptionsTitle.text"),
            ExpectedAction("MiuixIcons.Symbol.Copy.toImageVector()", "DiagnosticsStrings.appLogsCopyAction.text"),
            // 导出中换成转圈 ⇒ 内容槽；只钉文案。
            ExpectedAction(null, "DiagnosticsStrings.appLogsExportAction.text"),
            // 清空中换成转圈 ⇒ 内容槽；只钉文案。
            ExpectedAction(null, "DiagnosticsStrings.appLogsClearAction.text"),
        ),
        "pages/diagnostics/MemoryStatsPage.kt" to listOf(
            // 加载中换成转圈 ⇒ 内容槽；只钉文案。
            ExpectedAction(null, "MemoryStatsStrings.refreshTooltip"),
            ExpectedAction("MiuixIcons.Symbol.Copy.toImageVector()", "MemoryStatsStrings.copyJsonTooltip"),
        ),
        "pages/diagnostics/PerfReportPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Refresh.toImageVector()", "PerfReportStrings.refreshTooltip"),
            ExpectedAction("MiuixIcons.Symbol.Download.toImageVector()", "PerfReportStrings.exportTooltip"),
        ),
        "pages/exam/AddExamPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Delete.toImageVector()", "ExamStrings.deleteExam.text"),
            ExpectedAction("MiuixIcons.Symbol.Ok.toImageVector()", "ExamStrings.saveExam.text"),
        ),
        "pages/schedule/AddScheduleItemPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Delete.toImageVector()", "ScheduleStrings.deleteAction.text"),
            ExpectedAction("MiuixIcons.Symbol.Ok.toImageVector()", "ScheduleStrings.saveAction.text"),
        ),
        "pages/schedule/ScheduleDateRulePage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "ScheduleStrings.scheduleDateRuleAdd.text"),
        ),
        "pages/schedule/ScheduleListPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "ScheduleStrings.addScheduleAction.text"),
        ),
        "pages/task/AddTaskPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Delete.toImageVector()", "TaskStrings.taskDelete"),
            ExpectedAction("MiuixIcons.Symbol.Ok.toImageVector()", "TaskStrings.saveTask"),
        ),
        "pages/task/TaskListPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "TaskStrings.addTask"),
        ),
        "pages/timetable/TimetableProfilesPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "TimetableStrings.createTimetableTooltip.text"),
        ),
        "pages/time_scheme/LocationTimeMatchPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "model.createGroupLabel"),
        ),
        "pages/time_scheme/TimeSchemeManagementPage.kt" to listOf(
            ExpectedAction("MiuixIcons.Symbol.Add.toImageVector()", "model.newSchemeTooltip"),
        ),
    )

    /**
     * 待迁移：文件 → **允许保留的裸 `IconButton` 颗数**（精确值，不是「>0 就行」）。
     *
     * 迁移条件清掉后**必须删掉对应行**；颗数变了必须同步改数字（过期必红）。
     */
    private val pending: Map<String, Int> = mapOf(
        // 别的成员正在改这些文件：落完再换。
        "pages/exam/ExamListPage.kt" to 1,
        "pages/statistics/CourseStatisticsPage.kt" to 2,
        "pages/settings/SettingsPageRenderers.kt" to 1,
        "pages/settings/BingGalleryHost.kt" to 1,
        // 导入域（教务仓库）多人并行，先不碰。
        "pages/import/warehouse/WarehouseCourseImportPage.kt" to 1,
        "pages/import/warehouse/WarehouseCustomDebugPage.kt" to 1,
        "pages/import/warehouse/WarehouseSchoolAdaptersPage.kt" to 1,
        "pages/import/warehouse/WarehouseWebLoginPage.kt" to 4,
    )

    /**
     * 待迁移（**返回键槽**）：文件 → 允许保留的裸 `IconButton` 颗数。
     *
     * 这些是手拼 `TopAppBar` 的页：`navigationIcon` 里写的是裸
     * `IconButton { Icon(MiuixIcons.ChevronBackward) }`。现在没换是因为换过去在门控为
     * `false` 时渲染结果完全一样（视觉零收益），真正该做的是随「迁到共享骨架」一起拿到
     * 采样源（成员七 的 B 组迁移批）。**在那之前不许再加新的裸返回键**，也不许只进不出。
     */
    private val pendingNavigation: Map<String, Int> = mapOf(
        // 2026-11-05 批 1 迁走 AddTaskPage / ScheduleDateRulePage / TaskListPage；
        // 批 2 迁走 CourseOverviewPage / QrTransferScanPage / QrTransferSendPage；
        // 批 3 迁走 ScheduleListPage；课程表单批迁走 AddCoursePage。
        // 余下两页等外观批统一换 QingyuBackIconButton（AddScheduleItemPage 与 TimetableProfilesPage）。
        "pages/schedule/AddScheduleItemPage.kt" to 1,
        "pages/timetable/TimetableProfilesPage.kt" to 1,
        // 同样是手拼顶栏的页（不属这批，先登记以免新漂移没人看见）。
        "pages/transfer/LanEditPage.kt" to 1,
    )

    @Test
    fun `顶栏按钮数量与无障碍文案符合清单且只有骨架注入圆底开关`() {
        val root = composeRoot()
        val problems = mutableListOf<String>()
        val missing = (pending.keys + pendingNavigation.keys + expectedActions.keys).toMutableSet()
        root.walkTopDown()
            .onEnter { !it.name.equals("showcase", ignoreCase = true) }
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val owner = file.relativeTo(root).invariantSeparatorsPath
                missing.remove(owner)
                val code = codeOf(file.readText())
                if (owner != SCAFFOLD && GATE_PROVIDES.containsMatchIn(code)) {
                    problems += "$owner：只有 QingyuPageScaffold 可以注入 LocalQingyuBackButtonGlass"
                }
                for (slot in Slot.entries) {
                    val blocks = topBarSlotBlocks(code, slot)
                    val bare = blocks.sumOf { BARE_ICON_BUTTON.findAll(it).count() }
                    val allowed = when (slot) {
                        Slot.ACTIONS -> pending[owner]
                        Slot.NAVIGATION -> pendingNavigation[owner]
                    } ?: 0
                    if (bare != allowed) {
                        problems += "$owner：$slot 裸 IconButton 预期 $allowed 颗，实际 $bare 颗。新增请用共享件，迁完请更新清单。"
                    }
                    if (slot != Slot.ACTIONS) continue
                    val expected = expectedActions[owner] ?: continue
                    val actual = blocks.flatMap { glassActions(it) }
                    if (actual != expected || bare > 0) {
                        problems += "$owner：动作键预期 $expected，实际 $actual，另有 $bare 颗裸 IconButton"
                    }
                }
            }
        missing.forEach { problems += "$it：清单中的文件不存在" }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `共享玻璃按钮保留圆底开关和调用方行为`() {
        val code = codeOf(File(composeRoot(), SCAFFOLD).readText())
        val declaration = Regex("""fun\s+QingyuGlassIconButton\s*\(""").find(code)
            ?: error("找不到共享按钮 QingyuGlassIconButton")
        val paramsEnd = matchingClose(code, declaration.range.last, '(', ')')
        val start = code.indexOf('{', paramsEnd)
        val end = matchingClose(code, start, '{', '}')
        assertTrue("共享按钮函数体缺失", start >= 0 && end > start)
        val body = code.substring(start, end + 1)
        fun uses(pattern: String) = Regex(pattern).containsMatchIn(body)
        assertTrue("必须委托官方 GlassIconButton", uses("""\bGlassIconButton\s*\("""))
        assertTrue("透传 modifier", uses("""modifier\s*=\s*modifier\.semantics\b"""))
        assertTrue("保留读屏文案", uses("""val\s+(\w+)\s*=\s*contentDescription\b[\s\S]*?this\.contentDescription\s*=\s*\1\b"""))
        assertTrue("禁用时不能触发点击", uses("""if\s*\(\s*enabled\s*\)\s*onClick\s*\("""))
        assertTrue("保留加载内容槽", uses("""val\s+(\w+)\s*=\s*content\b[\s\S]*?\b\1\s*\(\s*\)"""))
        assertTrue(
            "仅在内容压到顶栏下方时显示圆底",
            uses("""val\s+(\w+)\s*=\s*if\s*\(\s*LocalQingyuBackButtonGlass\.current\s*\)\s*1f\s+else\s+0f\b[\s\S]*?surfaceAlpha\s*=\s*\1\b"""),
        )
    }

    @Test
    fun `课程更多键内容槽保留原图标且能拦截错误图标`() {
        val code = codeOf(File(composeRoot(), "pages/course/AddCoursePage.kt").readText())
        assertCourseMenuIcon(code)
        assertThrows(AssertionError::class.java) {
            assertCourseMenuIcon(code.replace("MiuixIcons.Symbol.More.toImageVector()", "MiuixIcons.Symbol.Delete.toImageVector()"))
        }
        assertThrows(AssertionError::class.java) {
            assertCourseMenuIcon(code.replace("courseMenuIcon()", "differentIcon()"))
        }
    }

    private fun assertCourseMenuIcon(code: String) {
        val icon = SourceSlice.functionBody(code, "val courseMenuIcon:")
        assertTrue("课程更多键须保留原更多图标", "imageVector = MiuixIcons.Symbol.More.toImageVector()" in icon)
        val actions = SourceSlice.functionBody(code, "actions =")
        assertTrue("图标内容槽须使用已验证的更多图标", "courseMenuIcon()" in actions)
    }

    @Test
    fun `课程排序内容槽保留排序图标且能拦截错误接线`() {
        val source = File(composeRoot(), "pages/course/CourseOverviewPage.kt").readText()
        assertCourseSortIcon(codeOf(source))
        assertThrows(AssertionError::class.java) {
            assertCourseSortIcon(codeOf(source.replace("MiuixIcons.Symbol.Sort.toImageVector()", "MiuixIcons.Symbol.Delete.toImageVector()")))
        }
        assertThrows(AssertionError::class.java) {
            assertCourseSortIcon(codeOf(source.replace("sortIcon()", "differentIcon()")))
        }
        assertThrows(AssertionError::class.java) {
            assertCourseSortIcon(codeOf(source.replace("imageVector = MiuixIcons.Symbol.Sort.toImageVector(),", "// imageVector = MiuixIcons.Symbol.Sort.toImageVector(),")))
        }
    }

    private fun assertCourseSortIcon(code: String) {
        val icon = SourceSlice.functionBody(code, "val sortIcon:")
        assertTrue("课程排序内容须保留排序图标", "imageVector = MiuixIcons.Symbol.Sort.toImageVector()" in icon)
        val actions = SourceSlice.functionBody(code, "actions =")
        val content = SourceSlice.functionBody(actions, "content =")
        assertTrue("排序内容槽须调用已验证的图标", "sortIcon()" in content)
    }

    /** 顶栏里本守卫要看的两个槽。 */
    private enum class Slot(val argName: String) {
        ACTIONS("actions"),
        NAVIGATION("navigationIcon"),
    }

    /**
     * 取「顶栏调用」里指定槽的 lambda 块（`actions = { … }` / `navigationIcon = { … }`）。
     *
     * 先定位 `QingyuPageScaffold(` / `TopAppBar(` / `SmallTopAppBar(`，再在它的实参里、
     * **相对嵌套深度 0** 的位置找具名参数（`content` 等 lambda 里的同名参数不算），
     * 这样「卡片 / 弹层自带 `actions` 参数」不会被误判成顶栏槽。
     */
    private fun topBarSlotBlocks(code: String, slot: Slot): List<String> {
        val blocks = mutableListOf<String>()
        BAR_CALL.findAll(code).forEach { match ->
            val open = code.indexOf('(', match.range.first)
            if (open < 0) return@forEach
            val close = matchingClose(code, open, '(', ')')
            if (close < 0) return@forEach
            var paren = 0
            var brace = 0
            var bracket = 0
            var i = open + 1
            while (i < close) {
                when (code[i]) {
                    '(' -> paren++
                    ')' -> paren--
                    '{' -> brace++
                    '}' -> brace--
                    '[' -> bracket++
                    ']' -> bracket--
                    else -> if (paren == 0 && brace == 0 && bracket == 0 &&
                        code[i] == slot.argName[0] &&
                        isNamedArgStart(code, i, slot.argName)
                    ) {
                        val braceStart = lambdaBraceStart(code, i, slot.argName)
                        if (braceStart >= 0) {
                            val braceEnd = matchingClose(code, braceStart, '{', '}')
                            if (braceEnd in 0 until close) {
                                blocks += code.substring(braceStart, braceEnd + 1)
                                i = braceEnd
                            }
                        }
                    }
                }
                i++
            }
        }
        return blocks
    }

    /** `i` 处是否正好是具名参数 [name]（前一个字符不能是标识符字符）。 */
    private fun isNamedArgStart(code: String, i: Int, name: String): Boolean {
        if (!code.startsWith(name, i)) return false
        val before = if (i > 0) code[i - 1] else ' '
        if (before.isLetterOrDigit() || before == '_') return false
        val afterIdx = i + name.length
        val after = if (afterIdx < code.length) code[afterIdx] else ' '
        return after.isWhitespace() || after == '='
    }

    /** 从具名参数名往后跳过空白与 `=`，返回 `{` 的下标；不是 `<name> = {` 则 -1。 */
    private fun lambdaBraceStart(code: String, i: Int, name: String): Int {
        var j = i + name.length
        while (j < code.length && code[j].isWhitespace()) j++
        if (j >= code.length || code[j] != '=') return -1
        j++
        while (j < code.length && code[j].isWhitespace()) j++
        return if (j < code.length && code[j] == '{') j else -1
    }

    /** 从 [open]（开符号下标）找到配对的闭符号下标；找不到返回 -1。 */
    private fun matchingClose(code: String, open: Int, openChar: Char, closeChar: Char): Int {
        var depth = 0
        var i = open
        while (i < code.length) {
            when (code[i]) {
                openChar -> depth++
                closeChar -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    /**
     * 槽里每一颗共享玻璃圆底动作键的语义（图标 / 内容槽 + 无障碍文案）。
     *
     * **按参数列表解析，不依赖换行**：Kotlin 允许把调用写成一整行
     * （`QingyuGlassIconButton(onClick = ::x, icon = MiuixIcons.Add, contentDescription = S)`），
     * 也允许参数换顺序；逐行 `startsWith("icon =")` 那种解析会对它们假红，逼人为了过守卫改格式。
     *
     * **内容槽合法**：给了 `content = …` 或调用末尾跟 `{ … }` trailing lambda 时，
     * 画的是转圈而不是图标，这种键只要求有 `contentDescription`，不要求 `icon`。
     */
    private fun glassActions(block: String): List<ExpectedAction> {
        val actions = mutableListOf<ExpectedAction>()
        GLASS_ICON_BUTTON.findAll(block).forEach { match ->
            val open = block.indexOf('(', match.range.first)
            if (open < 0) return@forEach
            val close = matchingClose(block, open, '(', ')')
            if (close < 0) return@forEach
            val named = splitTopLevelArgs(block.substring(open + 1, close))
                .mapNotNull { arg ->
                    val eq = arg.indexOf('=')
                    if (eq <= 0) null else arg.substring(0, eq).trim() to arg.substring(eq + 1).trim()
                }
                .toMap()
            var cursor = close + 1
            while (cursor < block.length && block[cursor].isWhitespace()) cursor++
            val trailingLambda = cursor < block.length && block[cursor] == '{'
            val usesContentSlot = named.containsKey("content") || trailingLambda
            val description = named["contentDescription"]
                ?: "(没解析到 contentDescription= 参数)"
            if (usesContentSlot) {
                actions += ExpectedAction(icon = null, contentDescription = description)
            } else {
                actions += ExpectedAction(
                    icon = named["icon"] ?: "(既没有 icon= 也没有 content=)",
                    contentDescription = description,
                )
            }
        }
        return actions
    }

    /** 按顶层逗号切参数（括号 / 大括号 / 方括号 / 字符串里的逗号不切）。 */
    private fun splitTopLevelArgs(text: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var start = 0
        var inString = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inString -> when (c) {
                    '\\' -> i++
                    '"' -> inString = false
                }
                c == '"' -> inString = true
                c == '(' || c == '{' || c == '[' -> depth++
                c == ')' || c == '}' || c == ']' -> depth--
                c == ',' && depth == 0 -> {
                    out += text.substring(start, i)
                    start = i + 1
                }
            }
            i++
        }
        out += text.substring(start)
        return out.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * 去掉注释再判：KDoc / 行内说明里提到的写法不能算违规。
     *
     * 2026-11-14：原来两条正则（块注释 + `//[^\n]*`）——`//` 在字符串里（URL / 路径）也会被
     * 当注释切掉，嵌套块注释只去一层。改走共享剥离器的**中性化档**：本守卫数的是裸
     * `IconButton(` / 迁移颗数这类代码结构，字符串里的同名片段不该被算成违规。
     */
    private fun codeOf(source: String): String =
        stripKotlinComments(source, neutralizeStrings = true)

    private fun composeRoot(): File = File(androidSrc(), "composeP1/kotlin/com/mutx163/qingyu")

    private fun androidSrc(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "android/app/src")
            if (candidate.isDirectory) return candidate
            val direct = File(dir, "app/src")
            if (direct.isDirectory && File(dir, "app/build.gradle").isFile) return direct
            dir = dir.parentFile
        }
        throw AssertionError(
            "找不到 android/app/src —— 守卫无法验证，按失败处理。当前工作目录：" +
                System.getProperty("user.dir"),
        )
    }

    private companion object {
        const val SCAFFOLD = "components/QingyuPageScaffold.kt"

        /**
         * 有人自行注入顶栏门控的写法：`CompositionLocalProvider(LocalQingyuBackButtonGlass provides …)`。
         *
         * 负向后顾**只排除标识符字符**，不排除点号——写成全限定名
         * `com.mutx163.qingyu.components.LocalQingyuBackButtonGlass provides` 一样抓得到
         * （与 [BARE_ICON_BUTTON] 同一条修法、同一个假绿点）。`Local…Glass` 名字前面
         * 不可能是字母数字，放宽后不会误报。
         */
        val GATE_PROVIDES = Regex("""(?<![\w])LocalQingyuBackButtonGlass\s+provides""")

        /** 顶栏调用点：只有这三类容器的 `actions` 参数算「顶栏动作槽」。 */
        val BAR_CALL = Regex("""\b(QingyuPageScaffold|SmallTopAppBar|TopAppBar)\s*\(""")

        /**
         * 裸 `IconButton(`：负向后顾**只排除标识符字符**，不排除点号——
         * 写成全限定名 `top.yukonga.miuix.kmp.basic.IconButton(` 一样抓得到
         * （排掉点号就是 2026-11-05 复核指出的假绿点）。
         * `QingyuGlassIconButton` 的名字里 `IconButton` 前面是字母 `s`，不会被误抓。
         */
        val BARE_ICON_BUTTON = Regex("""(?<![\w])IconButton\s*\(""")
        val GLASS_ICON_BUTTON = Regex("""(?<![\w])QingyuGlassIconButton\s*\(""")
    }
}
