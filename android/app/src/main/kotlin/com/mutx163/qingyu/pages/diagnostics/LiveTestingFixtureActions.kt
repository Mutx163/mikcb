package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.widgetdata.LiveTestingFixtureData
import com.mutx163.qingyu.widgetdata.SectionTimeData
import java.time.LocalDateTime

/**
 * 临时测试课程页的**四个交互**（纯 Kotlin，源：`lib/services/live_testing_fixture_service.dart` 481 行）。
 *
 * ## 为什么是「端口 + 纯逻辑」而不是直接摸仓储
 *
 * Dart 侧同一套写法：服务自己声明窄端口 [LiveTestingFixtureHost]，宿主适配器
 * （`lib/providers/live_testing_fixture_access.dart`）在 providers 层实现它。
 * Kotlin 侧由 [RepositoryFixtureHost] 适配纯 Kotlin 仓储，JVM 测试直接验证真实读写。
 *
 * ## 已移植 / 未移植（诚实清单）
 *
 * | Dart | 本文件 | 说明 |
 * |---|---|---|
 * | `removeAllFixtureCourses`（:398-410） | [clear] | 只删 `live_test_` 前缀的课；**用户真课原样留下** |
 * | `installSectionGrid`（:414-442） | [installGrid] | 24 段整点节次 + 每节一门夹具课 |
 * | `upsertTimedFixtureCourse`（:444-480） | [upsertTimed] | 只挪钟点、节次下标不动（周网格位置稳定） |
 * | `ensureHourlyTimeScheme`（:142-178） | [RepositoryFixtureHost.applySections] | 独立测试作息，清除时恢复原作息 |
 * | `triggerLiveUpdateTestForSectionSlot`（`live_testing_trigger.dart`） | **写课半步在本文件** | 生产刷新半步（快照同步 + reschedule）在 `app/LiveTestTriggerNative.kt` 的 [LiveTestTrigger.productionRefresh]，宿主按 Dart 顺序（写课 → 刷新）串接 |
 */
object LiveFixtureActions {

    /** 24 时段测试方案的固定名字（Dart `LiveTestingFixtureService.timeSchemeName`）。 */
    const val TIME_SCHEME_NAME: String = "超级岛测试24时段"

    /** 导入来源标记（Dart `installSectionGrid` 的 `source: 'live_testing_fixture'`）。 */
    const val IMPORT_SOURCE: String = "live_testing_fixture"

    /** 装课时的空节次表错误（Dart `StateError('测试时间方案没有节次，无法安装测试课表')`）。 */
    const val EMPTY_SECTIONS_FOR_INSTALL: String = "测试时间方案没有节次，无法安装测试课表"

    /** 写测试课时的空节次表错误（Dart `StateError('当前课表没有节次时间，无法写入测试课')`）。 */
    const val EMPTY_SECTIONS_FOR_TIMED: String = "当前课表没有节次时间，无法写入测试课"

    /**
     * 清空夹具课（Dart `removeAllFixtureCourses`，:398-410）。
     *
     * **硬要求：只删 `live_test_` 前缀的课，用户真实课程一门都不能少。**
     * 实现方式是「按真快照重算整份课程列表再一次性替换」——不是逐条 `deleteCourse`，
     * 因为逐条删会每删一门落一次盘、通知一次，24 门就是 24 次闪屏；更重要的是
     * 那样必须依赖「删的 id 确实来自快照」这件事在调用点成立，而这里把它变成
     * 纯函数的一部分（[splitCourses]），单测能直接钉住。
     *
     * @return 删掉的夹具课门数（0 表示本来就没有）
     */
    fun clear(host: LiveTestingFixtureHost): Int {
        val courses = host.courses()
        val fixtureIds = courses.filter { LiveTestingFixtureData.isFixtureCourse(it) }.map { it.id }
        if (fixtureIds.isNotEmpty()) {
            val (_, userCourses) = splitCourses(courses)
            host.replaceCourses(userCourses)
        }
        host.restoreSections()
        return fixtureIds.size
    }

