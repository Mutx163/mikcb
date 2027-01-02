package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.StoredValue
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.transfer.SchoolCourseChange
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import java.net.URI
import java.net.URISyntaxException
import java.time.LocalDateTime

internal data class WarehouseCheckBinding(
    val profileId: String,
    val semesterStart: Long,
    val schoolId: String,
    val adapterId: String,
    val resultUrl: String,
) {
    fun matches(snapshot: TimetableSnapshot) =
        profileId == snapshot.activeProfileId && semesterStart == snapshot.semesterStartEpochDay

    companion object {
        fun candidate(snapshot: TimetableSnapshot, schoolId: String, adapter: WarehouseAdapterEntry, url: String): WarehouseCheckBinding? {
            val profileId = snapshot.activeProfileId ?: return null
            val semesterStart = snapshot.semesterStartEpochDay ?: return null
            if (!isWarehouseResultUrl(url) || warehouseSessionOrigin(url) != warehouseSessionOrigin(adapter.importUrl)) return null
            return WarehouseCheckBinding(profileId, semesterStart, schoolId, adapter.id, url)
        }
    }
}

internal fun isWarehouseResultUrl(url: String): Boolean {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return false
    }
    return warehouseSessionOrigin(url)?.startsWith("https://") == true &&
        uri.rawQuery == null && uri.rawFragment == null &&
        uri.rawPath.matches(Regex("/[A-Za-z0-9_./-]*")) && uri.normalize() == uri &&
        uri.rawPath.split('/').none { it.length > 40 }
}

internal class WarehouseBoundCourseCheckStore(private val prefs: KeyValueStore) {
    private fun key(profileId: String, field: String) = "warehouse_course_check_v1.$field.$profileId"

    fun binding(snapshot: TimetableSnapshot): WarehouseCheckBinding? {
        val profileId = snapshot.activeProfileId ?: return null
        val values = MiniJson.tryParse(prefs.getString(key(profileId, "binding")) ?: return null) as? Map<*, *> ?: return null
        val binding = WarehouseCheckBinding(
            profileId, values["semester"] as? Long ?: return null, values["school"] as? String ?: return null,
            values["adapter"] as? String ?: return null, values["url"] as? String ?: return null,
        )
        if (binding.matches(snapshot) && isWarehouseResultUrl(binding.resultUrl)) return binding
        unbind(profileId)
        return null
    }

    fun bind(binding: WarehouseCheckBinding) {
        unbind(binding.profileId)
        prefs.putString(key(binding.profileId, "binding"), MiniJson.encode(mapOf(
            "semester" to binding.semesterStart, "school" to binding.schoolId,
            "adapter" to binding.adapterId, "url" to binding.resultUrl,
        )))
    }

    fun unbind(profileId: String) {
        for (field in listOf("binding", "draft", "ignored", "attempt", "success")) prefs.remove(key(profileId, field))
    }

    fun lastSuccess(binding: WarehouseCheckBinding) = time(binding, "success")

    fun lastAttempt(binding: WarehouseCheckBinding) = time(binding, "attempt")

    fun recordAttempt(binding: WarehouseCheckBinding, now: LocalDateTime) =
        prefs.putString(key(binding.profileId, "attempt"), now.toString())

    fun recordSuccess(binding: WarehouseCheckBinding, now: LocalDateTime) {
        recordAttempt(binding, now)
        prefs.putString(key(binding.profileId, "success"), now.toString())
    }

    private fun time(binding: WarehouseCheckBinding, field: String): LocalDateTime? =
        prefs.getString(key(binding.profileId, field))?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun saveDraft(binding: WarehouseCheckBinding, update: SchoolCourseUpdate): Boolean {
        val id = binding.profileId
        val signature = update.signature()
        if (signature.isEmpty()) prefs.remove(key(id, "ignored"))
        if (signature.isEmpty() || signature == prefs.getString(key(id, "ignored"))) {
            clearDraft(id)
            return false
        }
        prefs.remove(key(id, "ignored"))
        prefs.putString(key(id, "draft"), update.encodeDraft())
        return true
    }

    fun applyDraft(repository: TimetableRepository, update: SchoolCourseUpdate, selected: Set<Int>) =
        repository.applySchoolCourseUpdate(update, selected) { remaining ->
            val key = key(requireNotNull(update.baseline.activeProfileId), "draft")
            if (prefs.getString(key) != update.encodeDraft()) return@applySchoolCourseUpdate null
            if (remaining.changes.isEmpty() && remaining.review.isEmpty()) {
                return@applySchoolCourseUpdate key to StoredValue.Removed
            }
            key to StoredValue.Text(remaining.encodeDraft())
        }

    private fun SchoolCourseUpdate.encodeDraft() = MiniJson.encode(mapOf(
        "baseline" to baseline.courseCheckBaseline(),
        "changes" to changes.map { mapOf("before" to it.before?.id, "after" to it.after.toJson()) },
        "review" to review.map(Course::toJson),
    ))

    fun draft(snapshot: TimetableSnapshot): SchoolCourseUpdate? {
        val id = binding(snapshot)?.profileId ?: return null
        val raw = MiniJson.tryParse(prefs.getString(key(id, "draft")) ?: return null) as? Map<*, *> ?: return null
        if (raw["baseline"] != snapshot.courseCheckBaseline()) {
            clearDraft(id)
            return null
        }
        val courses = snapshot.courses.associateBy(Course::id)
        val changes = (raw["changes"] as? List<*>)?.map { item ->
            val change = item as? Map<*, *> ?: return null
            val before = (change["before"] as? String)?.let { courses[it] ?: return null }
            SchoolCourseChange(before, decodeCourse(change["after"]) ?: return null)
        } ?: return null
        val review = (raw["review"] as? List<*>)?.map { decodeCourse(it) ?: return null } ?: return null
        return SchoolCourseUpdate(snapshot, changes, review)
    }

    fun ignore(update: SchoolCourseUpdate) {
        val id = requireNotNull(update.baseline.activeProfileId)
        prefs.putString(key(id, "ignored"), update.signature())
        clearDraft(id)
    }

    private fun clearDraft(profileId: String) = prefs.remove(key(profileId, "draft"))

    private fun decodeCourse(raw: Any?): Course? {
        val fields = raw as? Map<*, *> ?: return null
        return runCatching { Course.fromJson(fields.entries.associate { it.key as String to it.value }) }.getOrNull()
    }
}

private fun TimetableSnapshot.courseCheckBaseline() = MiniJson.encode(listOf(
    activeProfileId, semesterStartEpochDay, courses.map(Course::toJson),
    settings.copy(classReminders = emptyList()).toJson(), timeSchemes.map { it.toJson() },
    locationTimeGroups.map { it.toJsonMap() }, scheduleDateRules.map { it.toJson() },
))

private fun SchoolCourseUpdate.signature(): String = (
    changes.map { MiniJson.encode(listOf(it.before?.id, it.after.toJson() - "id")) } +
        review.map { MiniJson.encode(listOf("review", it.toJson() - "id")) }
    ).sorted().joinToString("\n")
