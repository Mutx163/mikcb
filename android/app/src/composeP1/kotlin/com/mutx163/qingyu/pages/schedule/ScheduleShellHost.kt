package com.mutx163.qingyu.pages.schedule

import androidx.compose.runtime.Composable
import com.mutx163.qingyu.app.ScheduleListHost
import com.mutx163.qingyu.pages.ShellWiring
import java.time.LocalDate

@Composable
internal fun ScheduleListShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    listAction: ((() -> Unit) -> Unit)?,
    runListAction: (() -> Unit) -> Unit,
) {
    ScheduleListHost(
        repository = wiring.timetable,
        todayIso = LocalDate.now().toString(),
        onBack = onBack,
        onAdd = {
            runListAction {
                wiring.clearScheduleIntent()
                wiring.pendingScheduleInitialDate = LocalDate.now().toString()
                onOpenPage("d2.addSchedule")
            }
        },
        onEdit = { item ->
            runListAction {
                wiring.pendingScheduleEdit = item
                wiring.pendingScheduleOccurrenceDate = null
                onOpenPage("d2.addSchedule")
            }
        },
        onDelete = { item ->
            val editing = listAction != null && wiring.pendingScheduleEdit?.id == item.id
            if (wiring.deleteScheduleItem(item, null) && editing) {
                wiring.clearScheduleIntent()
                onBack()
            }
        },
    )
}

@Composable
internal fun ScheduleEditorShellHost(
    wiring: ShellWiring,
    onBack: () -> Unit,
) {
    ScheduleEditHost(
        scheduleItem = wiring.pendingScheduleEdit,
        initialDate = wiring.pendingScheduleInitialDate ?: LocalDate.now().toString(),
        occurrenceDate = wiring.pendingScheduleOccurrenceDate,
        onSave = { draft, applyToAll -> wiring.saveScheduleItem(draft, applyToAll) },
        onDelete = { item, applyToAll -> wiring.deleteScheduleItem(item, applyToAll) },
        onFinish = {
            wiring.clearScheduleIntent()
            onBack()
        },
        successToast = false,
    )
}
