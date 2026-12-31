package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.DartTime
import com.mutx163.qingyu.core.LocationKeyword
import com.mutx163.qingyu.core.LocationKeywordMatchMode
import com.mutx163.qingyu.core.LocationTimeMatchLogic
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.share.TransferScope
import com.mutx163.qingyu.sync.buildTransferPackageJson
import java.time.LocalDateTime

private val clock = Regex("[0-9]{1,2}:[0-9]{2}")
private val date = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val color = Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")

internal fun reportDisplaySettings(model: TimetableSettingsModel): Map<String, Any?> {
    val patch = model.toJsonPatch()
    return patch.filter { (key, value) ->
        value is Boolean || value is Number ||
            (key.contains("color", ignoreCase = true) && value is String && color.matches(value))
    } + mapOf(
        "appThemeMode" to model.appThemeMode.value,
        "appFontMode" to model.appFontMode.value,
        "foruiTheme" to model.foruiTheme.value,
        "courseCardSurfaceStyle" to model.courseCardSurfaceStyle.value,
        "courseCardVerticalAlign" to model.courseCardVerticalAlign.value,
        "courseCardHorizontalAlign" to model.courseCardHorizontalAlign.value,
        "timetableTimeColumnWidthMode" to model.timetableTimeColumnWidthMode.value,
        "timetableCourseSpacingMode" to model.timetableCourseSpacingMode.value,
        "timetableSectionTimeDisplayMode" to model.timetableSectionTimeDisplayMode.value,
        "timetableHomeViewMode" to model.timetableHomeViewMode.value,
        "homeTitleStyle" to model.homeTitleStyle.value,
        "homeMenuStyle" to model.homeMenuStyle.value,
        "homeNavigationForm" to model.homeNavigationForm.value,
        "homePageBackgroundFill" to model.homePageBackgroundFill.value,
        "widgetBackgroundStyle" to model.widgetBackgroundStyle,
        "widgetCourseAccentMode" to model.widgetCourseAccentMode,
        "widgetCountdownTextStyle" to model.widgetCountdownTextStyle,
    )
}

/** Aliases are scoped to a single recording and never persisted with their source values. */
internal class ReportTimetable(private val started: LocalDateTime) {
    private val aliases = mutableMapOf<Pair<String, String>, String>()
    private fun alias(kind: String, raw: String) = aliases.getOrPut(kind to raw) { "$kind-${aliases.size + 1}" }
    private fun scheme(id: String) = alias("scheme", id)
    private fun course(id: String) = alias("course", id)
    private fun sections(times: List<SectionTime>) = times.map {
        SectionTime(it.startTime.takeIf(clock::matches).orEmpty(), it.endTime.takeIf(clock::matches).orEmpty())
    }

    fun packages(snapshot: TimetableSnapshot, display: Map<String, Any?>): List<Profile> {
        val templates = snapshot.timeSchemes.map {
            it.copy(id = scheme(it.id), name = scheme(it.id), sections = sections(it.sections),
                createdAt = started, updatedAt = started).toJson()
        }
        val rules = snapshot.scheduleDateRules.map {
            val id = alias("rule", it.id)
            it.copy(id = id, name = id, timeSchemeId = scheme(it.timeSchemeId),
                startDate = it.startDate.takeIf(date::matches).orEmpty(),
                endDate = it.endDate.takeIf(date::matches).orEmpty()).toJson()
        }
        val groups = snapshot.locationTimeGroups.map {
            val id = alias("zone", it.id)
            it.copy(id = id, name = id, timeSchemeId = scheme(it.timeSchemeId), sourceSchoolId = null,
                keywords = listOf(LocationKeyword(id, LocationKeywordMatchMode.EXACT))).toJsonMap()
        }
        return snapshot.profiles.map { profile ->
            val id = alias("profile", profile.id)
            val active = profile.id == snapshot.activeProfileId
            val settings = if (active) snapshot.settings else profile.settings
            val week = if (active) snapshot.currentWeek else profile.currentWeek.toInt()
            val core = settings.copy(
                activeTimeSchemeId = settings.activeTimeSchemeId?.let(::scheme),
                sections = sections(settings.sections),
                classReminders = settings.classReminders.filter { date.matches(it.date) }.map {
                    it.copy(courseId = course(it.courseId))
                },
            )
            val courses = if (active) snapshot.courses else profile.courses
            val events = if (active) snapshot.scheduleItems else profile.scheduleItems
            val pack = buildTransferPackageJson(
                packageId = "report-$id-${DartTime.toEpochMillis(started)}",
                scope = TransferScope.CURRENT_TIMETABLE,
                exportedAtIso = DartTime.toIso(started),
                profileName = id,
                currentWeek = week,
                settingsJson = core.toJson() + if (active) display else emptyMap(),
                coursesJson = courses.map { item ->
                    val group = LocationTimeMatchLogic.match(item.location, snapshot.locationTimeGroups)
                    item.copy(
                        id = course(item.id), name = alias("subject", item.name), shortName = null,
                        teacher = "", location = group?.let { alias("zone", it.groupId) }.orEmpty(),
                        startTime = item.startTime.takeIf(clock::matches).orEmpty(),
                        endTime = item.endTime.takeIf(clock::matches).orEmpty(),
                        color = item.color.takeIf(color::matches) ?: "#2196F3",
                        textColor = item.textColor?.takeIf(color::matches),
                        description = null, note = null, credit = "",
                        sessionNotes = item.sessionNotes?.mapValues { it.value.copy(text = "") },
                        timeSchemeIdOverride = item.timeSchemeIdOverride?.let(::scheme),
                    ).toJson()
                },
                tasksJson = profile.tasks.map {
                    val task = alias("task", it.id)
                    it.copy(id = task, title = task, courseId = it.courseId?.let(::course), note = null,
                        createdAt = started, updatedAt = started).toJson()
                },
                examsJson = profile.exams.map {
                    val exam = alias("exam", it.id)
                    it.copy(id = exam, name = exam, courseId = course(it.courseId),
                        startTime = it.startTime.takeIf(clock::matches).orEmpty(),
                        endTime = it.endTime.takeIf(clock::matches).orEmpty(),
                        location = null, seatNumber = null, note = null, createdAt = started, updatedAt = started).toJson()
                },
                scheduleItemsJson = events.map {
                    val event = alias("event", it.id)
                    it.copy(id = event, title = event, location = null, note = null,
                        startTime = it.startTime.takeIf(clock::matches).orEmpty(),
                        endTime = it.endTime.takeIf(clock::matches).orEmpty(),
                        color = it.color.takeIf(color::matches) ?: "#5B9CF6",
                        seriesId = it.seriesId?.let { series -> alias("event", series) },
                        createdAt = started, updatedAt = started).toJson()
                },
                timeSchemesJson = templates,
                scheduleDateRulesJson = rules,
                locationTimeGroupsJson = groups,
            )
            Profile(id, active, week, courses.size, MiniJson.encode(pack))
        }
    }

    data class Profile(val id: String, val active: Boolean, val week: Int, val count: Int, val json: String)
}
