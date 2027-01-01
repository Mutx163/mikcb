package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.DayMoveIssue
import com.mutx163.qingyu.pages.export.ExportDatePickerSheet
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

private enum class DayMoveDateField { SOURCE, TARGET }

@Composable
internal fun rememberDayMoveLauncher(
    repository: TimetableRepository,
    snapshot: TimetableSnapshot,
    holidays: () -> List<HolidayEntry>,
): (LocalDate) -> Unit {
    var source by remember(snapshot.activeProfileId) { mutableStateOf<LocalDate?>(null) }
    var show by remember(snapshot.activeProfileId) { mutableStateOf(false) }
    source?.let { date ->
        val customHolidays = remember(date) { holidays() }
        DayMoveSheet(repository, snapshot, date, customHolidays, show = show, onDismiss = { show = false })
    }
    return {
        source = it
        show = true
    }
}

@Composable
internal fun DayMoveSheet(
    repository: TimetableRepository,
    snapshot: TimetableSnapshot,
    initial: LocalDate,
    holidays: List<HolidayEntry>,
    onDismiss: () -> Unit,
    show: Boolean,
) {
    val strings = TimetableStrings
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val existingMove = remember(initial) { snapshot.dayMoves.firstOrNull { it.contains(initial) } }
    var from by remember { mutableStateOf(existingMove?.from ?: initial) }
    var to by remember { mutableStateOf(existingMove?.to) }
    var picking by remember { mutableStateOf<DayMoveDateField?>(null) }
    var saving by remember { mutableStateOf(false) }
    val move = to?.let { DayMove(from, it) }
    val cancel = move != null && move in snapshot.dayMoves
    val dayOff = holidays.any { it.date.toLocalDate() == to && it.shouldHideCourses }
    val preview = remember(snapshot, move, dayOff) {
        move?.let { snapshot.daySchedule.preview(it, dayOff, existing = cancel) }
    }
    val issue = when (preview?.issue) {
        DayMoveIssue.OUTSIDE_TERM -> strings.dayMoveOutside
        DayMoveIssue.OVERLAP -> strings.dayMoveOverlap
        DayMoveIssue.EMPTY -> strings.dayMoveEmpty
        DayMoveIssue.OCCUPIED -> if (cancel) strings.dayMoveConflict else strings.dayMoveOccupied
        DayMoveIssue.DAY_OFF -> strings.dayMoveDayOff
        DayMoveIssue.SECTIONS -> strings.dayMoveSections
        DayMoveIssue.STALE -> strings.dayMoveStale
        null -> null
    }
    var shownPicker by remember { mutableStateOf(picking) }
    if (picking != null) shownPicker = picking
    LaunchedEffect(show, initial) {
        if (show) {
            from = existingMove?.from ?: initial
            to = existingMove?.to
            picking = null
        }
    }
    val picker = shownPicker

    fun dateLabel(date: LocalDate) = "$date ${strings.formatWeekday(date.dayOfWeek.value)}"
    QingyuSheet(
        show = show && picking == null,
        title = if (cancel) strings.dayMoveView.text else strings.dayMoveTitle.text,
        onDismissRequest = { if (!saving) onDismiss() },
        maxHeightFraction = 0.8f,
        contentScrolls = true,
    ) {
        Column {
            QingyuPageList(innerPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f, fill = false)) {
                item {
                    TextButton(
                        text = "${strings.dayMoveSource.text}   ${dateLabel(from)}",
                        enabled = !saving && !cancel,
                        onClick = { if (!saving) picking = DayMoveDateField.SOURCE },
                    )
                    TextButton(
                        text = listOfNotNull(strings.dayMoveTarget.text, to?.let(::dateLabel)).joinToString("   "),
                        enabled = !saving && !cancel,
                        onClick = { if (!saving) picking = DayMoveDateField.TARGET },
                    )
                    if (issue != null) Text(issue.text)
                    if (move == null && snapshot.settings.semesterStartDate == null) Text(strings.dayMoveOutside.text)
                }
                for (course in preview?.courses.orEmpty().sortedBy { it.startTime }) {
                    item { Text("${course.startTime}–${course.endTime}   ${course.name}   ${course.location}") }
                }
                item { Text(strings.dayMoveImpact.text) }
                for (saved in snapshot.dayMoves) {
                    item {
                        TextButton(
                            text = "${saved.from} → ${saved.to}   ${strings.dayMoveUndo.text}",
                            onClick = {
                                if (!saving) {
                                    from = saved.from
                                    to = saved.to
                                }
                            },
                        )
                    }
                }
            }
            Button(
                enabled = !saving && move != null && (cancel || issue == null),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                onClick = save@{
                    if (move == null || saving) return@save
                    saving = true
                    scope.launch {
                        try {
                            val failure = withContext(Dispatchers.IO) {
                                repository.changeDayMove(snapshot, move, cancel, dayOff)
                            }
                            if (failure != null) {
                                snackbar.show(strings.dayMoveStale.text)
                                return@launch
                            }
                            onDismiss()
                        } catch (_: IOException) {
                            snackbar.show(strings.saveFailed.text)
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(if (cancel) strings.dayMoveUndo.text else strings.dayMoveApply.text) }
        }
    }
    ExportDatePickerSheet(
        show = show && picking != null,
        title = if (picker == DayMoveDateField.SOURCE) strings.dayMoveSource.text else strings.dayMoveTarget.text,
        initial = if (picker == DayMoveDateField.SOURCE) from else to ?: from,
        onConfirm = { date ->
            when (picker) {
                DayMoveDateField.SOURCE -> from = date
                DayMoveDateField.TARGET -> to = date
                null -> Unit
            }
            picking = null
        },
        onDismiss = { picking = null },
    )
}
