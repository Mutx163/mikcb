package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuLoadingInButton
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.DayMove
import com.mutx163.qingyu.core.DayMoveIssue
import com.mutx163.qingyu.pages.exam.ExamStrings
import com.mutx163.qingyu.pages.export.ExportDatePickerSheet
import com.mutx163.qingyu.pages.settings.SettingsStrings
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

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
    val dayOff = move?.isTargetDayOff(holidays) == true
    val preview = remember(snapshot, move, dayOff) {
        move?.let { snapshot.daySchedule.preview(it, holidays, existing = cancel) }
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
            val popupListState = rememberLazyListState()
            val canScrollPopup = popupListState.canScrollBackward || popupListState.canScrollForward
            LazyColumn(
                state = popupListState,
                userScrollEnabled = canScrollPopup,
                modifier = Modifier.weight(1f, fill = false).overScrollVertical(isEnabled = { canScrollPopup }),
                contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "dates") {
                    QingyuCard(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = strings.dayMoveSource.text,
                            summary = dateLabel(from),
                            enabled = !saving && !cancel,
                            onClick = { picking = DayMoveDateField.SOURCE },
                        )
                        ArrowPreference(
                            title = strings.dayMoveTarget.text,
                            summary = to?.let(::dateLabel) ?: ExamStrings.examDateHint.text,
                            enabled = !saving && !cancel,
                            onClick = { picking = DayMoveDateField.TARGET },
                        )
                    }
                }
                val warning = issue?.text
                    ?: strings.dayMoveOutside.text.takeIf { move == null && snapshot.settings.semesterStartDate == null }
                if (warning != null) {
                    item(key = "warning") {
                        Text(
                            text = warning,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                }
                if (preview?.courses?.isNotEmpty() == true) {
                    item(key = "preview-title") {
                        QingyuSectionTitle(
                            text = SettingsStrings.previewTitle.text,
                            insideMargin = PaddingValues(horizontal = 16.dp),
                        )
                    }
                }
                for (course in preview?.courses.orEmpty().sortedBy { it.startTime }) {
                    item(key = "course:${course.id}") {
                        QingyuCard(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = QingyuCardDefaults.ContentInsideMargin,
                        ) {
                            Text(
                                text = course.name,
                                style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "${course.startTime}–${course.endTime}",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                if (course.location.isNotBlank()) {
                                    Text(
                                        text = course.location,
                                        modifier = Modifier.weight(1f),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "impact") {
                    Text(
                        text = strings.dayMoveImpact.text,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (snapshot.dayMoves.isNotEmpty()) {
                    item(key = "saved-title") {
                        QingyuSectionTitle(
                            text = strings.dayMoveView.text,
                            insideMargin = PaddingValues(horizontal = 16.dp),
                        )
                    }
                }
                for (saved in snapshot.dayMoves) {
                    item(key = "saved:${saved.from}:${saved.to}") {
                        QingyuCard(modifier = Modifier.fillMaxWidth()) {
                            ArrowPreference(
                                title = dateLabel(saved.from),
                                summary = "${strings.dayMoveTarget.text} · ${dateLabel(saved.to)}",
                                enabled = !saving,
                                onClick = {
                                    from = saved.from
                                    to = saved.to
                                },
                            )
                        }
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
            ) {
                if (saving) QingyuLoadingInButton()
                if (!saving) Text(if (cancel) strings.dayMoveUndo.text else strings.dayMoveApply.text)
            }
            Spacer(Modifier.height(bottomInset))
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
