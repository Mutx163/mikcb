package com.mutx163.qingyu.pages.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通用设置页（`lib/screens/settings/settings_general.dart`）结构测试。
 *
 * 期望值来源：Dart 源（行顺序 / 控件类型 / 上下限 / 条件分支）+ ARB（文案），
 * 不从 Kotlin 实现倒推。每处断言都写了 Dart 出处，便于逐项复核。
 */
class SettingsGeneralPageTest {

    private fun spec(state: SettingsPageState = SettingsPageState()) =
        SettingsGeneralPage.spec(state)

    // ------------------------------------------------------------ 页面骨架

    @Test
    fun `AI 入口位于首组且保留原三行顺序`() {
        // settings_general.dart:56-101：语言 → 转场速度 → 震动反馈 → 下拉快捷导入。
        // 2026-11-05：下拉导入行隐藏（见对应用例）；语言行 2026-11-07 已恢复。
        assertEquals(
            listOf(
                "general.ai",
                "general.language",
                "general.transitionSpeed",
                "general.haptics",
            ),
            spec().group("general.main").childRowIds(),
        )
    }

    @Test
    fun `三行各自用的官方组件`() {
        val page = spec()
        assertEquals(MiuixRowComponent.DROPDOWN, page.row("general.language").component)
        assertEquals(MiuixRowComponent.SLIDER, page.row("general.transitionSpeed").component)
        assertEquals(MiuixRowComponent.SWITCH, page.row("general.haptics").component)
    }

    // -------------------------------------------------------------- 语言行

    @Test
    fun `语言行恢复渲染并带六个语言选项`() {
        // 2026-11-07：文案层接通（`ArbText.text` + `AppLocaleRuntime`），下拉不再是无效控件，
        // 因此恢复渲染。选项顺序与 `AppLocalizations.supportedLocales` 一致，首项是「跟随系统」。
        val row = spec(SettingsPageState(appLocaleTag = "ja")).row("general.language")
        assertEquals("languageModeLabel", row.titleKey)
        assertEquals("语言选择", row.title)
        assertEquals("languageSectionSubtitle", row.subtitleKey)
        assertEquals("ja", row.selectedOptionId)
        assertEquals(
            listOf("", "en", "ja", "ko", "zh", "zh_HK", "zh_TW"),
            row.options.map { it.id },
        )
        assertEquals(SettingsAction.WRITE_SETTING, row.action)
    }

