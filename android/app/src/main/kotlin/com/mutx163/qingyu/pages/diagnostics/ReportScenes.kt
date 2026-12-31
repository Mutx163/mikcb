package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.calendar.HolidayData
import com.mutx163.qingyu.core.DartTime
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.infra.ReportRedactor
import com.mutx163.qingyu.sync.validateTransferPackageJson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class ReportScenes(
    val environment: List<ReportFile>,
    val timetable: List<ReportFile>,
    val model: String?,
    val system: Map<*, *>,
    val settings: Map<String, Any?>,
    val profileCount: Int,
    val courseCount: Int,
    val incomplete: Boolean,
    val perfReportText: String?,
) {
    companion object {
        private val packageName = Regex("profile-[0-9]+-v[0-9]+[.]mikcb")

        fun read(recording: File): ReportScenes? {
            val dir = ReportCapture.screenshotDirectory(recording)
            val file = File(dir, "environment.jsonl")
            if (!file.isFile) return null
            val text = file.readText()
            val events = text.lineSequence().filter(String::isNotBlank).mapNotNull {
                MiniJson.tryParse(it) as? Map<*, *>
            }.toList()
            val last = events.lastOrNull { it["settings"] is Map<*, *> }
            val settings = (last?.get("settings") as? Map<*, *>)?.entries.orEmpty().associate { it.key.toString() to it.value }
            val snapshots = dir.listFiles().orEmpty().filter { packageName.matches(it.name) }.sortedBy { it.name }
            val index = File(dir, "timetable.jsonl")
            val timeline = if (index.isFile) index.readText() else ""
            val versions = timeline.lineSequence().filter(String::isNotBlank).mapNotNull {
                (MiniJson.tryParse(it) as? Map<*, *>)?.get("profiles") as? List<*>
            }.toList()
            val profiles = versions.flatten().filterIsInstance<Map<*, *>>().associateBy { it["id"] }.values
            val system = last?.get("system") as? Map<*, *> ?: emptyMap<String, Any>()
            val available = snapshots.map { it.name }.toSet()
            val incomplete = events.lastOrNull()?.get("event") != "stop" || events.any { it["gap"] != null } ||
                versions.size != events.size || versions.flatten().filterIsInstance<Map<*, *>>().any { it["file"] !in available }
            val summary = buildString {
                appendLine("environment.jsonl  partial=$incomplete")
                appendLine("${last?.get("model")}  Android ${system["androidRelease"]}  app ${system["version"]}")
                events.forEach { event ->
                    append("${event["timeMillis"]} ${event["event"]} ${event["page"]}")
                    event["gap"]?.let { append(" gap=$it") }
                    event["changed"]?.let { append(" changed=$it") }
                    appendLine()
                    if (event["event"] in listOf("start", "marker", "stop")) {
                        val state = event["system"] as? Map<*, *> ?: return@forEach
                        appendLine("  ${state["windowDp"]} dp  font=${state["fontScale"]}  network=${state["networkType"]}  freeMB=${state["availMemMb"]}")
                        appendLine("  notifications=${state["notifications"]}  exactAlarms=${state["exactAlarms"]}  powerSave=${state["powerSaveMode"]}  backgroundRestricted=${state["backgroundRestricted"]}")
                        appendLine("  liveSnapshot=${state["liveSnapshotPresent"]}  suspended=${state["liveSuspended"]}  widgetRefreshPending=${state["widgetRefreshPending"]}")
                    }
                }
            }
            return ReportScenes(
                listOf(ReportFile(file.name, text), ReportFile("scene-summary.txt", summary)),
                buildList {
                    if (timeline.isNotBlank()) add(ReportFile(index.name, timeline))
                    snapshots.forEach { add(ReportFile(it.name, it.readText())) }
                },
                last?.get("model") as? String, system, settings, profiles.size,
                profiles.sumOf { (it["courses"] as? Number)?.toInt() ?: 0 }, incomplete,
                File(dir, "perf-report.txt").takeIf { it.isFile }?.readText(),
            )
        }
    }
}

/** 每次问题录制独享，不启用常驻性能探针。窗口重建时仍累计到本次录制。 */
internal class ReportFrameStats(refreshRateHz: Double) {
    private val ledger = PerfPageLedger(
        nowUs = { System.nanoTime() / 1_000L },
        readCost = { PerfCostReading(null, null) },
        refreshRateHz = { refreshRateHz },
        minDwellUs = 0L,
        supportedRefreshRatesHz = listOf(refreshRateHz),
    )
    private var droppedMetrics = 0L
    private var worstTotalUs = 0L
    @Volatile private var navigationUntil = 0L

    fun markNavigation() {
        navigationUntil = System.nanoTime() + 1_000_000_000L
    }

    @Synchronized fun beginPage(page: String) = ledger.beginPage(page)

    @Synchronized fun record(
        totalUs: Long, buildUs: Long, rasterUs: Long, vsyncUs: Long?, dropped: Int,
    ): String? {
        droppedMetrics += dropped
        worstTotalUs = maxOf(worstTotalUs, totalUs)
        val build = if (buildUs + rasterUs == 0L) totalUs else buildUs
        ledger.ingest(build, rasterUs, vsyncUs)
        return when {
            totalUs >= 700_000 -> "over_700ms"
            totalUs >= 150_000 -> "over_150ms"
            totalUs >= 50_000 && inNavigation() -> "nav_over_50ms"
            else -> null
        }
    }

