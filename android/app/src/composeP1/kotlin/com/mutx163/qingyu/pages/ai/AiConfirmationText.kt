package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.pages.about.AboutUpdatePageStrings
import com.mutx163.qingyu.pages.diagnostics.PerfReportStrings
import com.mutx163.qingyu.pages.diagnostics.LiveFixtureStrings
import com.mutx163.qingyu.pages.export.ExportStrings
import com.mutx163.qingyu.pages.export.IcsExportLogic
import com.mutx163.qingyu.pages.guide.GuideStrings
import com.mutx163.qingyu.pages.import.warehouse.WarehouseStrings
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.SettingsStringsExt3
import com.mutx163.qingyu.pages.statistics.StatisticsStrings
import com.mutx163.qingyu.pages.sync.*
import com.mutx163.qingyu.pages.task.TaskStrings
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings as Scheme
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.pages.timetable.day.DayViewStrings
import com.mutx163.qingyu.pages.transfer.DataTransferLogic
import com.mutx163.qingyu.pages.transfer.TransferDiffSummary
import com.mutx163.qingyu.pages.transfer.TransferStrings

internal fun aiConfirmationText(
    request: AiUserActionRequest,
    payload: Map<*, *>,
    snapshot: TimetableSnapshot,
): Pair<String, String> {
    val profile = snapshot.profiles.firstOrNull { it.id == request.profileId }?.name ?: request.profileId.orEmpty()
    val action = payload["action"]
    when (request.pageId) {
        "ai_profile_change" -> {
            if (action == "delete") return TimetableStrings.deleteTimetableTitle.text to
                TimetableStrings.formatDeleteTimetableMessage(profile)
            return TimetableStrings.clearCoursesAction.text to TimetableStrings.formatClearCurrentTimetableMessage(profile)
        }
        "ai_timetable_undo" -> {
            val labels = (payload["sharedDomains"] as List<*>).map { domain ->
                when (AiSharedOperationDomain.valueOf(domain as String)) {
                    AiSharedOperationDomain.DATE_RULES -> Scheme.scheduleDateRuleSectionTitle.text
                    AiSharedOperationDomain.LOCATION_GROUPS -> Scheme.locationTimeMatchEntryTitle.text
                    AiSharedOperationDomain.TIME_SCHEMES -> Scheme.timeSchemeTitle.text
                }
            }
            return AiStrings.undo.text to labels.joinToString(" · ")
        }
        "ai_course_auto_refresh_confirm" -> {
            if (action == "undo") return WarehouseStrings.schoolCheckUndo.text to profile
            return WarehouseStrings.schoolUnbind.text to profile
        }
        "ai_warehouse_debug_save" -> return WarehouseStrings.saveDebugRecordAction.text to
            listOfNotNull(payload["name"], payload["url"], payload["script"]).joinToString("\n")
        "ai_warehouse_delete" -> {
            if (action == "delete_macro") return "${AiStrings.delete.text} · ${WarehouseStrings.quickImportAction.text}" to
                "${payload["schoolId"]} · ${payload["adapterId"]}"
            return WarehouseStrings.deleteDebugRecordTitle.text to
                WarehouseStrings.deleteDebugRecordMessage.filled("name", payload["id"] as String)
        }
        "ai_time_scheme_share", "ai_time_scheme_change" -> {
            fun describe(scheme: Map<*, *>): String {
                val times = (scheme["sections"] as List<*>).joinToString(" · ") { raw ->
                    val section = raw as Map<*, *>
                    "${section["startTime"]}–${section["endTime"]}"
                }
                return "${scheme["name"]}\n$times"
            }
            if (request.pageId == "ai_time_scheme_share") return Scheme.shareTimeSchemeTitle.text to describe(payload)
            if (action == "delete") return Scheme.deleteTimeSchemeTitle.text to
                Scheme.deleteTimeSchemeMessage.filled("name", payload["name"] as String)
            val before = payload["before"] as Map<*, *>
            val impact = AiStrings.schemeImpact.filled(
                "courses" to payload.count("affectedCourseCount").toString(),
                "times" to payload.count("affectedOccurrenceCount").toString(),
            )
            val courses = (payload["affectedCourses"] as List<*>).joinToString(" · ")
            val summary = listOf(impact, courses).filter(String::isNotBlank).joinToString("\n")
            if (action == "apply") return Scheme.applyToCurrentTimetable.text to
                "$profile · ${describe(before)}\n\n$summary"
            val after = payload["after"] as Map<*, *>
            return Scheme.editTimeSchemeTitle.text to
                "${AiStrings.before.text} · ${describe(before)}\n${AiStrings.after.text} · ${describe(after)}\n\n$summary"
        }
    }
    when (payload["operation"]) {
        "sync_disconnect" -> return request.title to "${payload["target"]}\n${payload["message"]}"
        "couple_disconnect" -> return CoupleStrings.coupleWebdavDisconnect.text to
            "${CoupleStrings.coupleTimetableTitle.text}\n${SyncStrings.cloudSyncDisconnectBody.text}"
        "couple_unlink" -> return CoupleStrings.coupleTimetableUnlinkConfirmTitle.text to
            CoupleStrings.coupleTimetableUnlinkConfirmMessage.text
        "sync_delete_backup" -> {
            val id = (payload["arguments"] as Map<*, *>)["id"] as String
            return SyncStrings.cloudBackupDeleteTitle.text to
                "${payload["target"]}\n$id\n${AiStrings.deleteBackupNotice.text}"
        }
    }
    when (request.title) {
        "sync_restore_backup" -> {
            val diff = payload["diff"] as Map<*, *>
            fun counts(key: String): RestoreDiffCounts? {
                val row = diff[key] as? Map<*, *> ?: return null
                return RestoreDiffCounts(row.count("added"), row.count("overridden"), row.count("removed"))
            }
            val summary = RestoreDiffSummary(counts("profiles"), counts("courses"), counts("timeSchemes"))
            val warning = "${payload["id"]}\n${AiStrings.restoreBackupNotice.text}"
            return SyncStrings.cloudBackupRestoreTitle.text to
                (listOf(warning) + RestoreDiffLogic.buildDiffLines(summary)).joinToString("\n")
        }
        "transfer_restore" -> {
            val scope = payload["scope"]
            val mode = payload["mode"]
            val title = when {
                mode == "new" -> TransferStrings.importAsNewTimetable.text
                mode == "merge" -> TransferStrings.selectImportModeMerge.text
                scope == "all_data" -> TransferStrings.qrTransferImportFullBackup.text
                scope == "current_timetable" -> TransferStrings.replaceCurrentTimetable.text
                else -> WarehouseStrings.courseImportOverwriteAction.text
            }
            val labels = mapOf(
                "courses" to ExportStrings.icsExportCourses.text, "exams" to ExportStrings.icsExportExams.text,
                "tasks" to TaskStrings.taskListTitle, "schedule_items" to ExportStrings.icsExportSchedules.text,
                "time_rules" to Scheme.scheduleDateRuleSectionTitle.text, "locations" to Scheme.locationTimeMatchEntryTitle.text,
                "time_schemes" to Scheme.timeSchemeTitle.text, "settings" to TimetableStrings.homeMenuSettingsTitle.text,
            )
            val lines = buildList {
                when (scope) {
                    "all_data" -> add(TransferStrings.qrTransferFullBackupWarning.text)
                    "time_template" -> add(Scheme.timeSchemeTitle.text)
                    "week_timetable" -> add(StatisticsStrings.statisticsWeeklyCourses.text)
                    "selected_course" -> add(TransferStrings.courseCountBullet.filled("count", 1))
                    "selected_courses" -> add(WarehouseStrings.courseImportTitle.text)
                    "current_timetable" -> add(TransferStrings.dataTransferProfileShareSubject.text)
                }
                if (mode != "new" && scope !in setOf("all_data", "time_template")) {
                    add(TransferStrings.currentTimetableBullet.filled("name", profile))
                }
                val rules = if (payload["sharedRulesIncluded"] == true) "✓" else "×"
                add("$rules ${Scheme.scheduleDateRuleSectionTitle.text} · ${Scheme.locationTimeMatchEntryTitle.text}")
                // 新建课表收到的是覆盖预览，不能把当前课表的差异当成删除或更新。
                if (mode == "new") return@buildList
                for (raw in payload["preview"] as List<*>) {
                    val row = raw as Map<*, *>
                    val label = labels.getValue(row["kind"] as String)
                    val summary = TransferDiffSummary(label, row.count("added"), row.count("updated"), row.count("removed"))
                    if (summary.added + summary.updated + summary.removed > 0) add(DataTransferLogic.diffSummaryLine(summary))
                }
            }
            return title to lines.joinToString("\n")
        }
        "calendar_remove" -> return ExportStrings.icsExportRemoveCalendarTitle.text to ExportStrings.icsExportRemoveCalendarBody.text
        "calendar_sync" -> {
            val name = IcsExportLogic.syncCalendarName(payload["profile"] as String)
            val count = DayViewStrings.scheduleCountSummary.filled("count", payload.count("events"))
            return ExportStrings.icsExportSyncCalendarTitle.text to "$count\n${ExportStrings.icsExportSyncCalendarBody.filled("calendarName", name)}"
        }
        "update_download" -> return AboutUpdatePageStrings.downloadNowAction to "${AboutUpdatePageStrings.screenTitle} · ${payload["version"]}"
        "fixture_install" -> return LiveFixtureStrings.installTitle to profile
        "fixture_clear" -> return LiveFixtureStrings.clearTitle to profile
        "crash" -> return SettingsStringsExt3.liveTestingCrashAction.text to SettingsStringsExt3.liveTestingCrashSoon.text
        "anr" -> return SettingsStringsExt3.liveTestingAnrAction.text to "30 s"
    }
    when (action) {
        "clear_history" -> return AiStrings.clearHistory.text to profile
        "delete_service" -> return "${AiStrings.delete.text} · ${AiStrings.services.text}" to (payload["id"] as String)
        "finish" -> {
            val weeks = SettingsStringsExt2.semesterWeekCountAction.filled("count", payload.count("weeks"))
            return request.title to "$profile\n${payload["date"]} · $weeks"
        }
        "open_notification_settings" -> return request.title to (payload["message"] as String)
        "verify_notification_settings" -> return AboutUpdatePageStrings.retryAction to GuideStrings.guideStatusNotificationPermission.text
        "clear" -> return PerfReportStrings.clearLedger to PerfReportStrings.pageTitle
    }
    if ("baseUrl" in payload) return SyncStrings.cloudSyncHttpConfirmTitle.text to
        "${payload["baseUrl"]}\n${SyncStrings.cloudSyncHttpConfirmMessage.text}"
    return AiStrings.confirm.text to profile
}

private fun Map<*, *>.count(key: String) = (this[key] as Number).toInt()
