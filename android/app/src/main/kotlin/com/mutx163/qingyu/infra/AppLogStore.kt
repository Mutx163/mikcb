package com.mutx163.qingyu.infra

import java.io.File

/**
 * 应用日志存储（Android 薄壳，源：`lib/services/app_log_service.dart`）。
 *
 * 所有格式/截断/合并口径都在 [AppLogFile]（纯 JVM 单测覆盖）；本对象只负责
 * 「持有 `filesDir`、串行写、吞掉异常、给轮询一个指纹」。
 *
 * ## 为什么这里没有 `import android.content.Context`
 *
 * 见 [AppLogFile] 顶部说明：`infra/` 是全队 L0 共用的纯 Kotlin 目录，只要出现
 * 一个 `android.*` 导入，`scripts/test-kotlin-module.ps1` 就会跳过整个目录，
 * 24 个模块的 L0 一起 `Unresolved reference`。所以 Android 入口长这样：
 *
 * ```kotlin
 * // UmengApplication.onCreate（Lead 接线）——两种写法都行：
 * AppLogStore.initialize(this)          // 反射取 filesDir + versionName
 * AppLogStore.initialize(filesDir)      // 只给目录（无 version 行）
 * AppLogStore.initialize(filesDir, "1.2.3+456")  // 目录 + 版本
 * ```
 *
 * 反射只碰 `Context.getFilesDir()` / `PackageManager.getPackageInfo(...)` 这两个
 * **framework 公共 API**（R8 不改名 framework 类），失败时静默降级为「未初始化」：
 * [append] 返回 false、[readText] 只回头部，不会崩。
 *
 * ## 纪律
 *
 * - 写失败**不抛**（日志不能破坏业务流），连续失败只是返回 false 给调用方；
 * - 写与截断在同一把锁里（Dart 的 `_writeQueue` 串行化等价物），避免截断和追加交错；
 * - 查看器读取与两份文件的写入共用锁，读取失败交给页面保留旧快照并提示。
 */
object AppLogStore {

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var nativeLogFile: File? = null

    @Volatile
    private var appVersion: String? = null

    /** 写串行化（替代 Dart `_writeQueue`）。 */
    internal val writeLock = Any()

    /** Maximum time an explicit report recording can stay active. */
    const val REPORT_RECORDING_MAX_MILLIS: Long = 30L * 60L * 1000L
    const val REPORT_RECORDING_MAX_BYTES = 1024 * 1024

    /**
     * 写盘门控（`LogGate.shouldRecordLog`）：
     * - 默认全放行，避免只初始化目录的纯 JVM 测试被挡掉；
     * - Android 进程启动在 `UmengApplication.onCreate` 接入隐私同意检查，同意前任何业务与崩溃写入一律拒收。
     */
    @Volatile
    private var privacyConsentGate: () -> Boolean = { true }

    @Volatile
    private var loggingEnabledGate: () -> Boolean = { true }

    // ---------- 门控配置 ----------

    /** 接入隐私同意与诊断开关门控（`UmengApplication` 启动时挂载，单测也可显式覆盖）。 */
    fun configureGates(
        privacyAccepted: () -> Boolean,
        loggingEnabled: () -> Boolean = { true },
    ) {
        privacyConsentGate = privacyAccepted
        loggingEnabledGate = loggingEnabled
    }

    /** 复位为全放行（每次 `initialize(filesDir, ...)` 自动调用，防止单测之间串味）。 */
    fun resetGates() {
        privacyConsentGate = { true }
        loggingEnabledGate = { true }
    }

    // ---------- 初始化 ----------

    /** 纯目录入口（JVM 单测用这个；Android 侧也可在 `Application` 里传 `filesDir`）。 */
    fun initialize(filesDir: File) {
        initialize(filesDir, null)
    }

    /**
     * 目录 + 版本号入口。[version] 形如 `1.2.3+456`（Dart `'${version}+${buildNumber}'`），
     * 为空时头部不写 `version=` 行。
     */
    fun initialize(filesDir: File, version: String?) {
        resetGates()
        val dir = File(filesDir, APP_LOG_DIR_NAME)
        logFile = File(dir, APP_LOG_FILE_NAME)
        nativeLogFile = File(dir, NATIVE_DIAGNOSTICS_FILE_NAME)
        appVersion = version?.takeIf { it.isNotEmpty() }
        runCatching { dir.mkdirs() }
        ReportCapture.initialize(dir, version, Thread.currentThread())
    }

