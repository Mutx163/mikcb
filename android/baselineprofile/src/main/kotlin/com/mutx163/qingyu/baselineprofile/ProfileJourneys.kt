package com.mutx163.qingyu.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

internal const val TARGET_PACKAGE = "com.mutx163.qingyu.profile"
private const val TIMEOUT_MS = 10_000L

internal fun MacrobenchmarkScope.launchTimetable() {
    startActivityAndWait()
    awaitObject(By.res("timetable_week_pager"))
    awaitObject(By.text("BP 01"))
    awaitObject(By.text(Pattern.compile("5[ ]*周")))
}

internal fun MacrobenchmarkScope.switchWeeksAndReturn() {
    val pager = awaitObject(By.res("timetable_week_pager"))
    pager.setGestureMargin(pager.visibleBounds.width() / 10)
    pager.swipe(Direction.LEFT, 0.75f)
    awaitObject(By.text(Pattern.compile("6[ ]*周")))
    awaitObject(By.desc("回本周")).click()
    check(device.wait(Until.gone(By.desc("回本周")), TIMEOUT_MS)) {
        "The timetable did not return to the current week"
    }
    awaitObject(By.text(Pattern.compile("5[ ]*周")))
    awaitObject(By.text("BP 01"))
}

internal fun MacrobenchmarkScope.openCourseAndReturn() {
    awaitObject(By.text("BP 01")).click()
    awaitObject(By.text("编辑课程"))
    device.pressBack()
    check(device.wait(Until.gone(By.text("编辑课程")), TIMEOUT_MS)) {
        "The course action sheet did not close"
    }
    awaitObject(By.text("BP 01"))
}

internal fun MacrobenchmarkScope.openSettingsAndReturn() {
    awaitObject(By.desc("更多")).click()
    awaitObject(By.text("课表设置")).click()
    awaitObject(By.text("外观与配色"))
    device.pressBack()
    check(device.wait(Until.gone(By.text("外观与配色")), TIMEOUT_MS)) {
        "The settings page did not close"
    }
    awaitObject(By.text("BP 01"))
}

private fun MacrobenchmarkScope.awaitObject(selector: BySelector): UiObject2 =
    checkNotNull(device.wait(Until.findObject(selector.pkg(TARGET_PACKAGE)), TIMEOUT_MS)) {
        "Expected UI missing: $selector. Import the fixture, use Simplified Chinese, " +
            "set the current semester to week 5 and dismiss onboarding or update prompts."
    }
