package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.InMemoryKeyValueStore
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.ScheduleItem
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * courses 导入收尾两项缺口的反例测试（F32 第二批）：
 *
 * 1. **节次扩容**：脚本课排到当前节次表之外时必须把表扩到覆盖它——
 *    不扩的话那些课读不到钟点、在课表上根本显示不出来（用户可感知的数据丢失）。
 * 2. **导入随机配色**：颜色按「色板 + 洗牌」派生、同名同教师同色，
 *    不写死、不由课 id 决定跨导入稳定性（旧版口径：每次导入重新洗牌）。
 */
class WarehouseCoursesImportApplyTest {

    private fun course(
        id: String,
        name: String = "课程$id",
        endSection: Int = 2,
        color: String = "#ABCDEF",
        day: Int = 1,
        weeks: List<Int> = listOf(1, 2),
        startTime: String = "",
        endTime: String = "",
        hasCustomTime: Boolean = false,
    ) = Course(
        id = id,
        name = name,
        teacher = "教师",
        location = "教室",
        dayOfWeek = day,
        startSection = endSection,
        endSection = endSection,
        startTime = startTime,
        endTime = endTime,
        hasCustomTime = hasCustomTime,
        customWeeks = weeks,
        color = color,
    )

    private fun scheduleItem(id: String) = ScheduleItem(
        id = id,
        title = "自建日程$id",
        startDate = LocalDateTime.of(2026, 9, 7, 0, 0),
        endDate = LocalDateTime.of(2026, 9, 7, 0, 0),
        startTime = "09:00",
        endTime = "10:00",
        createdAt = LocalDateTime.of(2026, 9, 1, 0, 0),
        updatedAt = LocalDateTime.of(2026, 9, 1, 0, 0),
    )

    /** 带一份档案（可含日程 / 自定义设置）的仓储；[store] 用来注入落盘失败。 */
    private fun repositoryWithProfile(
        courses: List<Course> = emptyList(),
        settings: TimetableSettings = TimetableSettings.defaults(),
        scheduleItems: List<ScheduleItem> = emptyList(),
        store: (InMemoryKeyValueStore) -> KeyValueStore = { it },
    ): TimetableRepository {
        val profile = TimetableProfile(
            id = "p1",
            name = "默认课表",
            courses = courses,
            scheduleItems = scheduleItems,
            settings = settings,
            currentWeek = 1,
            createdAt = LocalDateTime.of(2026, 9, 1, 0, 0),
            lastUsedAt = LocalDateTime.of(2026, 9, 1, 0, 0),
        )
        val raw = InMemoryKeyValueStore(
            mapOf("timetable_profiles" to MiniJson.encode(listOf(profile.toJson()))),
        )
        return TimetableRepository(TimetableStore(store(raw)))
    }

    /** 指定 key 的第 N 次写入失败（正数 = 第 N 次；-1 = 每次）。 */
    private class FailingWriteStore(
        private val delegate: InMemoryKeyValueStore,
        private val failKey: String,
        private val failOnMatch: Int,
    ) : KeyValueStore by delegate {
        private var matchCount = 0

        override fun putString(key: String, value: String) {
            if (key == failKey) {
                matchCount += 1
                if (failOnMatch < 0 || matchCount == failOnMatch) {
                    throw IllegalStateException("disk_full")
                }
            }
            delegate.putString(key, value)
        }
    }

    private fun repositoryWith(vararg extraPairs: Pair<String, String>): TimetableRepository {
        val raw = InMemoryKeyValueStore(extraPairs.toMap())
        return TimetableRepository(TimetableStore(raw))
    }

    private fun request(
        courses: List<Course>,
        replaceExisting: Boolean = true,
        expandSections: Boolean = true,
    ) = WarehouseCoursesImportApply.Request(
        courses = courses,
        semesterStartDate = LocalDate.of(2026, 9, 7),
        replaceExisting = replaceExisting,
        preserveLocalColors = true,
        expandSections = expandSections,
    )

