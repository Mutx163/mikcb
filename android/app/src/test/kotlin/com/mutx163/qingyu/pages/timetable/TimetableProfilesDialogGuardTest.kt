package com.mutx163.qingyu.pages.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mutx163.qingyu.testutil.SourceSlice
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings

/**
 * 课表管理页五个弹层的源码级守卫（2026-11-02 建立）。
 *
 * ## 防的是什么
 *
 * `TimetableProfilesPage.kt` 原来用 `androidx.compose.ui.window.Dialog` + `QingyuCard`
 * 手搓五个弹窗：外层 24dp + 卡片 20dp/16dp，单边内容缩进约 44dp（官方口径 16dp）；
 * 确认按钮全是默认灰底，危险动作只有红字没有红底；弹层没有官方返回键 / 遮罩行为。
 * 现在：
 *
 * - 重命名 / 清空确认 / 删除确认 → 官方 `GlassDialog`（单边 16dp）；
 * - 新建与复制 → `QingyuSheet`，表单滚动时保留底部操作；更多操作 → 卡片按钮旁的 `GlassPopup`。
 *
 * ## 为什么读源码文本
 *
 * composeP1 源集不进 `src/test` 的编译单元（与 [com.mutx163.qingyu.pages.settings.SettingsDialogOverlayGuardTest]
 * 同一套做法）。找不到文件 / 函数**判失败而不是跳过**，避免空跑假绿。
 */
class TimetableProfilesDialogGuardTest {

    @Test
    fun `导入和手填只交出草稿 稍后添加才创建空表`() {
        val page = SourceSlice.functionBody(pageSource(), "fun TimetableProfilesPage(")
        val create = SourceSlice.between(page, "CreateProfileDialog(", "RenameProfileDialog(")
        assertFalse("不能只确认名称就写入课表", "onCreateProfile(name)" in create.substringBefore("ProfileMethod.Later ->"))
        assertTrue("必须先生成草稿", "prepareProfile(name)" in create)
        assertTrue("返回只能关闭新建弹窗", "onDismiss = { showCreateDialog = false }" in create)
        assertTrue("复制必须使用来源 ID 和确认的名称", "duplicateProfile(sourceId, name)" in create)
        val pending = SourceSlice.between(create, "ProfileMethod.Import ->", "ProfileMethod.Later ->")
        assertTrue("导入须交出草稿", "navigation.onImport(draft)" in pending)
        assertTrue("手填须交出草稿", "navigation.onManual(draft)" in pending)
        val beforeImport = SourceSlice.between(pending, "ProfileMethod.Import ->", "navigation.onImport(draft)")
        assertTrue("进入导入页前须关闭新建弹窗", "showCreateDialog = false" in beforeImport)
        val beforeManual = SourceSlice.between(pending, "ProfileMethod.Manual ->", "navigation.onManual(draft)")
        assertTrue("进入手填页前须关闭新建弹窗", "showCreateDialog = false" in beforeManual)
        assertFalse("导入与手填不能提前写入", "createProfile(" in pending)
        assertTrue("稍后添加须确认空表", "createProfile(draft)" in create.substringAfter("ProfileMethod.Later ->"))
        val select = SourceSlice.functionBody(page, "fun selectProfile(")
        assertTrue("查看当前档应直接返回课表", "if (profile.isActive) return onViewProfile()" in select)
        assertTrue("切换须使用目标 ID", "switchProfile(profile.id)" in select)
        val open = SourceSlice.functionBody(page, "fun openProfile(")
        assertTrue("成功后应直接查看课表", "onViewProfile()" in open && "TimetableProfileActionResult.Success" in open)
        assertFalse("切换不能进入首次使用", "FirstRun" in select + open)
    }

    @Test
    fun `五个弹层函数都必须被扫到`() {
        val source = pageSource()
        val blocks = EXPECTED_CONTAINERS.mapKeys { (marker, _) -> marker to functionBlock(source, marker) }
        assertEquals("应扫描到 5 个弹层函数，实际 ${blocks.size}", 5, blocks.size)
        blocks.forEach { (marker, block) ->
            assertTrue("$marker 的函数体为空，守卫会空跑", block.isNotBlank())
        }
    }

    @Test
    fun `原生 Dialog 导入与旧卡片容器都已移除`() {
        val source = pageSource()
        assertFalse(
            "还留着 `import androidx.compose.ui.window.Dialog`；五个弹层应全部改用 miuix 官方弹层",
            source.contains("import androidx.compose.ui.window.Dialog"),
        )
        EXPECTED_CONTAINERS.forEach { (marker, container) ->
            val block = functionBlock(source, marker)
            assertTrue("$marker 必须用 $container", container in block)
            assertFalse(
                "$marker 不许用 QingyuCard 充当弹层外壳（表单内部可用卡片分组）",
                "QingyuCard(" in block.substringBefore(container),
            )
        }
    }