    @Test
    fun `语言标签归一判据保留 行隐藏也不许删实现`() {
        // settings_shared.dart:84-105；行藏了，但归一判据仍要正确，否则接回来时选中项会错。
        // （原来这条是经 row.selectedOptionId 间接测的，行隐藏后改为直接测判据本身。）
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag(""))
        assertEquals("zh", SettingsGeneralPage.normalizeLocaleTag("zh-Hans"))
        assertEquals("en", SettingsGeneralPage.normalizeLocaleTag("en-US"))
        assertEquals("zh_HK", SettingsGeneralPage.normalizeLocaleTag("zh_HK"))
    }

    @Test
    fun `locale 标签归一的边界`() {
        // 人推边界：空 / 前后空白 / 非法语言 / 只有语言码 / 大小写敏感
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag(""))
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag("   "))
        assertEquals("ja", SettingsGeneralPage.normalizeLocaleTag("  ja  "))
        assertEquals("zh", SettingsGeneralPage.normalizeLocaleTag("zh-Hans"))
        assertEquals("zh", SettingsGeneralPage.normalizeLocaleTag("zh_CN"))
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag("fr"))
        assertEquals("", SettingsGeneralPage.normalizeLocaleTag("ZH"))
        // 多段标签落到语言码（Dart 同口径：先试完整标签，再试第一段）
        assertEquals("en", SettingsGeneralPage.normalizeLocaleTag("en_US_POSIX"))
    }

    // ------------------------------------------------------------ 转场滑杆

    @Test
    fun `转场速度滑杆上下限与档数`() {
        // settings_general.dart:67-81；上下限 timetable_settings.dart:345-346，档数硬编码 20
        val slider = spec().row("general.transitionSpeed").slider!!
        assertEquals(0.5, slider.min, 0.0)
        assertEquals(2.5, slider.max, 0.0)
        assertEquals(20, slider.divisions)
        assertEquals(1.0, slider.defaultValue, 0.0)
    }

    @Test
    fun `转场速度读数一位小数带乘号`() {
        // settings_general.dart:73 `'${_draft.pageTransitionSpeed.toStringAsFixed(1)}×'`
        assertEquals("1.0×", spec().row("general.transitionSpeed").value)
        assertEquals("2.5×", spec(SettingsPageState(pageTransitionSpeed = 2.5)).row("general.transitionSpeed").value)
        assertEquals("0.5×", spec(SettingsPageState(pageTransitionSpeed = 0.5)).row("general.transitionSpeed").value)
    }

    @Test
    fun `滑杆行的当前值随状态走`() {
        // value 是给人看的读数，sliderValue 是给组件定位滑块用的数
        assertEquals(1.0, spec().row("general.transitionSpeed").sliderValue!!, 0.0)
        assertEquals(
            2.5,
            spec(SettingsPageState(pageTransitionSpeed = 2.5)).row("general.transitionSpeed").sliderValue!!,
            0.0,
        )
        assertEquals(
            24.0,
            spec(
                SettingsPageState(
                    autoRefresh = AutoRefreshState(
                        enabled = true,
                        mode = CourseAutoRefreshMode.INTERVAL_HOURS,
                        intervalHours = 24,
                    ),
                ),
            ).row("general.autoRefresh.interval").sliderValue!!,
            0.0,
        )
    }

    // ------------------------------------------------------------ 两个开关

    @Test
    fun `震动反馈开关文案与默认值`() {
        // settings_general.dart:82-89；默认 true 见 timetable_settings.dart:820
        val row = spec().row("general.haptics")
        assertEquals("layoutEnableHapticsTitle", row.titleKey)
        assertEquals("启用应用内震动反馈", row.title)
        assertEquals("layoutEnableHapticsSubtitle", row.subtitleKey)
        assertEquals("关闭后页码切换不再震动", row.subtitle)
        assertEquals(true, row.switchValue)
        assertTrue(row.enabled)
    }

    @Test
    fun `下拉快捷导入开关暂时隐藏`() {
        // 2026-11-05：引擎（WarehouseBackgroundImportEngine）还没落地，首页也没读
        // homePullQuickImportEnabled —— 这个开关承诺「下拉即自动导入」，用户照做一定落空。
        // 按「不许留点了必无效的入口」口径先隐藏；接上引擎后**这一行原样回来**，
        // 模型字段与写盘逻辑（SettingsActionDispatcher.ROW_HOME_PULL_IMPORT）全程保留。
        // 本条断言就是那道防止「悄悄加回」的闸：恢复渲染时必须同时改这里。
        val ids = spec().group("general.main").childRowIds()
        assertFalse("引擎未接之前，首页下拉快捷导入开关不许渲染", ids.contains("general.homePullImport"))
        // 文案与默认值仍留在模型层：接回来后不该需要重新翻译或改默认
        assertEquals("homePullQuickImportTitle", SettingsStrings.homePullQuickImportTitle.key)
        assertEquals("首页下拉快捷导入", SettingsStrings.homePullQuickImportTitle.zh)
        assertEquals("homePullQuickImportSubtitle", SettingsStrings.homePullQuickImportSubtitle.key)
        assertEquals(false, SettingsPageState().homePullQuickImportEnabled)
    }

    @Test
    fun `返回与动效分组按档位显隐退出方向`() {
        assertFalse(
            "未接入返回偏好时不渲染分组",
            spec().topLevelIds().contains("general.back"),
        )
        val miuixPage = spec(
            SettingsPageState(
                navigationBack = NavigationBackState(
                    supportsPredictiveBack = false,
                    enableSwipeBack = true,
                    animationMode = NavigationBackState.MODE_MIUIX,
                ),
            ),
        )
        assertEquals(
            listOf(SettingsGeneralPage.ROW_BACK_SWIPE, SettingsGeneralPage.ROW_BACK_ANIMATION),
            miuixPage.group("general.back").childRowIds(),
        )
        val hiddenDirection = miuixPage.group("general.back").children
            .filterIsInstance<SettingsRow>().single { it.id == SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION }
        assertEquals(false, hiddenDirection.visible)
        assertFalse(miuixPage.nodes.flattenedSettingsRows().any { it.id == hiddenDirection.id })
        val scalePage = spec(
            SettingsPageState(
                navigationBack = NavigationBackState(
                    supportsPredictiveBack = true,
                    enablePredictiveBack = true,
                    enableSwipeBack = false,
                    animationMode = NavigationBackState.MODE_SCALE,
                    exitDirection = NavigationBackState.DIR_LEFT,
                ),
            ),
        )
        assertEquals(
            listOf(
                SettingsGeneralPage.ROW_BACK_PREDICTIVE,
                SettingsGeneralPage.ROW_BACK_SWIPE,
                SettingsGeneralPage.ROW_BACK_ANIMATION,
                SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION,
            ),
            scalePage.group("general.back").childRowIds(),
        )
        assertEquals(true, scalePage.row(SettingsGeneralPage.ROW_BACK_PREDICTIVE).switchValue)
        assertEquals(false, scalePage.row(SettingsGeneralPage.ROW_BACK_SWIPE).switchValue)
        assertEquals(NavigationBackState.DIR_LEFT, scalePage.row(SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION).selectedOptionId)
    }

    // -------------------------------------------------------- 课表自动更新

    @Test
    fun `自动更新未加载时整块不渲染`() {
        // widgets/course_auto_refresh_settings.dart:97-99 `if (_loading) return SizedBox.shrink()`
        val ids = spec(SettingsPageState(autoRefresh = null)).topLevelIds()
        assertFalse("未加载时不该出现自动更新分组", ids.contains("general.autoRefresh"))
        assertFalse(ids.contains("general.autoRefresh.label"))
        assertFalse(ids.contains("general.autoRefresh.summary"))
    }

    @Test
    fun `自动更新关闭时仍可手动检查且底部灰字是副标题`() {
        // course_auto_refresh_settings.dart:107-114 + :226-228（!enabled → courseAutoRefreshSubtitle）
        val page = spec(SettingsPageState(autoRefresh = AutoRefreshState(enabled = false)))
        assertEquals(
            listOf("general.autoRefresh.switch", "general.autoRefresh.tryNow"),
            page.group("general.autoRefresh").childRowIds(),
        )
        val switch = page.row("general.autoRefresh.switch")
        assertEquals("自动更新课表", switch.title)
        assertEquals("到点自动抓一次教务课表", switch.subtitle)
        assertEquals(false, switch.switchValue)
        val summary = page.flatten().filterIsInstance<SettingsDescription>().single()
        assertEquals("courseAutoRefreshSubtitle", summary.textKey)
        assertEquals("到点自动抓一次教务课表", summary.text)
    }

    @Test
    fun `自动更新区块标题与三档时机文案`() {
        // course_auto_refresh_settings.dart:104,116-130
        val page = spec(SettingsPageState(autoRefresh = AutoRefreshState(enabled = true)))
        val label = page.flatten().filterIsInstance<SettingsLabel>().single()
        assertEquals("courseAutoRefreshSectionTitle", label.textKey)
        assertEquals("课表自动更新", label.text)
        val mode = page.row("general.autoRefresh.mode")
        assertEquals("更新时机", mode.title)
        assertEquals(
            listOf("每次打开时", "每隔几小时", "每天定时"),
            mode.options.map { it.label },
        )
        assertEquals(listOf("everyLaunch", "intervalHours", "dailyAt"), mode.options.map { it.id })
    }

    @Test
    fun `间隔模式出现间隔滑杆且没有定时行`() {
        // course_auto_refresh_settings.dart:131-147
        val page = spec(
            SettingsPageState(
                autoRefresh = AutoRefreshState(
                    enabled = true,
                    mode = CourseAutoRefreshMode.INTERVAL_HOURS,
                    intervalHours = 24,
                ),
            ),
        )
        assertEquals(
            listOf(
                "general.autoRefresh.switch",
                "general.autoRefresh.mode",
                "general.autoRefresh.interval",
                "general.autoRefresh.tryNow",
            ),
            page.group("general.autoRefresh").childRowIds(),
        )
        val slider = page.row("general.autoRefresh.interval")
        assertEquals("间隔小时数", slider.title)
        assertEquals(1.0, slider.slider!!.min, 0.0)
        assertEquals(168.0, slider.slider!!.max, 0.0)
        // 档数跟着上下限走（168-1），不写死（同文件 :137-140）
        assertEquals(167, slider.slider!!.divisions)
        assertEquals("24h", slider.value)
        assertEquals("168h", spec(
            SettingsPageState(
                autoRefresh = AutoRefreshState(
                    enabled = true,
                    mode = CourseAutoRefreshMode.INTERVAL_HOURS,
                    intervalHours = 168,
                ),
            ),
        ).row("general.autoRefresh.interval").value)
    }

    @Test
    fun `每天定时模式出现时刻行且没有间隔滑杆`() {
        // course_auto_refresh_settings.dart:148-153
        val page = spec(
            SettingsPageState(
                autoRefresh = AutoRefreshState(
                    enabled = true,
                    mode = CourseAutoRefreshMode.DAILY_AT,
                    dailyMinuteOfDay = 7 * 60 + 30,
                ),
            ),
        )
        assertEquals(
            listOf(
                "general.autoRefresh.switch",
                "general.autoRefresh.mode",
                "general.autoRefresh.dailyTime",
                "general.autoRefresh.tryNow",
            ),
            page.group("general.autoRefresh").childRowIds(),
        )
        val daily = page.row("general.autoRefresh.dailyTime")
        assertEquals("每天更新时刻", daily.title)
        // 时刻是**动态取值**（今天选到几点就显示几点），按模型口径放 value；
        // details 留给来自 ARB 的静态行尾文案
        assertEquals("07:30", daily.value)
        assertNull(daily.details)
        assertEquals(MiuixRowComponent.ARROW, daily.component)
    }

    @Test
    fun `每次打开模式既无间隔滑杆也无时刻行`() {
        // 同文件 :131/:148 两个 if 都不成立
        assertEquals(
            listOf(
                "general.autoRefresh.switch",
                "general.autoRefresh.mode",
                "general.autoRefresh.tryNow",
            ),
            spec(
                SettingsPageState(
                    autoRefresh = AutoRefreshState(
                        enabled = true,
                        mode = CourseAutoRefreshMode.EVERY_LAUNCH,
                    ),
                ),
            ).group("general.autoRefresh").childRowIds(),
        )
    }

    @Test
    fun `立即试一次行的文案`() {
        // course_auto_refresh_settings.dart:154-158
        val row = spec(SettingsPageState(autoRefresh = AutoRefreshState(enabled = true)))
            .row("general.autoRefresh.tryNow")
        assertEquals("立即试一次", row.title)
        assertEquals("不等时间窗，马上跑一次", row.subtitle)
        assertEquals(SettingsAction.RUN_NOW, row.action)
    }

    @Test
    fun `底部灰字四种拼法`() {
        // course_auto_refresh_settings.dart:226-240 + :246-252 的短格式
        assertEquals(
            "到点自动抓一次教务课表",
            SettingsGeneralPage.autoRefreshSummary(AutoRefreshState(enabled = false)),
        )
        assertEquals(
            "还没成功更新过",
            SettingsGeneralPage.autoRefreshSummary(AutoRefreshState(enabled = true)),
        )
        assertEquals(
            "上次 9-21 07:30",
            SettingsGeneralPage.autoRefreshSummary(
                AutoRefreshState(enabled = true, lastSuccessLabel = "9-21 07:30"),
            ),
        )
        assertEquals(
            "上次 9-21 07:30 · 下次约 9-22 07:30",
            SettingsGeneralPage.autoRefreshSummary(
                AutoRefreshState(
                    enabled = true,
                    lastSuccessLabel = "9-21 07:30",
                    nextRunLabel = "9-22 07:30",
                ),
            ),
        )
    }

    @Test
    fun `短日期格式月不补零日补零`() {
        // course_auto_refresh_settings.dart:246-252
        assertEquals("9-21 07:30", SettingsGeneralPage.shortDateTime(9, 21, 7, 30))
        assertEquals("10-05 00:00", SettingsGeneralPage.shortDateTime(10, 5, 0, 0))
    }

    @Test
    fun `时刻读数两位补零`() {
        // course_auto_refresh_settings.dart:216-220
        assertEquals("07:30", SettingsGeneralPage.formatMinuteOfDay(7 * 60 + 30))
        assertEquals("00:00", SettingsGeneralPage.formatMinuteOfDay(0))
        assertEquals("23:59", SettingsGeneralPage.formatMinuteOfDay(23 * 60 + 59))
    }

    // ---------------------------------------------------------- 写盘语义

    @Test
    fun `AI 行导航到助手其他行保持原动作`() {
        // 每行的 onChanged 都进 _updateDraft → _enqueuePersist
        val page = spec(SettingsPageState(autoRefresh = AutoRefreshState(enabled = true)))
        page.rows().filterNot { it.id == "general.ai" }.forEach { row ->
            assertNull("行 ${row.id} 不应有导航目标", row.actionTarget)
        }
        assertEquals(SettingsAction.WRITE_SETTING, page.row("general.haptics").action)
        assertEquals(SettingsAction.WRITE_SETTING, page.row("general.transitionSpeed").action)
        assertEquals(SettingsAction.NAVIGATE, page.row("general.ai").action)
        assertEquals("/ai/assistant", page.row("general.ai").actionTarget)
    }
}