    @Test
    fun `网页确认日期优先于回放并从原课改首周后只顺延一次`() {
        val repo = repositoryWithProfile()
        val writer = ImportConfirmation(repo, "p1")
        val web = warehouseCourseConfigResolution(mapOf("semesterStartDate" to "2026-09-07", "semesterTotalWeeks" to 18))
        val recorded = mapOf("semesterConfig" to mapOf("startDate" to "2026-03-02", "firstCourseWeek" to 4))
        val draft = requireNotNull(WarehouseCoursesImportApply.review(
            writer, listOf(course("a", weeks = listOf(2))), web, 2, recorded,
        ))
        assertEquals(SemesterStart.WebConfirmed(LocalDate.parse("2026-09-07").atStartOfDay()), draft.calendar.semesterStart)
        assertEquals(false, draft.showCalendar)
        assertEquals(LocalDate.parse("2026-09-21"), draft.alignment.firstLesson?.date)
        val edited = draft.copy(calendar = draft.calendar.copy(weekOffset = 2))
        val result = WarehouseCoursesImportApply.apply(writer, requireNotNull(edited.confirmation()), false)
        assertEquals(WarehouseCoursesImportApply.Result.Done(1), result)
        assertEquals(listOf(4), repo.snapshot.courses.single().activeWeeks)
        assertEquals(web.semesterStartDate, repo.snapshot.settings.semesterStartDate)
        assertEquals(18, repo.snapshot.settings.semesterWeekCount)
    }

    @Test
    fun `没有有效日期不沿用今天或旧表日期且补选后取消不写入`() {
        val settings = TimetableSettings.defaults().copy(semesterStartDate = LocalDate.parse("2026-03-02").atStartOfDay())
        val repo = repositoryWithProfile(listOf(course("old")), settings)
        val before = repo.snapshot
        val writer = ImportConfirmation(repo, "p1")
        val invalid = warehouseCourseConfigResolution(mapOf("semesterStartDate" to "2026-02-30"))
        val draft = requireNotNull(WarehouseCoursesImportApply.review(writer, listOf(course("a")), invalid, null, null))
        assertTrue(draft.showCalendar)
        assertNull(draft.calendar.semesterStart.date)
        assertNull(draft.confirmation())
        val edited = draft.withStartDate(LocalDate.parse("2026-09-07")).copy(editingCalendar = false)
        assertEquals(false, edited.showCalendar)
        assertTrue(writer.cancel())
        assertEquals(ImportConfirmation.Result.Unavailable, writer.confirm(requireNotNull(edited.confirmation())))
        assertEquals(before, repo.snapshot)
    }

    @Test
    fun `录制学期可单独提供日期和首课周但仍须确认才入库`() {
        val repo = repositoryWithProfile(listOf(course("old")))
        val before = repo.snapshot
        val recorded = mapOf(
            "semesterConfig" to mapOf("startDate" to "2026-09-07", "firstCourseWeek" to 2L),
            "replaceExisting" to true,
        )
        val draft = requireNotNull(WarehouseCoursesImportApply.review(
            ImportConfirmation(repo, "p1"), listOf(course("a")), null, null, recorded,
        ))
        assertEquals(false, draft.showCalendar)
        assertTrue(draft.replaceExisting)
        assertEquals(LocalDate.parse("2026-09-14"), draft.alignment.firstLesson?.date)
        assertEquals(before, repo.snapshot)
    }

    @Test
    fun currentSemesterReplayCanWriteWithoutAnotherConfirmation() {
        val repo = repositoryWithProfile(listOf(course("old")))
        val writer = ImportConfirmation(repo, "p1")
        val recorded = mapOf(
            "semesterConfig" to mapOf("startDate" to "2026-09-07", "firstCourseWeek" to 2),
            "replaceExisting" to false,
        )
        val draft = requireNotNull(WarehouseCoursesImportApply.review(writer, listOf(course("new")), null, null, recorded))
        val confirmation = requireNotNull(WarehouseCoursesImportApply.automaticConfirmation(
            draft, recorded, LocalDate.parse("2026-10-01"),
        ))
        assertEquals(com.mutx163.qingyu.pages.import.ImportReviewMode.Update, confirmation.mode)
        assertEquals(listOf(2, 3), confirmation.courses.single().activeWeeks)
        assertEquals(WarehouseCoursesImportApply.Result.Done(1), WarehouseCoursesImportApply.apply(writer, confirmation, false))
        assertEquals(2, repo.snapshot.courses.size)
    }

