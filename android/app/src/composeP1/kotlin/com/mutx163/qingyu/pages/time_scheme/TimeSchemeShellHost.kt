package com.mutx163.qingyu.pages.time_scheme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mutx163.qingyu.app.TimeSchemeEditorHost
import com.mutx163.qingyu.core.LocationTimeMatchLogic
import com.mutx163.qingyu.pages.ShellWiring

@Composable
internal fun TimeSchemeEditorShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val editingId = wiring.pendingTimeSchemeEditId
    if (editingId == null) {
        LaunchedEffect(Unit) { onBack() }
    } else {
        TimeSchemeEditorHost(
            repository = wiring.timetable,
            schemeId = editingId,
            onBack = {
                wiring.pendingTimeSchemeEditId = null
                onBack()
            },
        )
    }
}

@Composable
internal fun LocationMatchShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    val snapshot = wiring.timetable.snapshot
    LocationTimeMatchHost(
        snapshot = snapshot,
        groups = snapshot.locationTimeGroups,
        // 模板 id → 名字，保持快照里的原顺序（编辑页默认选第一套）。
        schemeNames = snapshot.timeSchemes.associate { it.id to it.name },
        // 课表地点候选（去重、去空白），给编辑页的楼栋关键词挑选用。
        availableLocations = snapshot.courses
            .map { it.location.trim() }
            .filter { it.isNotEmpty() }
            .distinct(),
        onBack = onBack,
        onSaveGroups = { groups ->
            // 落盘失败会抛错，宿主据此不回显、给「保存失败」——不能吞掉异常。
            // `resync = true`：分组变了就必须按新分组重算课程钟点（Dart 三个 CRUD
            // 入口 createGroup/updateGroup/deleteGroup 都跟着 resyncAllProfiles，
            // `timetable_location_rule_service.dart:199-205 / 236-240 / 256-260`）。
            // 少了它，界面上模板名变了、课表时间仍是旧楼的节次（仓储
            // `updateLocationTimeGroupsLocked` 的 `if (!resync)` 早退分支）。
            wiring.timetable.updateLocationTimeGroups(groups, resync = true)
        },
        // 确认框正文里的「命中 N 门」：用**当前生效的分组**现算，
        // 与 Dart `_applyToActive` 的 `provider.matchLocationTime(course.location)`
        // 逐条同口径（`location_time_match_screen.dart:171-173`）。
        matchedCourseCount = { groups ->
            snapshot.courses.count {
                LocationTimeMatchLogic.match(it.location, groups) != null
            }
        },
        onApplyActive = { groups ->
            // 「重新匹配当前课表」：纯逻辑在 `LocationTimeApplyLogic`，这里只做
            // 「算 → 有新东西才落盘 → 把统计回给宿主」（Dart `applyLocationTimeRulesToActiveProfile`）。
            // `groups` 由宿主传入（列表里当前那份，也是确认框算命中数用的那份）；
            // 不用 `snapshot.locationTimeGroups` 是为了避开「刚保存、还没重组」那一下
            // 弹窗数与执行口径不一致的窄窗口。
            val plan = LocationTimeApplyLogic.plan(
                courses = snapshot.courses,
                schemes = snapshot.timeSchemes,
                settings = snapshot.settings,
                locationTimeGroups = groups,
                scheduleDateRules = snapshot.scheduleDateRules,
            )
            if (plan.stats.hasChanges) {
                // 与 Dart 一致：没有任何变化就不落盘（只在有更新时写）。
                // `replaceActiveProfileContent` 是「先落盘、成功才改内存」，失败会抛错，
                // 宿主据此弹「保存失败」，不会出现「报了成功、盘上没变」。
                wiring.timetable.replaceActiveProfileContent(
                    courses = plan.courses,
                    tasks = wiring.timetable.tasks,
                    exams = wiring.timetable.exams,
                )
            }
            plan.stats
        },
    )
}