    /**
     * 安装 24 时段测试课表（Dart `installSectionGrid`，:414-442）。
     *
     * 顺序与 Dart 一致：先清旧夹具课 → 套用 24 段整点节次 → 每节装一门夹具课。
     *
     * 由宿主创建或复用独立测试作息，并保存原作息供清除时恢复。
     *
     * @return 装入的测试课门数
     */
    fun installGrid(
        host: LiveTestingFixtureHost,
        now: LocalDateTime,
        semesterWeekCount: Int,
    ): Int {
        // 1. 先清旧夹具（Dart :416；装两次不会翻倍）。
        clear(host)
        val (_, userCourses) = splitCourses(host.courses())
        // 2. 24 段整点节次（Dart buildHourlySections，:116-126）。
        val sections = LiveTestingFixtureData.buildHourlySections()
        if (sections.isEmpty()) throw IllegalStateException(EMPTY_SECTIONS_FOR_INSTALL)
        // 3. 套用节次表，让左栏时间与课程一致（Dart applyTimeScheme）。
        host.applySections(sections)
        // 4. 每节一门夹具课（Dart buildSectionGrid，:226-242），今天周几就排周几。
        val dayOfWeek = now.dayOfWeek.value
        val grid = sections.mapIndexed { index, section ->
            LiveTestingFixtureData.buildSlotTemplate(
                sectionNumber = index + 1,
                section = section,
                dayOfWeek = dayOfWeek,
                semesterWeekCount = semesterWeekCount,
            )
        }
        // 5. 一次落盘：用户原有的课一门不动，只把夹具课追加在后面（Dart replaceExisting:false）。
        host.replaceCourses(userCourses + grid)
        return grid.size
    }

    /**
     * 把某一节的夹具课改成「[leadMinutes] 分钟后上课」（Dart `upsertTimedFixtureCourse`，:444-480）。
     *
     * 节次下标不动（`startSection/endSection` 保持模板值），只挪钟点——周网格位置稳定，
     * 超级岛按自由时钟选课。**临近午夜**会生成跨日钟点（例如 23:59 → 00:02），此时
     * `buildTimedTestCourse` 抛 `IllegalStateException`，本方法原样上抛（调用方弹错误提示）。
     *
     * @return 写进去的那门课
     */
    fun upsertTimed(
        host: LiveTestingFixtureHost,
        sectionNumber: Int,
        now: LocalDateTime,
        leadMinutes: Long,
        note: String? = null,
    ): Course {
        val settings = host.settings()
        val sections = settings.sections
        if (sections.isEmpty()) throw IllegalStateException(EMPTY_SECTIONS_FOR_TIMED)
        // Dart `sectionNumber.clamp(1, sections.length)`。
        val clampedSection = sectionNumber.coerceIn(1, sections.size)
        val section = sections[clampedSection - 1]
        val existing = host.courses().firstOrNull {
            it.id == LiveTestingFixtureData.fixtureIdForSection(clampedSection)
        }
        val template = existing ?: LiveTestingFixtureData.buildSlotTemplate(
            sectionNumber = clampedSection,
            section = toSectionTimeData(section),
            dayOfWeek = now.dayOfWeek.value,
            semesterWeekCount = settings.semesterWeekCount,
        )
        val timedCourse = LiveTestingFixtureData.buildTimedTestCourse(
            template = template,
            now = now,
            leadMinutes = leadMinutes,
        )
        if (existing == null) {
            host.addCourse(timedCourse)
        } else {
            host.updateCourse(timedCourse)
        }
        // `note` 与 Dart 同一口径：null 表示沿用模板自带的备注，不覆盖。
        return if (note == null) timedCourse else timedCourse.copy(note = note)
    }

    /**
     * 把快照里的课程分成「夹具课」与「用户真课」（Dart `isFixtureCourse` 的分组形态）。
     *
     * @return 夹具课程 + 用户课程（两者都保持原顺序）
     */
    fun splitCourses(courses: List<Course>): Pair<List<Course>, List<Course>> =
        courses.filter { LiveTestingFixtureData.isFixtureCourse(it) } to
            courses.filterNot { LiveTestingFixtureData.isFixtureCourse(it) }

