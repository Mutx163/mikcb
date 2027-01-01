package com.mutx163.qingyu.pages.import

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.ShellTimetableTarget
import com.mutx163.qingyu.pages.ShellWiring

// 每个来源独立确认。返回换来源时旧确认已取消，目标仍由来源页的路由持有。
@Composable
internal fun rememberConfirmation(wiring: ShellWiring, timetableTarget: ShellTimetableTarget?) = remember(wiring.timetable, timetableTarget) {
    val id = timetableTarget?.targetId ?: wiring.timetable.snapshot.activeProfileId
        ?: TimetableRepository.DEFAULT_PROFILE_ID
    ImportConfirmation(wiring.timetable, id, timetableTarget?.newProfile)
}
