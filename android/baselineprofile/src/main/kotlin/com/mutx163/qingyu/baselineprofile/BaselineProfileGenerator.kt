package com.mutx163.qingyu.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        launchTimetable()
    }

    @Test
    fun timetableAndSettings() = baselineProfileRule.collect(packageName = TARGET_PACKAGE) {
        pressHome()
        launchTimetable()
        switchWeeksAndReturn()
        openCourseAndReturn()
        openSettingsAndReturn()
    }
}