    @Test
    fun `更多菜单锚定卡片按钮并保留操作限制`() {
        val source = pageSource()
        val page = SourceSlice.functionBody(source, "fun TimetableProfilesPage(")
        val menu = functionBlock(source, MORE_ACTIONS)
        val row = functionBlock(source, "private fun TimetableProfileRow(")
        assertTrue("菜单必须挂在页面完整容器内", "ProfileMoreActionsDialog(" in SourceSlice.functionBody(page, "Box(modifier = Modifier.fillMaxSize())"))
        assertTrue("锚点必须来自按钮的窗口坐标", "moreBounds = it.boundsInWindow()" in row)
        assertTrue("点击必须传出该按钮位置", "onMoreClick(moreBounds)" in row)
        assertTrue("菜单必须使用本次点击的锚点", "anchorBounds = menuAnchorBounds" in page)
        assertTrue("菜单必须使用页面玻璃采样源", "backdrop = LocalQingyuPageBackdrop.current" in menu)
        assertTrue("菜单行必须使用官方组件", "GlassPopupItem(" in menu)
        assertDangerousMenuStyle(menu)
        assertTrue("非当前课表才能切换", "onClick = onSwitch" in SourceSlice.functionBody(menu, "if (!profile.isActive)"))
        val clear = SourceSlice.functionBody(menu, "if (profile.isActive)")
        assertTrue("空课表不可清空且退场时停止响应", "enabled = show && profile.courseCount > 0" in clear)
        assertTrue("清空仍须经过原确认入口", "onClick = onClear" in clear)
        assertTrue("删除仍须经过原确认入口", "onDelete()" in SourceSlice.functionBody(menu, "if (canDelete)"))
        assertTrue("最后一个课表仍须提示不能删除", "onCannotDeleteWarning()" in menu)
        assertFalse("菜单不得再退回底部面板", "QingyuSheet(" in menu)
    }

    @Test
    fun `危险操作守卫应拒绝普通色和新增分隔线`() {
        val menu = functionBlock(pageSource(), MORE_ACTIONS)
        assertDangerousMenuStyle(menu)
        assertThrows(AssertionError::class.java) {
            assertDangerousMenuStyle(menu.replace("contentColor = MiuixTheme.colorScheme.error", "contentColor = MiuixTheme.colorScheme.onSurface"))
        }
        assertThrows(AssertionError::class.java) {
            assertDangerousMenuStyle("$menu\nHorizontalDivider()")
        }
    }

    private fun assertDangerousMenuStyle(menu: String) {
        assertEquals("清空与删除必须使用危险色", 2, Regex("""contentColor\s*=\s*MiuixTheme\.colorScheme\.error""").findAll(menu).count())
        assertFalse("菜单不得增加行间分隔线", "HorizontalDivider(" in menu)
    }

    @Test
    fun `新建与复制只滚动表单 确认和取消留在面板底部`() {
        val block = functionBlock(pageSource(), CREATE)
        assertTrue("面板要响应返回和遮罩", "onDismissRequest = onDismiss" in block)
        assertTrue("面板不能再嵌套整页滚动", "contentScrolls = true" in block)
        val availableBody = SourceSlice.functionBody(block, "BoxWithConstraints(Modifier.fillMaxWidth())")
        assertTrue("正文须按键盘上方实际可用空间限高", ".heightIn(max = maxHeight * 0.8f)" in availableBody)
        val form = SourceSlice.functionBody(block, ".verticalScroll(formScroll)")
        assertTrue("名称和添加方式须可滚动", "TextField(" in form && "RadioButtonPreference(" in form)
        val nameField = SourceSlice.between(form, "TextField(", "if (source != null)")
        assertTrue("输入框须使用专用底色，避免融入弹窗", "QingyuTheme.textFieldContainer(isSystemInDarkTheme())" in nameField)
        val footer = block.substringAfter(form)
        assertTrue("操作区要避开系统栏", "bottom = bottomInset" in footer)
        assertTrue("取消必须留在表单外", "onClick = onDismiss" in footer)
        assertTrue("确认必须留在表单外", "onConfirm(nameInputState.text.toString().trim(), method)" in footer)
    }

    @Test
    fun `三个确认编辑弹窗走 GlassDialog 且单边 16dp`() {
        OVERLAY_FUNCTIONS.forEach { marker ->
            val block = functionBlock(pageSource(), marker)
            assertTrue(
                "$marker 缺少 `insideMargin = DpSize(16.dp, 16.dp)`（单边 44dp 已收到 16dp）",
                "insideMargin = DpSize(16.dp, 16.dp)" in block,
            )
            assertTrue(
                "$marker 缺少官方 `onDismissRequest`（返回键 / 点遮罩靠它关闭）",
                "onDismissRequest = onDismiss" in block,
            )
        }
    }

