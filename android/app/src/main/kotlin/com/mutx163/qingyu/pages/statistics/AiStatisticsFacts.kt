package com.mutx163.qingyu.pages.statistics

import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.statistics.StatisticsService

object AiStatisticsFacts {
    fun calculate(courses: List<Course>, week: Int, semesterWeeks: Int,
        semesterStart: java.time.LocalDate? = null, now: java.time.LocalDateTime? = null): Map<String, Any?> {
        val stubs = courses.map { it.toStatisticsStub() }
        val weekly = StatisticsService.calculate(stubs, week)
        val semester = StatisticsService.calculateSemester(stubs, week, semesterWeeks)
        val time = StatisticsService.calculateTimeUtilization(stubs, week)
        val venue = StatisticsService.calculateVenueStats(stubs, week)
        val comparison = StatisticsService.calculateWeeklyComparison(stubs, week, semesterWeeks)
        val heatmap = StatisticsService.calculateHeatmap(stubs, semesterWeeks)
        val progress = StatisticsService.calculateSemesterProgress(stubs, week, semesterWeeks, semesterStart, now)
        return mapOf(
            "week" to week, "semesterWeeks" to semesterWeeks,
            "weekly" to mapOf("courses" to weekly.totalCourses, "sections" to weekly.totalSections),
            "daily" to weekly.dailyStats.map { mapOf("dayOfWeek" to it.dayOfWeek, "sections" to it.sectionCount, "courses" to it.courseCount) },
            "nature" to mapOf("requiredCourses" to weekly.natureStats.requiredCount, "electiveCourses" to weekly.natureStats.electiveCount,
                "requiredSections" to weekly.natureStats.requiredSections, "electiveSections" to weekly.natureStats.electiveSections),
            "courseDetails" to weekly.courseStats.map { row -> mapOf("name" to row.name, "teacher" to row.teacher, "nature" to row.nature.name,
                "weeklySections" to row.weeklySections, "slots" to row.slots.map { mapOf("dayOfWeek" to it.dayOfWeek, "startSection" to it.startSection, "endSection" to it.endSection, "location" to it.location) }) },
            "ranking" to semester.courseRanking.map { mapOf("name" to it.name, "teacher" to it.teacher, "nature" to it.nature.name, "sections" to it.totalSections) },
            "dailyAverages" to semester.dailyAverages.map { mapOf("dayOfWeek" to it.dayOfWeek, "averageSections" to it.averageSections, "totalSections" to it.totalSections, "courses" to it.courseCount) },
            "comparison" to mapOf("weekSections" to comparison.weekSections, "lastWeekSections" to comparison.lastWeekSections,
                "semesterAverageSections" to comparison.semesterAverageSections, "deltaVsLastWeek" to comparison.deltaVsLastWeek, "deltaVsAverage" to comparison.deltaVsAverage),
            "heatmap" to mapOf("weekCount" to heatmap.weekCount, "maxSections" to heatmap.maxSections, "rows" to heatmap.rows),
            "semester" to mapOf("courses" to semester.totalCourses, "sections" to semester.totalSections, "longestStreak" to semester.longestStreak,
                "totalWeeks" to semester.totalWeeks, "requiredCourses" to semester.natureStats.requiredCount,
                "electiveCourses" to semester.natureStats.electiveCount, "requiredSections" to semester.natureStats.requiredSections, "electiveSections" to semester.natureStats.electiveSections),
            "progress" to mapOf("semesterStartDate" to progress.semesterStartDate?.toString(), "currentDate" to progress.currentDate?.toString(),
                "semesterEndDate" to progress.semesterEndDate?.toString(), "weeksElapsed" to progress.weeksElapsed, "totalWeeks" to progress.totalWeeks,
                "sectionsDone" to progress.sectionsDone, "sectionsTotal" to progress.sectionsTotal, "remainingSections" to progress.remainingSections, "phase" to progress.phase.name, "percent" to progress.percent),
            "stories" to StatisticsService.generateDataStories(stubs, week).map { mapOf("type" to it.type.name, "dayOfWeek" to it.dayOfWeek,
                "weekNumber" to it.weekNumber, "averageSections" to it.averageSections, "room" to it.room, "visitCount" to it.visitCount,
                "buildingCount" to it.buildingCount, "earliestTime" to it.earliestTime, "latestTime" to it.latestTime) },
            "achievements" to StatisticsService.calculateAchievements(stubs, week).map {
                val row = CourseStatisticsLogic.buildAchievement(it)
                mapOf("id" to row.id, "name" to row.name, "description" to row.description, "unlocked" to row.isUnlocked, "progress" to row.progressLabel,
                    "progressCurrent" to it.progressCurrent, "progressTarget" to it.progressTarget, "lowerBetter" to it.isLowerBetterProgress)
            },
            "trend" to StatisticsService.calculateWeeklyTrend(stubs, semesterWeeks).map { mapOf("week" to it.weekNumber, "sections" to it.sections,
                "courses" to it.courseCount, "requiredSections" to it.requiredSections, "electiveSections" to it.electiveSections, "activeDays" to it.activeDayCount) },
            "time" to mapOf("earliestStart" to time.earliestStart, "latestEnd" to time.latestEnd, "morningSections" to time.morningSections,
                "noonSections" to time.noonSections, "eveningSections" to time.eveningSections, "weekendSections" to time.weekendSections, "maxDailyGapSections" to time.maxDailyGapSections, "activeCourseCount" to time.activeCourseCount),
            "rooms" to venue.topRooms.map { mapOf("name" to it.name, "visits" to it.visits) },
            "buildings" to venue.buildings.map { mapOf("name" to it.name, "sections" to it.sections) },
            "teachers" to StatisticsService.calculateTeacherStats(stubs, week).map { mapOf("name" to it.name, "sections" to it.sections, "courses" to it.courseCount) },
        )
    }
}