    /**
     * Android `Context` 入口（Lead 在 `UmengApplication.onCreate` 里 `AppLogStore.initialize(this)`）。
     *
     * 参数类型刻意写成 [Any]：这样本文件不需要 `import android.content.Context`，
     * 全队 L0 的 classpath 保持纯净（理由见类注释）。取不到 `filesDir` 时保持
     * 未初始化状态，后续 [append] 一律返回 false（可见、不崩）。
     */
    fun initialize(context: Any) {
        val filesDir = runCatching {
            context.javaClass.getMethod("getFilesDir").invoke(context) as? File
        }.getOrNull() ?: return
        initialize(filesDir, contextVersion(context))
    }

    /** 文件是否已就位（Android 反射失败时会是 false）。 */
    fun isInitialized(): Boolean = logFile != null

    /** 应用日志文件（未初始化 / 测试探查用）。 */
    fun appLogFile(): File? = logFile

    /** 原生超级岛诊断日志文件（只读 + 清空，写入方是 `UmengDiagnosticReporter`）。 */
    fun nativeDiagnosticsFile(): File? = nativeLogFile

    // ---------- 写 ----------

    /**
     * 追加一条日志（Dart `log()` 的落盘段 :214-247）：先过 [shouldRecordLog] 门控，
     * 再截断并追加，未过门或写失败返回 false。
     *
     * 返回 true 只代表「过门且这次写没抛」，调用方不需要也不应该因此做业务分支。
     */
    fun append(
        level: String,
        category: String,
        message: String,
        extras: Map<String, Any?> = emptyMap(),
        force: Boolean = true,
    ): Boolean {
        if (!privacyConsentGate()) {
            return false
        }
        val recordToRegularLog = shouldRecordLog(
            privacyAccepted = true,
            loggingEnabled = loggingEnabledGate(),
            force = force,
        )
        val recorded = if (category != NetLog.CATEGORY && isReportRecordingActive()) {
            val payload = buildAppLogEntryPayload(
                level = level, category = category,
                message = message, extras = extras, nowMillis = System.currentTimeMillis(),
            )
            appendReportRecordingPayload(ReportRedactor.redactLogEntry(payload))
        } else false
        if (!recordToRegularLog) return recorded
        val file = logFile ?: return false
        return try {
            synchronized(writeLock) {
                val payload = buildAppLogEntryPayload(
                    level = level,
                    category = category,
                    message = message,
                    extras = extras,
                    nowMillis = System.currentTimeMillis(),
                )
                if (recordToRegularLog) {
                    file.parentFile?.mkdirs()
                    trimAppLogIfNeeded(file)
                    file.appendText(payload)
                }
                true
            }
        } catch (t: Throwable) {
            // 日志写失败绝不能反向打断业务流；连续失败由调用方的取模节流负责可见性。
            false
        }
    }

