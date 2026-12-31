package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import com.mutx163.qingyu.transfer.previewSchoolCourseUpdate
import java.util.UUID

internal class WarehouseCourseCheck(val baseline: TimetableSnapshot) {
    private var payload: String? = null
    private var invalid = false
    private var confirmedStart = false

    fun receiveCourses(raw: String) {
        if (payload != null) invalid = true
        payload = warehouseBridgeCoursesPayload(raw)
        if (payload == null) invalid = true
    }

    fun acceptConfig(request: WarehouseBridgeDialogRequest.SaveConfig) {
        val fields = request.fields.associate { it.key to it.value }
        val config = warehouseCourseConfigResolution(fields)
        val start = config.semesterStartDate?.toLocalDate()?.toEpochDay()
        if (fields["semesterStartDate"] != null && start != baseline.semesterStartEpochDay ||
            config.semesterWeekCount?.let { it != baseline.settings.semesterWeekCount } == true
        ) invalid = true
        if (start != null && start == baseline.semesterStartEpochDay) confirmedStart = true
    }

    fun preview(requireConfirmedStart: Boolean): SchoolCourseUpdate? {
        if (invalid || (requireConfirmedStart && !confirmedStart)) return null
        val courses = MiniJson.tryParse(payload ?: return null) as? List<*> ?: return null
        var incomplete = false
        val parsed = WarehouseCourseImportLogic.parse(
            rawCourses = courses,
            idFactory = { UUID.randomUUID().toString() },
            unknownTeacher = "",
            unknownLocation = "",
        ) { _, _, _ -> incomplete = true }
        if (incomplete) return null
        return previewSchoolCourseUpdate(baseline, parsed)
    }
}
