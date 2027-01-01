package com.mutx163.qingyu.pages.diagnostics

import java.io.IOException
import java.io.OutputStream

/** One report flow, including effects that survive closing its UI or cancelling its caller. */
internal class ProblemReportProgress(private val onChanged: (Map<String, Any?>) -> Unit = {}) {
    private var attachmentsUploadStarted = false
    private val attachmentUrls = linkedSetOf<String>()
    private var issueSubmitStarted = false
    private var issueSubmitted: Boolean? = false
    private var issueUrl: String? = null
    private var submitReason: String? = null
    private var submitStatusCode: Int? = null
    private var saveStarted = false
    private var saved: Boolean? = false
    private var saveError: String? = null
    private var credentialBound = false
    private var login: String? = null
    private var externalStarted = false
    private var flowStatus = "in_progress"
    private var closeReason: String? = null

    @Synchronized fun facts(): Map<String, Any?> = mapOf(
        "flowStatus" to flowStatus, "closeReason" to closeReason,
        "attachmentsUploadStarted" to attachmentsUploadStarted,
        "attachmentUrl" to attachmentUrls.lastOrNull(), "attachmentUrls" to attachmentUrls.toList(),
        "issueSubmitStarted" to issueSubmitStarted, "issueSubmitted" to issueSubmitted, "issueUrl" to issueUrl,
        "submitReason" to submitReason, "submitStatusCode" to submitStatusCode,
        "saveStarted" to saveStarted, "saved" to saved, "saveError" to saveError,
        "credentialBound" to credentialBound, "login" to login,
        "externalStarted" to externalStarted, "delivered" to null,
    )

    @Synchronized fun uploadStarted() {
        attachmentsUploadStarted = true
        onChanged(facts())
    }

    @Synchronized fun uploaded(url: String) {
        attachmentUrls.add(url)
        onChanged(facts())
    }

    @Synchronized fun issueStarted() {
        issueSubmitStarted = true
        issueSubmitted = null
        onChanged(facts())
    }

    @Synchronized fun submissionFailed(statusCode: Int?, reason: String) {
        submitStatusCode = statusCode
        submitReason = reason
        // An HTTP rejection is known; a lost response can leave an already-created issue.
        if (issueSubmitStarted) issueSubmitted = if (statusCode != null && statusCode >= 400) false else null
        flowStatus = "failed"
        onChanged(facts())
    }

    @Synchronized fun submitted(url: String) {
        issueSubmitted = true
        issueUrl = url
        flowStatus = "completed"
        onChanged(facts())
    }

    @Synchronized fun credentialsBound(account: String) {
        credentialBound = true
        login = account
        onChanged(facts())
    }

    @Synchronized fun shared() {
        externalStarted = true
        flowStatus = "completed"
        onChanged(facts())
    }

    @Synchronized fun finished(status: String, reason: String? = null) {
        flowStatus = status
        closeReason = reason
        if (attachmentsUploadStarted || attachmentUrls.isNotEmpty() || issueSubmitStarted || saveStarted || credentialBound || externalStarted) onChanged(facts())
    }

    fun saveZip(bundle: ProblemReportBundle, openDestination: () -> OutputStream?): Boolean {
        synchronized(this) {
            saveStarted = true
            saved = null
            saveError = null
            onChanged(facts())
        }
        return try {
            val output = openDestination() ?: throw IOException("output_stream_unavailable")
            bundle.writeZip(output)
            synchronized(this) {
                saved = true
                flowStatus = "completed"
                onChanged(facts())
            }
            true
        } catch (failure: IOException) {
            saveFailed(failure.message ?: "save_failed")
            false
        } catch (failure: SecurityException) {
            saveFailed(failure.message ?: "save_failed")
            false
        }
    }

    @Synchronized private fun saveFailed(reason: String) {
        saved = false
        saveError = reason
        flowStatus = "failed"
        onChanged(facts())
    }
}