    /**
     * 追加一段**已格式化**的条目（崩溃落盘用：格式化与脱敏在纯函数
     * `formatCrashEntry`，见 `infra/CrashLog.kt`）。
     *
     * 普通日志文件受记录开关控制；用户主动开启的问题录制仍收取本次崩溃。
     * 与 [append] 共用写锁、截断逻辑与隐私同意门控；未同意、未初始化或写失败返回 false，不抛。
     */
    fun appendRawPayload(payload: String): Boolean {
        if (!privacyConsentGate()) {
            return false
        }
        val recorded = isReportRecordingActive() &&
            appendReportRecordingPayload(ReportRedactor.redactLogEntry(payload))
        if (!loggingEnabledGate()) return recorded
        val file = logFile ?: return false
        return try {
            synchronized(writeLock) {
                file.parentFile?.mkdirs()
                trimAppLogIfNeeded(file)
                file.appendText(payload)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    internal fun hasRecordingConsent(): Boolean = privacyConsentGate()

    fun startReportRecording(nowMillis: Long = System.currentTimeMillis()): File? = ReportCapture.start(nowMillis)

    fun latestReportRecording(): File? = ReportCapture.latest()

    fun recentReportRecordings(): List<File> = ReportCapture.listRecent()

    fun stopReportRecording(): File? = ReportCapture.stop("manual")

    fun isReportRecordingActive(): Boolean = ReportCapture.isActive()

    internal fun stopReportRecordingInBackground(reason: String) = ReportCapture.stopInBackground(reason)

    internal fun appendReportRecordingPayload(payload: String, allowWhenPaused: Boolean = false): Boolean =
        ReportCapture.enqueue(payload, allowWhenPaused)

    internal fun isReportSensitivePaused(): Boolean = ReportCapture.isSensitivePaused()

    internal fun setReportSensitivePaused(paused: Boolean) = ReportCapture.setSensitivePaused(paused)

    internal fun recordScheduleDecision(decision: String) = ReportCapture.scheduleDecision(decision)

    // ---------- 读 ----------

    /** 严格读取同一份文件快照；失败交给查看器处理，不以空串代替。 */
    fun readViewerSnapshot(includeApp: Boolean = true): AppLogSnapshot = synchronized(writeLock) {
        val header = buildAppLogHeader(appVersion, false, System.currentTimeMillis())
        val appFile = logFile
        val nativeFile = nativeLogFile
        val appBody = if (includeApp && appFile != null && appFile.exists()) appFile.readText() else ""
        val nativeBody = if (nativeFile != null && nativeFile.exists()) nativeFile.readText() else ""
        AppLogSnapshot(
            appText = composeAppLogText(header, appBody),
            nativeText = nativeBody,
        )
    }

    /** 应用日志全文（头部 + 正文，Dart `readAppLogsText` :250-264）。 */
    fun readText(forExport: Boolean = false): String {
        val header = buildAppLogHeader(appVersion, forExport, System.currentTimeMillis())
        val file = logFile ?: return header
        if (!file.isFile) {
            return header
        }
        val body = runCatching { file.readText().trim() }.getOrDefault("")
        return composeAppLogText(header, body)
    }

    /** 原生超级岛诊断日志正文（只读；文件不存在返回空串）。 */
    fun readNativeText(): String {
        val file = nativeLogFile ?: return ""
        if (!file.isFile) {
            return ""
        }
        return runCatching { file.readText() }.getOrDefault("")
    }

    /**
     * 合并源全文（Dart `readMergedLogsText` :266-290）：应用日志 + 原生诊断日志，
     * 各自打 `source=app` / `source=native`。日志查看器默认看的就是这一份。
     */
    fun readMergedText(forExport: Boolean = false): String {
        val header = buildAppLogHeader(appVersion, forExport, System.currentTimeMillis())
        val appBody = extractAppLogBody(readText(forExport = false))
        val nativeBody = extractAppLogBody(readNativeText())
        val merged = mergeAppLogText(appBody, nativeBody)
        return composeAppLogText(header, merged)
    }

    // ---------- 指纹（轮询去重） ----------

    /** 应用日志指纹 `"size:mtime"`（Dart `_logFileFingerprint`）；文件不存在为 null。 */
    fun fingerprint(): String? = appLogFingerprint(logFile)

    /** 原生诊断日志指纹；文件不存在为 null。 */
    fun nativeFingerprint(): String? = appLogFingerprint(nativeLogFile)

    // ---------- 清空 ----------

    /** 清空应用日志（Dart `clearAppLogs` :377-393）：删文件，失败返回 false。 */
    fun clear(): Boolean {
        val file = logFile ?: return false
        return try {
            synchronized(writeLock) {
                if (file.isFile) file.delete()
            }
            true
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * 清空原生超级岛诊断日志（Dart `liveService.clearLiveDiagnostics()` 的等价动作）。
     *
     * 只删文件、不改写入方：`UmengDiagnosticReporter` 下一次写入会自己重建目录。
     */
    fun clearNative(): Boolean {
        val file = nativeLogFile ?: return false
        return try {
            synchronized(writeLock) {
                if (file.isFile) file.delete()
            }
            true
        } catch (t: Throwable) {
            false
        }
    }

    // ---------- 反射（仅 Android 入口用） ----------

    /**
     * 从 `Context` 反射出一个 `PackageInfo`，拼成 Dart 口径的 `version+buildNumber`。
     * 任何一步失败返回 null（头部就不写 `version=` 行）。**仅供 [initialize] 用。**
     */
    private fun contextVersion(context: Any): String? = runCatching {
        val packageManager = context.javaClass.getMethod("getPackageManager").invoke(context)
            ?: return@runCatching null
        val packageName = context.javaClass.getMethod("getPackageName").invoke(context) as? String
            ?: return@runCatching null
        val info = packageManager.javaClass
            .getMethod("getPackageInfo", String::class.java, Int::class.javaPrimitiveType)
            .invoke(packageManager, packageName, 0)
            ?: return@runCatching null
        val versionName = info.javaClass.getField("versionName").get(info) as? String
        // `versionCode` 在 API 28 起被 `longVersionCode` 取代；两个都试，取到哪个算哪个。
        val versionCode = runCatching {
            info.javaClass.getField("longVersionCode").getLong(info)
        }.recoverCatching {
            info.javaClass.getField("versionCode").getInt(info).toLong()
        }.getOrNull()
        if (versionName.isNullOrEmpty()) {
            null
        } else if (versionCode != null) {
            "$versionName+$versionCode"
        } else {
            versionName
        }
    }.getOrNull()
}