    @Test
    fun replayNeedsReviewForMissingChoiceExpiredSemesterAndInsufficientSections() {
        val repo = repositoryWithProfile(listOf(course("old")))
        val recorded = mapOf(
            "semesterConfig" to mapOf("startDate" to "2026-09-07"),
            "replaceExisting" to true,
        )
        val draft = requireNotNull(WarehouseCoursesImportApply.review(
            ImportConfirmation(repo, "p1"), listOf(course("new")), null, null, recorded,
        ))
        val today = LocalDate.parse("2026-10-01")
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(draft, null, today))
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(draft, recorded - "replaceExisting", today))
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(draft, recorded, LocalDate.parse("2027-09-01")))
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(draft, recorded, LocalDate.parse("2026-09-06")))
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(
            draft.withStartDate(LocalDate.parse("2026-09-14")), recorded, today,
        ))
        val oversized = requireNotNull(WarehouseCoursesImportApply.review(
            ImportConfirmation(repo, "p1"), listOf(course("new", endSection = 30)), null, null, recorded,
        ))
        assertNull(WarehouseCoursesImportApply.automaticConfirmation(oversized, recorded, today))
        assertEquals(listOf("old"), repo.snapshot.courses.map { it.id })
    }

    @Test
    fun replayConfigUsesRecordedSemesterAndStopsWhenWebsiteChangesSemester() {
        val recorded = mapOf("semesterConfig" to mapOf(
            "startDate" to "2026-09-07", "firstCourseWeek" to 2, "weekCount" to 20,
        ))
        val today = LocalDate.parse("2026-10-01")
        val values = requireNotNull(WarehouseCoursesImportApply.replayCourseConfig(emptyMap(), recorded, today))
        assertEquals("2026-09-07", values["semesterStartDate"])
        assertEquals(2, values["firstCourseWeek"])
        assertEquals(20, values["semesterTotalWeeks"])
        assertNull(WarehouseCoursesImportApply.replayCourseConfig(
            mapOf("semesterStartDate" to "2026-09-14"), recorded, today,
        ))
        assertNull(WarehouseCoursesImportApply.replayCourseConfig(emptyMap(), recorded, LocalDate.parse("2027-02-01")))
        assertNull(WarehouseCoursesImportApply.replayCourseConfig(emptyMap(), emptyMap<String, Any?>(), today))
    }

    // ── 节次扩容 ─────────────────────────────────────────────────────

    @Test
    fun `课排在当前节次表之外时扩节后导入的课才有钟点可用`() {
        val repository = repositoryWith()
        // 默认节次表 10 节；课程排到第 12 节——不扩节这课读不到钟点。
        val courses = listOf(course("c1", endSection = 12))
        assertEquals(10, repository.snapshot.settings.sections.size)

        val result = WarehouseCoursesImportApply.apply(repository, request(courses))

        assertTrue("扩节导入应成功", result is WarehouseCoursesImportApply.Result.Done)
        val sections = repository.snapshot.settings.sections
        assertTrue(
            "节次表必须扩到覆盖第 12 节（不扩 = 课没有钟点 = 课表上显示不出来）",
            sections.size >= 12,
        )
        // 课本身落库（可见性的另一半）。
        assertTrue(repository.snapshot.courses.any { it.id == "c1" })
        // 补出来的节次时间必须是合法钟点（锚点推算，不是凌晨绕回）。
        val section12 = sections[11]
        assertTrue(section12.startTime.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(section12.endTime > section12.startTime)
    }

    @Test
    fun `用户不同意扩节时设置保持原样`() {
        val repository = repositoryWith()
        val before = repository.snapshot.settings.sections

        val result = WarehouseCoursesImportApply.apply(
            repository,
            request(listOf(course("c1", endSection = 12)), expandSections = false),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Done)
        assertEquals(before, repository.snapshot.settings.sections)
    }

    @Test
    fun `扩节只追加不改已有节次的时间`() {
        val repository = repositoryWith()
        val before = repository.snapshot.settings.sections

        WarehouseCoursesImportApply.apply(repository, request(listOf(course("c1", endSection = 12))))

        val after = repository.snapshot.settings.sections
        assertEquals(before, after.take(before.size))
    }

    @Test
    fun `一条结束时间都解析不出时补不满如实失败且不写任何东西`() {
        val repository = repositoryWith()
        // 整表时间全坏：没有可靠锚点，继续补只能凭空编时间——按 service message 失败。
        repository.updateSettings(
            repository.snapshot.settings.copy(sections = listOf(SectionTime("", ""))),
        )
        val coursesBefore = repository.snapshot.courses

        val result = WarehouseCoursesImportApply.apply(
            repository,
            request(listOf(course("c1", endSection = 12))),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Failed)
        val message = (result as WarehouseCoursesImportApply.Result.Failed).serviceMessage
        assertTrue(
            "失败必须带 section_count_below_usage 服务码（供 localize 成用户可读文案）",
            message?.startsWith("section_count_below_usage") == true,
        )
        // 不写任何东西：设置与课程都保持导入前。
        assertEquals(listOf(SectionTime("", "")), repository.snapshot.settings.sections)
        assertEquals(coursesBefore, repository.snapshot.courses)
    }

    /**
     * P0-3 的核心反例：**课程落盘抛错时，本层先写的开学日 / 周数 / 节次必须一起退回**。
     *
     * 旧实现只断言「结果是 Failed」——同一条用例里节次已经从 10 扩到 12、开学日已经
     * 写成 2026-09-07，界面报「导入失败」而盘上留着半套设置。这里直接断言设置与
     * 课程都回到导入前，改回旧行为必红。
     */
    @Test
    fun `落盘失败时必须回滚开学日与节次`() {
        val broken = TimetableRepository(
            TimetableStore(
                FailingWriteStore(
                    InMemoryKeyValueStore(emptyMap()),
                    "timetable_profiles",
                    failOnMatch = -1,
                ),
            ),
        )
        val settingsBefore = broken.snapshot.settings

        val result = WarehouseCoursesImportApply.apply(
            broken,
            request(listOf(course("c1", endSection = 12))),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Failed)
        assertNull((result as WarehouseCoursesImportApply.Result.Failed).serviceMessage)
        assertEquals(
            "节次必须退回导入前的 10 节（旧实现会留在 12 节）",
            settingsBefore,
            broken.snapshot.settings,
        )
        assertNull(
            "开学日不许残留（旧实现会留下 2026-09-07）",
            broken.snapshot.settings.semesterStartDate,
        )
        assertTrue("课没进，课表必须还是空的", broken.snapshot.courses.isEmpty())
    }

    /**
     * 覆盖导入写盘失败时，**自建日程也要还原**（内存态清空发生在写盘之前）。
     */
    @Test
    fun `覆盖导入写盘失败时自建日程还原`() {
        val repository = repositoryWithProfile(
            courses = listOf(course("old", name = "旧课")),
            scheduleItems = listOf(scheduleItem("s1")),
            store = { raw -> FailingWriteStore(raw, "timetable_profiles", failOnMatch = 2) },
        )

        val result = WarehouseCoursesImportApply.apply(
            repository,
            request(listOf(course("new", name = "新课", day = 3)), replaceExisting = true),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Failed)
        assertEquals(
            "写回失败后自建日程必须还在",
            listOf("s1"),
            repository.snapshot.scheduleItems.map { it.id },
        )
        assertEquals(listOf("旧课"), repository.snapshot.courses.map { it.name })
    }

    /**
     * 导入成功**一律**按今天重算当前周（对齐发布版）：开学日没变也要算。
     *
     * 这条同时锁住 P0-3 的连带问题——上一次失败若已把开学日写进盘，重试时开学日
     * 已经相同，若只在「开学日变了」时重算，当前周会永远停在旧值。
     */
    @Test
    fun `开学日没变也按今天重算当前周`() {
        val start = LocalDateTime.now().minusDays(14).toLocalDate().atStartOfDay()
        val existing = course(
            "c1",
            name = "数学",
            day = 2,
            weeks = listOf(1, 2),
            startTime = "08:00",
            endTime = "09:40",
            hasCustomTime = true,
        )
        val repository = repositoryWithProfile(
            courses = listOf(existing),
            settings = TimetableSettings.defaults().copy(
                semesterStartDate = start,
                semesterWeekCount = 20,
            ),
        )
        assertEquals("导入前停在第 1 周", 1, repository.snapshot.currentWeek)

        val result = WarehouseCoursesImportApply.apply(
            repository,
            request(listOf(existing.copy(id = "imported-id")), replaceExisting = false)
                .copy(semesterStartDate = start.toLocalDate()),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Done)
        val expected = WeekCalculator.weekForDate(
            date = LocalDateTime.now(),
            semesterStart = start,
            semesterWeekCount = 20,
            fallback = 1,
        )
        assertTrue("开学两周，今天应落在第 3 周（实际 $expected）", expected >= 3)
        assertEquals(
            "开学日没变也必须按今天重算当前周",
            expected,
            repository.snapshot.currentWeek,
        )
    }

    @Test
    fun `需要节号与是否扩节的纯判据`() {
        assertEquals(0, WarehouseCoursesImportApply.requiredSectionCount(emptyList()))
        assertEquals(12, WarehouseCoursesImportApply.requiredSectionCount(listOf(course("a", endSection = 12))))
        assertTrue(
            WarehouseCoursesImportApply.needsExpansion(
                List(10) { SectionTime("08:00", "08:45") },
                12,
            ),
        )
        assertTrue(
            !WarehouseCoursesImportApply.needsExpansion(
                List(12) { SectionTime("08:00", "08:45") },
                12,
            ),
        )
    }

    // ── 随机配色（接线层） ────────────────────────────────────────────
    //
    // 配色算法本体（同种子确定派生 / 同名同教师同色 / 色板成员 / 文字色）已由
    // pages/import 域的 ImportSharedModelTest 与 ImportFlowModelTest 逐条覆盖；
    // 那两个文件不在本域 L0 编译清单里，本域不重复测共享件。这里钉住
    // warehouse 宿主的接线与 R5（颜色不得写死，一律来自共享件色板派生）。

    @Test
    fun `宿主配色走共享件派生且不出现写死的色值`() {
        val source = readSource("WarehouseWebLoginHost.kt")
        val execution = readSource("WarehouseWebLoginImportExecution.kt")
        assertTrue("宿主必须调用独立的课程解析流程", source.contains("parseWarehouseCoursesImport("))
        assertTrue(
            "配色必须走共享件（ImportFlowModel → ImportSharedModel 色板派生）",
            execution.contains("ImportFlowModel.coursesWithOptionalRandomColors("),
        )
        assertTrue(
            "覆盖导入的本地色语义必须把本次随机配色开关交给共用确认逻辑",
            source.contains("WarehouseCoursesImportApply.apply(writer, review, plan.randomColorsEnabled)"),
        )
        // R5 反例：宿主源码里出现任何写死的十六进制色值都算违规——
        // 把配色换成写死色必红，颜色只能来自色板与主题。
        val hits = Regex("\"#[0-9A-Fa-f]{6}\"").findAll(source + execution).toList()
        assertTrue("宿主源码出现写死色值：${hits.map { it.value }}", hits.isEmpty())
    }

    // ── 宿主接线守卫（composeP1 不在 L0 编译范围） ────────────────────

    @Test
    fun `宿主必须在写回前做配色与扩节确认`() {
        val source = readSource("WarehouseWebLoginHost.kt")
        assertTrue("必须计算需要的节号", source.contains("draft.requiredMaxSection > draft.sections.size"))
        assertTrue("节次不够必须先问用户", source.contains("WarehouseSectionExpansionDialog("))
        assertTrue("落盘必须走收尾层", source.contains("WarehouseCoursesImportApply.apply("))
        assertTrue("失败的服务码必须本地化", source.contains("TimeSchemeServiceMessages.localize("))
    }

    /**
     * 读 composeP1 宿主源码，走**默认档**（剥注释、保留字符串）。
     *
     * 2026-11-14：原来直接 `readText()`——把 `WarehouseSectionExpansionDialog(` 这类接线
     * 注释掉，文本仍留在注释里，`contains` 照样成立。本文件必须保留字符串：宿主那条 R5
     * 反例数的是**写死的十六进制色值**（`"#RRGGBB"` 字面量），中性化会把它擦掉。
     */
    private fun readSource(fileName: String): String =
        readKotlinSourceNormalized(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/$fileName",
        )

    /**
     * J6：空课表导入必须像发布版一样**在第一次写入前 return 0**
     * （`_timetableImportParsedCourses` 第一行 `if (importedCourses.isEmpty) return 0;`）。
     * 旧防御路径会先写开学日/周数再按「无课可导」收尾，留下半套学期设置。
     */
    @Test
    fun `空课表导入不写任何设置`() {
        val repository = repositoryWithProfile(
            courses = listOf(course("old", name = "旧课")),
            settings = TimetableSettings.defaults().copy(semesterWeekCount = 18),
        )
        val beforeSettings = repository.snapshot.settings
        val beforeWeek = repository.snapshot.currentWeek

        val result = WarehouseCoursesImportApply.apply(
            repository,
            request(emptyList()).copy(semesterStartDate = LocalDate.of(2026, 9, 7)),
        )

        assertTrue(result is WarehouseCoursesImportApply.Result.Done)
        assertEquals(0, (result as WarehouseCoursesImportApply.Result.Done).importedCount)
        assertEquals("空导入不许写开学日/周数", beforeSettings, repository.snapshot.settings)
        assertEquals(beforeWeek, repository.snapshot.currentWeek)
        assertEquals(listOf("旧课"), repository.snapshot.courses.map { it.name })
    }
}
