package com.mutx163.qingyu.platform

import android.content.Context
import com.mutx163.qingyu.infra.NetLog
import com.mutx163.qingyu.pages.about.AppUpdateDownloadContract
import com.mutx163.qingyu.pages.about.Sha256Accumulator
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * 应用内下载的**传输实现**：App 自己从网络读字节、逐块写进 `cacheDir/update-apk/`，
 * 边写边算 SHA-256（[Sha256Accumulator]），进度以快照形式供 UI 读取。
 *
 * ## 与系统下载器通道的分工
 *
 * | | 系统下载器（DownloadManager） | 应用内下载（本类） |
 * |---|---|---|
 * | 传输 | 系统进程 | 本进程（[QingyuHttp.stream]，OkHttp） |
 * | 落点 | 公共 Downloads | `cacheDir/update-apk/`（FileProvider 白名单内） |
 * | 进度 | 轮询 `DownloadManager.query` | 读取 [receivedBytes] / [totalBytes] |
 * | 取消 | `manager.remove(id)` | [cancel]：关 socket + 下一块即停 |
 * | 通知栏 | 有 | 没有（进度只在页面弹窗里） |
 *
 * 用户选「应用内下载」时走本类；选「系统下载管理器」时仍走 `DownloadManager`
 *（`AboutUpdateHost.startSystemDownload`）。本类**不做**摘要判定、不拉起安装器——
 * 那是宿主的闸门（`apkDigestVerdict` + `ACTION_VIEW`）。
 *
 * ## 进度为什么是「读快照」而不是回调
 *
 * `onChunk` 每 8KB 触发一次，几十 MB 的包会有上千次回调。回调式进度意味着在 IO 线程里
 * 写 UI 状态，跨线程写 Compose 快照会丢更新、写错线程还会崩。这里只把已收字节记进
 * [receivedBytes] / [totalBytes] 两个 volatile 字段，UI 按自己的节奏读。
 *
 * ## 取消怎么生效
 *
 * 两件事一起做：[cancel] 置标志并调 `HttpCall.cancel()` 关掉 socket（对端卡住时不必空等
 * `readTimeout`）。句柄由 `QingyuHttp.stream` 的 `onCallStarted` 在开始读之前就交出来。
 * 关流后 `stream` 抛 `IOException`，地基按 `canceled` 归类，宿主据此提示「已取消下载」。
 */
class AndroidApkDownloader(
    private val context: Context,
    private val connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Long = DEFAULT_READ_TIMEOUT_MS,
) {

    /** 一次下载的终态。 */
    sealed interface Outcome {

        /** 文件已完整落盘、摘要已算出（**还没**做摘要判定）。 */
        data class Success(val file: File, val sha256: String) : Outcome

        /** 用户取消（半截文件已删）。 */
        data object Cancelled : Outcome

        /**
         * 传输失败（半截文件已删）。[status] 非空 = 服务端回了状态码；
         * [detail] 是异常类名或失败档位，只进日志，不上屏。
         */
        data class Failed(val status: Int?, val failure: String?, val detail: String?) : Outcome
    }

    @Volatile
    private var cancelled = false

    /** 下载进行中的请求句柄（取消时直接关 socket，不必等下一块读到）。 */
    @Volatile
    private var call: QingyuHttp.HttpCall? = null

    /** 已收字节（UI 轮询读它，不在 IO 线程直接写 Compose 状态）。 */
    @Volatile
    var receivedBytes: Long = 0L
        private set

    /** 服务端给的总字节；null = 未知（镜像不给 Content-Length）。 */
    @Volatile
    var totalBytes: Long? = null
        private set

    /**
     * 请求取消：置标志 + `call.cancel()`。
     *
     * 只置标志的话，对端停止发数据时要在 `readTimeout`（30s）后才停；关掉 socket 是立刻的。
     * 两种都做：句柄负责立刻断流，标志负责在下一块到达时给出「用户取消」这个明确结论。
     */
    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    /**
     * 同步下载（调用方负责放在 IO 线程）。进度写进 [receivedBytes] / [totalBytes]，
     * 由 UI 自己按帧轮询——回调式进度会在 IO 线程碰 Compose 状态，跨线程写快照容易丢更新。
     */
    fun download(url: String): Outcome {
        val dir = File(context.cacheDir, AppUpdateDownloadContract.CACHE_DIR_NAME)
        dir.mkdirs()
        AppUpdateDownloadContract.cleanStaleDownloads(dir)
        val target = File(dir, AppUpdateDownloadContract.fileName(System.currentTimeMillis()))

        val digest = Sha256Accumulator()
        var output: FileOutputStream? = null
        var written = 0L
        var cancelledByUser = false

        fun closeStream() {
            runCatching { output?.close() }
            output = null
        }

        fun fail(status: Int?, failure: String?, detail: String?): Outcome {
            closeStream()
            target.delete()
            return Outcome.Failed(status, failure, detail)
        }

        try {
            val (_, result) = QingyuHttp.stream(
                spec = QingyuHttp.HttpCallSpec(
                    url = url,
                    headers = mapOf("User-Agent" to USER_AGENT),
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    // 安装包的上限：既别把异常大响应塞满缓存，也挡住镜像返回的坏体。
                    maxBytes = MAX_APK_BYTES,
                ),
                onChunk = { buffer, length ->
                    if (cancelled) {
                        cancelledByUser = true
                        throw IOException(CANCELLED_MESSAGE)
                    }
                    val stream = output ?: FileOutputStream(target).also { output = it }
                    stream.write(buffer, 0, length)
                    digest.update(buffer, length)
                    written += length
                    receivedBytes = written
                },
                onProgress = { _, total ->
                    totalBytes = total?.takeIf { it > 0 }
                },
                onCallStarted = { call = it },
            )
            if (cancelledByUser || result.failure == NetLog.FAILURE_CANCELLED) {
                fail(null, result.failure, result.errorClass)
                return Outcome.Cancelled
            }
            if (!result.isSuccess) {
                return fail(result.status, result.failure, result.errorClass)
            }
            if (written <= 0L) {
                // 2xx 但一个字节都没有：装不了的空包，不能当成功交给安装器。
                return fail(result.status, EMPTY_BODY, null)
            }
            closeStream()
            return Outcome.Success(target, digest.finishHex())
        } catch (error: IOException) {
            return fail(null, null, error.message)
        }
    }

    private companion object {
        /** 与关于页其余请求同一套 UA（GitHub / 镜像都可识别来源）。 */
        const val USER_AGENT: String = "mikcb-android"

        /** 镜像国内速度波动大：连接 15s、读 30s（OkHttp 的读超时是「两次读到数据之间」）。 */
        const val DEFAULT_CONNECT_TIMEOUT_MS: Long = 15_000L
        const val DEFAULT_READ_TIMEOUT_MS: Long = 30_000L

        /** 安装包体积上限（512MB）：正常包几十 MB，超了必是坏响应。 */
        const val MAX_APK_BYTES: Long = 512L * 1024L * 1024L

        /** 与统一入口的 `FAILURE_CANCELLED` 同口径（`Call.cancel()` 抛的消息含 Canceled）。 */
        const val CANCELLED_MESSAGE: String = "Canceled"

        /** 2xx 却零字节的固定标记，只进日志。 */
        const val EMPTY_BODY: String = "empty"
    }
}