    fun inNavigation() = System.nanoTime() <= navigationUntil

    @Synchronized fun reportText(): String = buildString {
        appendLine("[recording] frames=${ledger.totalFrames} frameMetricsDropped=$droppedMetrics worstTotalUs=$worstTotalUs")
        append(ledger.formatTextReport())
    }
}

/** Serialized on the recording IO thread. The recording's attachment directory shares its retention policy. */
internal class ReportSceneWriter(recording: File, startedAt: Long, private val frames: ReportFrameStats? = null) {
    private val directory = ReportCapture.screenshotDirectory(recording)
    private val environment = File(directory, "environment.jsonl")
    private val index = File(directory, "timetable.jsonl")
    private val exporter = ReportTimetable(DartTime.fromEpochMillis(startedAt))
    private val versions = mutableMapOf<String, ReportFile>()
    private var previous = emptyMap<String, Any?>()
    private var packageBytes = 0
    private var limitReached = false
    private var revision = 0
    private var previousCalendar: HolidayData? = null
    private var previousSnapshot: TimetableSnapshot? = null
    private var previousDisplay = emptyMap<String, Any?>()
    private var lastProfiles = emptyList<Map<String, Any?>>()

    fun capture(
        event: String, timeMillis: Long, page: String, model: String,
        settings: Map<String, Any?>, system: Map<String, Any?>,
        snapshot: TimetableSnapshot?, display: Map<String, Any?>,
        selectedWeek: Int?, selectedDay: Int?, calendar: HolidayData? = null,
    ) {
        directory.mkdirs()
        val limit = if (event == "marker") 560_000 else 480_000
        if ((environment.length() > limit || index.length() > limit) && event != "stop") {
            if (!limitReached) gap(timeMillis, "event_limit")
            limitReached = true
            return
        }
        val stamp = mapOf("timeMillis" to timeMillis, "event" to event, "page" to page)
        val changed = (previous.keys + settings.keys).filter { previous[it] != settings[it] }
        val row = stamp + mapOf("model" to model, "system" to system) + buildMap<String, Any?> {
            if (event != "change" || settings != previous) put("settings", settings)
            if (changed.isNotEmpty() && previous.isNotEmpty()) put("changed", changed)
            if (snapshot == null) put("gap", "timetable_unavailable")
        }
        environment.appendText(MiniJson.encode(row) + "\n")
        previous = settings
        if (event == "stop" && (frames != null || PerfProbeCore.isInstalled)) {
            val report = buildString {
                frames?.let { append(it.reportText()) }
                if (PerfProbeCore.isInstalled) append(PerfProbeCore.reportText())
            }
            val temporary = File(directory, "perf-report.txt.tmp")
            temporary.writeText(ReportRedactor.redact(report))
            Files.move(temporary.toPath(), File(directory, "perf-report.txt").toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        if (snapshot == null) return
        if (previousSnapshot != snapshot || previousDisplay != display) {
            lastProfiles = saveProfiles(snapshot, display, timeMillis)
            previousSnapshot = snapshot
            previousDisplay = display
        }
        val entry = stamp + buildMap<String, Any?> {
            put("profiles", lastProfiles)
            put("selectedWeek", selectedWeek)
            put("selectedDay", selectedDay)
            if (event == "start" || previousCalendar != calendar) {
                put("holidays", calendar?.holidayDateKeysForSnapshot())
                put("adjustedWorkdays", calendar?.adjustedWorkdayDateKeysForSnapshot())
            }
        }
        previousCalendar = calendar
        index.appendText(MiniJson.encode(entry) + "\n")
    }

    private fun saveProfiles(snapshot: TimetableSnapshot, display: Map<String, Any?>, timeMillis: Long) =
        exporter.packages(snapshot, display).map { profile ->
            val existing = versions[profile.id]
            val saved = when {
                existing?.text == profile.json -> existing.name
                packageBytes + profile.json.length > 3_000_000 || profile.json.length > 580_000 || revision >= 100 -> {
                    gap(timeMillis, "package_limit")
                    null
                }
                !validateTransferPackageJson(profile.json).isValid -> {
                    gap(timeMillis, "invalid_package")
                    null
                }
                else -> {
                    val name = "${profile.id}-v${++revision}.mikcb"
                    val temporary = File(directory, "$name.tmp")
                    temporary.writeText(profile.json)
                    Files.move(temporary.toPath(), File(directory, name).toPath(), StandardCopyOption.ATOMIC_MOVE)
                    versions[profile.id] = ReportFile(name, profile.json)
                    packageBytes += profile.json.length
                    name
                }
            }
            mapOf("id" to profile.id, "active" to profile.active, "week" to profile.week,
                "courses" to profile.count, "file" to saved)
        }

    fun gap(timeMillis: Long, reason: String) {
        directory.mkdirs()
        environment.appendText(MiniJson.encode(mapOf("timeMillis" to timeMillis, "event" to "gap", "gap" to reason)) + "\n")
    }
}