    /** 节次换算：core 的 [SectionTime] → widgetdata 的 [SectionTimeData]（同字段同口径）。 */
    fun toSectionTimeData(section: SectionTime): SectionTimeData =
        SectionTimeData(startTime = section.startTime, endTime = section.endTime)
}

/**
 * 夹具安装/清理/触发需要的宿主窄面（Dart `LiveTestingFixtureHost`，:15-48）。
 *
 * 仓储实现见 [RepositoryFixtureHost]，页面只负责调用动作并显示结果。
 */
interface LiveTestingFixtureHost {

    /** 课表里的全部课程（活动档案的真快照）。 */
    fun courses(): List<Course>

    /** 课表设置（只读：`sections` / `semesterWeekCount`）。 */
    fun settings(): TimetableSettings

    /** 新增一门课。 */
    fun addCourse(course: Course)

    /** 覆盖已有课程（按 id）。 */
    fun updateCourse(course: Course)

    /**
     * **一次性**替换活动档案的课程列表（保留作业 / 考试 / 日程）。
     *
     * 为什么要有它：Dart 装课走 `importParsedCourses`（一次写一次通知），清空走逐条
     * `deleteCourse`。Kotlin 侧若逐条删，24 门就是 24 次落盘 + 24 次重组；而且
     * 「不得误删用户课程」这条硬要求只有在「整份重算」的形态下才能被单测直接钉住。
     */
    fun replaceCourses(courses: List<Course>)

    /** 套用独立测试作息，并保存当前档案的原作息。 */
    fun applySections(sections: List<SectionTimeData>)

    /** 清除测试课程后恢复原作息，保留用户后来主动切换的作息。 */
    fun restoreSections()
}

internal class RepositoryFixtureHost(
    private val repository: TimetableRepository,
) : LiveTestingFixtureHost {
    override fun courses(): List<Course> = repository.snapshot.courses

    override fun settings(): TimetableSettings = repository.snapshot.settings

    override fun addCourse(course: Course) {
        repository.addCourse(course)
    }

    override fun updateCourse(course: Course) {
        repository.updateCourse(course)
    }

    override fun replaceCourses(courses: List<Course>) {
        repository.replaceActiveProfileContent(courses, repository.tasks, repository.exams)
    }

    override fun applySections(sections: List<SectionTimeData>) {
        val current = repository.snapshot
        val next = sections.map { SectionTime(it.startTime, it.endTime) }
        val scheme = current.timeSchemes.firstOrNull {
            it.name == LiveFixtureActions.TIME_SCHEME_NAME && it.sections == next
        } ?: repository.createTimeScheme(LiveFixtureActions.TIME_SCHEME_NAME, next)
        repository.updateSettingsPatch(
            mapOf(
                RESTORE_KEY to mapOf(
                    "settings" to current.settings.toJsonString(),
                    "schemeId" to scheme.id,
                ),
            ),
        )
        repository.applyTimeScheme(scheme.id)?.let { error(it) }
    }

    override fun restoreSections() {
        val current = repository.snapshot
        val saved = repository.settingsJson()[RESTORE_KEY] as? Map<*, *>
        if (saved == null) {
            // 旧版夹具只改节次，清除时仍可由原作息 ID 找回模板。
            val original = current.timeSchemes.firstOrNull { it.id == current.activeTimeSchemeId } ?: return
            if (current.settings.sections == original.sections) return
            repository.applyTimeScheme(original.id)?.let { error(it) }
            return
        }
        if (current.activeTimeSchemeId == saved["schemeId"]) {
            val original = TimetableSettings.fromJsonString(saved["settings"] as String)
            repository.updateSettings(
                current.settings.copy(
                    sections = original.sections,
                    activeTimeSchemeId = original.activeTimeSchemeId?.takeIf { id ->
                        current.timeSchemes.any { it.id == id }
                    },
                ),
            )
            replaceCourses(courses().map(repository::syncCourseWithEffectiveTimeScheme))
        }
        repository.updateSettingsPatch(mapOf(RESTORE_KEY to null))
    }

    private companion object {
        const val RESTORE_KEY = "liveTestingFixtureTimeSchemeRestore"
    }
}