    @Test
    fun `新建与重命名使用主色按钮且不加自动聚焦`() {
        listOf(CREATE, RENAME).forEach { marker ->
            val block = functionBlock(pageSource(), marker)
            assertTrue(
                "$marker 的确认按钮缺 `buttonColorsPrimary()`（主操作不能是默认灰底）",
                "ButtonDefaults.buttonColorsPrimary()" in block,
            )
            // 拍板 #1：全仓统一「不加自动聚焦」，打开不主动抢焦点。
            assertFalse("$marker 不应再加 FocusRequester（拍板 #1 统一不加自动聚焦）", "FocusRequester" in block)
            assertFalse("$marker 不应再 requestFocus（打开不主动弹键盘）", "requestFocus()" in block)
            assertFalse(
                "$marker 的输入框不应再挂 focusRequester",
                "focusRequester(" in block,
            )
            // 2026-11-10 评审 E2-01：取消键不再是透明 TextButton，而是 secondary 实心
            // （发布版 `hyperos_dialog.dart:127-177` 两颗动作都是 HyperosButton）。
            assertFalse(
                "$marker 的取消键又回到透明 TextButton（发布版两动作都是实心 HyperosButton）",
                "TextButton(" in block,
            )
            assertTrue(
                "$marker 的取消键缺 secondary 实心配色（`colors = ButtonDefaults.buttonColors()`）",
                "colors = ButtonDefaults.buttonColors()" in block,
            )
        }
    }

    /**
     * 四个「确认 / 编辑」弹窗的取消键必须都是 secondary 实心按钮（评审 E2-01，2026-11-10）。
     *
     * 发布版这两颗动作都走 `HyperosButton`（`hyperos_dialog.dart:127-177` 两动作分支）：
     * 取消 = secondary（灰底深字）、确认 = primary / destructive。原来取消用透明
     * `TextButton`，一轻一重，读起来像「取消」是链接而不是按钮。
     */
    @Test
    fun `四个确认弹窗的取消键都是 secondary 实心按钮`() {
        listOf(CREATE, RENAME, CLEAR, DELETE).forEach { marker ->
            val block = functionBlock(pageSource(), marker)
            assertTrue(
                "$marker 缺 secondary 实心的取消键（`colors = ButtonDefaults.buttonColors()`）",
                "colors = ButtonDefaults.buttonColors()" in block,
            )
            assertFalse(
                "$marker 仍在用透明 TextButton 当取消键",
                "TextButton(" in block,
            )
        }
    }

    @Test
    fun `新建课表弹窗必须常驻组合 显隐只由 show 驱动`() {
        val source = pageSource()
        assertFalse(
            "禁止条件挂载：`if (showCreateDialog)` 会让官方退场动画一次都播不出来",
            source.contains("if (showCreateDialog)"),
        )
        assertTrue(
            "CreateProfileDialog 必须常驻组合，显隐由 `show = showCreateDialog` 驱动",
            source.contains("show = showCreateDialog"),
        )
    }

    @Test
    fun `四个更多操作弹层也必须常驻组合 不得用 _let 条件挂载`() {
        val source = pageSource()
        // `?.let {}` 与 `if (...) {}` 同属条件挂载：宿主把状态置空的那一刻弹层就被拆掉，
        // 官方退场动画一次都播不出来（`.let` 只是换了个写法的 `if`）。
        listOf(
            "activeMenuProfile?.let {",
            "renamingProfile?.let {",
            "clearingProfile?.let {",
            "deletingProfile?.let {",
        ).forEach { conditional ->
            assertFalse(
                "禁止条件挂载：`$conditional` 会让弹层随状态置空立即销毁",
                source.contains(conditional),
            )
        }
        listOf(
            "show = activeMenuProfile != null",
            "show = renamingProfile != null",
            "show = clearingProfile != null",
            "show = deletingProfile != null",
        ).forEach { driver ->
            assertTrue("弹层显隐必须由 `$driver` 驱动", source.contains(driver))
        }
        assertTrue(
            "退场动画期间要用 rememberLastNonNull 钉住最后一份非空快照",
            source.contains("rememberLastNonNull("),
        )

        // 函数体内部：入参可空 + 显隐参数化 + 快照兜底，三者缺一不可。
        // （新建弹窗没有实体入参，只需 `show` 驱动，见上一条用例。）
        listOf(RENAME, CLEAR, DELETE, MORE_ACTIONS).forEach { marker ->
            val block = functionBlock(source, marker)
            assertTrue(
                "$marker 的入参必须可空（profileOrNull），否则退场期只能强拆",
                "profileOrNull: TimetableProfileItem?" in block,
            )
            assertTrue("$marker 必须显式接收 `show: Boolean`", "show: Boolean" in block)
            assertFalse("$marker 仍在写死 `show = true`，退场动画无从播放", "show = true" in block)
            assertTrue(
                "$marker 必须用 `show = show` 驱动显隐",
                "show = show" in block,
            )
            assertTrue(
                "$marker 必须用 rememberLastNonNull 钉住入参",
                "rememberLastNonNull(profileOrNull)" in block,
            )
        }
    }

    /**
     * 清空 / 删除两颗确认键的配色（2026-11-10 按发布版校正）。
     *
     * 发布版里这两个动作**不是一个颜色**：
     * - 清空：`_clearActiveProfileCourses`（`timetable_profiles_screen.dart:236-242`）调
     *   `showHyperosConfirmDialog` 时**没传** `destructive` ⇒ 确认键是 primary 变体（主色实心）；
     * - 删除：同一文件 `:288-293` 明确 `destructive: true` ⇒ 危险色实心。
     *
     * 旧断言把两颗都钉成危险色，与发布版不符（当时以为「清空也算危险动作」，属于自定口径）。
     */
    @Test
    fun `清空用主色实心 删除用危险色实心`() {
        val clearBlock = functionBlock(pageSource(), CLEAR)
        assertTrue(
            "$CLEAR 的确认键缺 `buttonColorsPrimary()`（发布版没传 destructive，是主色实心）",
            "ButtonDefaults.buttonColorsPrimary()" in clearBlock,
        )
        assertFalse(
            "$CLEAR 的确认键还在用危险色（发布版只有删除传 destructive）",
            "MiuixTheme.colorScheme.error" in clearBlock,
        )
        assertFalse(
            "$CLEAR 的正文写成了两处（summary 与自绘 Text 只能二选一）",
            "summary =" in clearBlock && "style = MiuixTheme.textStyles.body2" in clearBlock,
        )

        val deleteBlock = functionBlock(pageSource(), DELETE)
        assertTrue(
            "$DELETE 的危险确认按钮缺 error 底色",
            "color = MiuixTheme.colorScheme.error" in deleteBlock,
        )
        assertTrue(
            "$DELETE 的危险确认按钮缺 onError 前景色（红底灰字不可读）",
            "contentColor = MiuixTheme.colorScheme.onError" in deleteBlock,
        )
        assertFalse(
            "$DELETE 的正文写成了两处（summary 与自绘 Text 只能二选一）",
            "summary =" in deleteBlock && "style = MiuixTheme.textStyles.body2" in deleteBlock,
        )
    }

    // ------------------------------------------------------------ 工具

    /**
     * 读页面源码：共享剥离（剥注释 + **字符串中性化**，T-04）。
     *
     * 选档理由：本文件判据全是**接线 / 挂载类**（「必须用 `OverlayDialog(`」「`show = show`」
     * 「`rememberLastNonNull(profileOrNull)`」「不许出现 `TextButton(`」），要的是代码骨架；
     * 保留字符串内容时，日志 / 提示语里出现同名片段就能把判据喂绿，所以走 `NoStrings` 档，
     * 不走保留字面量的 `Normalized` 档。
     */
    private fun pageSource(): String = readKotlinSourceNoStrings(PAGE_PATH)

    /**
     * 截出顶层函数**签名 + 函数体**：共享切片（T-04）。
     *
     * 判据里有两条看的是**签名**（`profileOrNull: TimetableProfileItem?` 可空入参、
     * `show: Boolean` 显隐参数），而 [SourceSlice.functionBody] 按设计只返回 `{` 起的花括号
     * 配平正文、不含签名 ⇒ 必须把签名段（函数名到第一个 `{` 之前）补回来。
     * 配平仍走共享件，不在这里另写一套括号扫描。
     */
    private fun functionBlock(source: String, marker: String): String =
        SourceSlice.between(source, marker, "{") + SourceSlice.functionBody(source, marker)

    private companion object {
        const val PAGE_PATH =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableProfilesPage.kt"

        const val CREATE = "private fun CreateProfileDialog("
        const val RENAME = "private fun RenameProfileDialog("
        const val CLEAR = "private fun ClearCoursesConfirmDialog("
        const val DELETE = "private fun DeleteProfileConfirmDialog("
        const val MORE_ACTIONS = "private fun BoxScope.ProfileMoreActionsDialog("

        val OVERLAY_FUNCTIONS = listOf(RENAME, CLEAR, DELETE)

        /** 函数标记 → 它必须使用的容器。 */
        val EXPECTED_CONTAINERS = mapOf(
            CREATE to "QingyuSheet(",
            RENAME to "GlassDialog(",
            CLEAR to "GlassDialog(",
            DELETE to "GlassDialog(",
            MORE_ACTIONS to "GlassPopup(",
        )
    }
}
