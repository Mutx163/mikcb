package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.ArbText

object AiStrings {
    val operationExecute = ArbText("aiOperationExecute", "\u6267\u884c")
    val clearHistoryBody = ArbText("aiClearHistoryBody", "\u5c06\u5220\u9664\u300c{name}\u300d\u7684\u5168\u90e8\u5bf9\u8bdd\u53ca\u5f53\u524d\u8349\u7a3f\uff0c\u65e0\u6cd5\u6062\u590d\u3002")
    val attachmentImage = ArbText("aiAttachmentImage", "\u56fe\u7247")
    val attachmentPdfPage = ArbText("aiAttachmentPdfPage", "PDF \u7b2c {page} \u9875")
    val readAttachment = ArbText("aiReadAttachment", "\u8bc6\u522b\u6240\u9009\u9644\u4ef6")
    val operationAdd = ArbText("aiOperationAdd", "\u65b0\u589e")
    val operationUpdate = ArbText("aiOperationUpdate", "\u4fee\u6539")
    val operationDelete = ArbText("aiOperationDelete", "\u5220\u9664")
    val operationClear = ArbText("aiOperationClear", "\u6e05\u7a7a")
    val operationSelect = ArbText("aiOperationSelect", "\u5207\u6362")
    val operationImport = ArbText("aiOperationImport", "\u5bfc\u5165")
    val operationExport = ArbText("aiOperationExport", "\u5bfc\u51fa\u6216\u5206\u4eab")
    val operationEnable = ArbText("aiOperationEnable", "\u5f00\u542f")
    val operationDisable = ArbText("aiOperationDisable", "\u5173\u95ed")
    val operationReset = ArbText("aiOperationReset", "\u6062\u590d\u9ed8\u8ba4")
    val stepCompleted = ArbText("aiStepCompleted", "\u5df2\u5b8c\u6210")
    val stepFailed = ArbText("aiStepFailed", "\u672a\u5b8c\u6210")
    val stepSkipped = ArbText("aiStepSkipped", "\u672a\u6267\u884c")
    val stepStarted = ArbText("aiStepStarted", "\u5df2\u53d1\u8d77")
    val stepCourses = ArbText("aiStepCourses", "\u8bfe\u7a0b")
    val stepMacro = ArbText("aiStepMacro", "\u5feb\u901f\u5bfc\u5165\u914d\u7f6e")
    val stepBinding = ArbText("aiStepBinding", "\u81ea\u52a8\u68c0\u67e5\u7ed1\u5b9a")
    val stepInteraction = ArbText("aiStepInteraction", "\u540e\u7eed\u6d41\u7a0b")
    val stepSettingsSaved = ArbText("aiStepSettingsSaved", "\u4fdd\u5b58\u914d\u7f6e")
    val stepRuntime = ArbText("aiStepRuntime", "\u5237\u65b0\u754c\u9762")
    val stepClock = ArbText("aiStepClock", "\u9884\u8bbe\u4f5c\u606f")
    val stepTimeSchemes = ArbText("aiStepTimeSchemes", "\u6559\u52a1\u65f6\u95f4\u6a21\u677f")
    val stepScheduleRules = ArbText("aiStepScheduleRules", "\u6559\u52a1\u8bfe\u8868\u914d\u7f6e")
    val attachmentLimit = ArbText("aiAttachmentLimit", "\u6700\u591a\u9009\u62e9 5 \u4e2a\u6587\u4ef6")
    val attachmentsCount = ArbText("aiAttachmentsCount", "\u5df2\u9009 {count} \u4e2a\u6587\u4ef6")
    val pdfPageHint = ArbText("aiPdfPageHint", "\u6bcf\u4efd PDF \u6309\u6b64\u9875\u7801\u53d1\u9001\u4e00\u9875\u3002")
    val configureService = ArbText("aiConfigureService", "\u914d\u7f6e AI \u670d\u52a1")
    val operationResult = ArbText("aiOperationResult", "\u64cd\u4f5c\u7ed3\u679c")
    val partiallyCompleted = ArbText("aiPartiallyCompleted", "\u90e8\u5206\u64cd\u4f5c\u672a\u5b8c\u6210\uff0c\u8bf7\u6838\u5bf9\u7ed3\u679c\u540e\u7ee7\u7eed\u3002")
    val operationStarted = ArbText("aiOperationStarted", "\u5df2\u53d1\u8d77\uff0c\u8bf7\u5728\u5bf9\u5e94\u9875\u9762\u786e\u8ba4\u7ed3\u679c\u3002")
    val savedRefreshFailed = ArbText("aiSavedRefreshFailed", "\u914d\u7f6e\u5df2\u4fdd\u5b58\uff0c\u754c\u9762\u5237\u65b0\u672a\u5b8c\u6210\u3002")
    val importedCourses = ArbText("aiImportedCourses", "\u5df2\u5bfc\u5165 {count} \u95e8\u8bfe\u7a0b")
    val schemeImpact = ArbText("aiSchemeImpact", "\u5f71\u54cd {courses} \u95e8\u8bfe\u7a0b\uff0c\u5171 {times} \u6b21\u8bfe")
    val deleteBackupNotice = ArbText("aiDeleteBackupNotice", "\u5220\u9664\u540e\u65e0\u6cd5\u6062\u590d\u8fd9\u4efd\u4e91\u7aef\u5907\u4efd\u3002")
    val restoreBackupNotice = ArbText("aiRestoreBackupNotice", "\u6062\u590d\u540e\uff0c\u672c\u5730\u672a\u540c\u6b65\u7684\u4fee\u6539\u4f1a\u4e22\u5931\u3002")
    val reviewCourses = ArbText("aiReviewCourses", "\u6838\u5bf9\u8bfe\u7a0b")
    val clearLogsBody = ArbText("aiClearLogsBody", "\u5c06\u6e05\u7a7a\u5e94\u7528\u65e5\u5fd7\u548c\u539f\u751f\u65e5\u5fd7\u3002\u5df2\u4fdd\u5b58\u7684\u5f55\u5c4f\u4f1a\u4fdd\u7559\u3002")
    val conflicts = ArbText("aiConflicts", "\u65f6\u95f4\u51b2\u7a81")
    val affectedProfiles = ArbText("aiAffectedProfiles", "\u53d7\u5f71\u54cd\u7684\u8bfe\u8868")
    val resumeRequest = ArbText("aiResumeRequest", "\u91cd\u65b0\u6838\u5bf9")
    val voice = ArbText("aiVoice", "\u8bed\u97f3\u8f93\u5165")
    val finishRecording = ArbText("aiFinishRecording", "\u7ed3\u675f\u5f55\u97f3")
    val transcription = ArbText("aiTranscription", "\u8bed\u97f3\u8f6c\u5199")
    val transcriptionUrl = ArbText("aiTranscriptionUrl", "\u5b8c\u6574\u8f6c\u5199\u5730\u5740")
    val transcriptionHint = ArbText("aiTranscriptionHint", "\u586b\u5199\u5b8c\u6574\u5730\u5740\uff0c\u4f8b\u5982 https://example.com/v1/audio/transcriptions\u3002\u5f55\u97f3\u53d1\u9001\u7ed9\u6b64\u670d\u52a1\uff0c\u8f6c\u5199\u540e\u53ef\u4fee\u6539\u518d\u53d1\u9001\u3002")
    val useChatCredential = ArbText("aiUseChatCredential", "\u5f15\u7528\u670d\u52a1\u5bc6\u94a5")
    val transcriptionMissing = ArbText("aiTranscriptionMissing", "\u8bf7\u5728 AI \u8bbe\u7f6e\u4e2d\u914d\u7f6e\u8f6c\u5199\u670d\u52a1\u548c\u6709\u6548\u5bc6\u94a5\u3002")
    val microphoneDenied = ArbText("aiMicrophoneDenied", "\u5f55\u97f3\u9700\u8981\u9ea6\u514b\u98ce\u6743\u9650\u3002\u518d\u6b21\u70b9\u51fb\u53ef\u91cd\u65b0\u7533\u8bf7\u6216\u524d\u5f80\u7cfb\u7edf\u8bbe\u7f6e\u3002")
    val interrupted = ArbText("aiInterrupted", "\u4e0a\u6b21\u64cd\u4f5c\u5df2\u4e2d\u65ad")
    val interruptedHint = ArbText("aiInterruptedHint", "\u5e94\u7528\u5df2\u91cd\u65b0\u542f\u52a8\u3002\u8bf7\u91cd\u65b0\u53d1\u9001\u9700\u6c42\uff0c\u91cd\u65b0\u9009\u62e9\u6587\u4ef6\u5e76\u6838\u5bf9\uff1b\u65e7\u786e\u8ba4\u4e0d\u4f1a\u81ea\u52a8\u6267\u884c\u3002")
    val continuationUnavailable = ArbText("aiContinuationUnavailable", "\u6b64\u64cd\u4f5c\u8fd8\u9700\u4e13\u7528\u9875\u9762\u63a5\u56de\u5b9e\u9645\u7ed3\u679c\uff0c\u5f53\u524d\u4e0d\u80fd\u786e\u8ba4\u5b8c\u6210\u3002")
    val share = ArbText("aiShare", "\u5206\u4eab")
    val currentService = ArbText("aiCurrentService", "\u5f53\u524d\u670d\u52a1")
    val connectionConfig = ArbText("aiConnectionConfig", "\u8fde\u63a5\u914d\u7f6e")
    val permissions = ArbText("aiPermissions", "\u64cd\u4f5c\u6743\u9650")
    val connectionTests = ArbText("aiConnectionTests", "\u8fde\u63a5\u6d4b\u8bd5")
    val changesTitle = ArbText("aiChangesTitle", "\u5f85\u786e\u8ba4\u4fee\u6539")
    val courseDetails = ArbText("aiCourseDetails", "\u8bfe\u7a0b\u8be6\u60c5")
    val before = ArbText("aiBefore", "\u4fee\u6539\u524d")
    val after = ArbText("aiAfter", "\u4fee\u6539\u540e")
    val editProposal = ArbText("aiEditProposal", "\u7f16\u8f91\u65b9\u6848")
    val estimatedMinutes = ArbText("aiEstimatedMinutes", "\u9884\u8ba1\u7528\u65f6\uff08\u5206\u949f\uff09")
    val deadlineTime = ArbText("aiDeadlineTime", "\u622a\u6b62\u65f6\u523b")
    val preferences = ArbText("aiPreferences", "\u5b66\u4e60\u504f\u597d")
    val preferenceHint = ArbText("aiPreferenceHint", "\u4ec5\u4fdd\u5b58\u4f60\u586b\u5199\u7684\u504f\u597d\u3002\u4e34\u65f6\u5bf9\u8bdd\u4e0d\u8bfb\u53d6\u504f\u597d\u3002")
    val readTimetable = ArbText("aiReadTimetable", "\u8bfb\u53d6\u8bfe\u8868\u4e0e\u4efb\u52a1")
    val readSettings = ArbText("aiReadSettings", "\u8bfb\u53d6\u8bbe\u7f6e")
    val writeChanges = ArbText("aiWriteChanges", "\u63d0\u51fa\u4fee\u6539")
    val getModels = ArbText("aiGetModels", "\u83b7\u53d6\u6a21\u578b\u5217\u8868")
    val showKey = ArbText("aiShowKey", "\u663e\u793a Key")
    val clearKey = ArbText("aiClearKey", "\u6e05\u9664 Key")
    val keyError = ArbText("aiKeyError", "Key \u65e0\u6548\u6216\u65e0\u6743\u8bbf\u95ee\uff0c\u8bf7\u68c0\u67e5\u670d\u52a1\u914d\u7f6e\u3002")
    val modelError = ArbText("aiModelError", "\u63a5\u53e3\u6216\u6a21\u578b\u4e0d\u5b58\u5728\uff0c\u8bf7\u68c0\u67e5\u5730\u5740\u4e0e\u6a21\u578b\u540d\u79f0\u3002")
    val limitError = ArbText("aiLimitError", "\u670d\u52a1\u9650\u6d41\u6216\u989d\u5ea6\u4e0d\u8db3\uff0c\u8bf7\u7a0d\u540e\u91cd\u8bd5\u6216\u68c0\u67e5\u989d\u5ea6\u3002")
    val incomplete = ArbText("aiIncomplete", "\u8fd4\u56de\u5185\u5bb9\u4e0d\u5b8c\u6574\uff0c\u672a\u5bfc\u5165\uff0c\u8bf7\u68c0\u67e5\u8f93\u51fa\u957f\u5ea6\u3002")
    val permissionDenied = ArbText("aiPermissionDenied", "\u8be5\u80fd\u529b\u5df2\u5173\u95ed\uff0c\u8bf7\u5230 AI \u8bbe\u7f6e\u8c03\u6574\u6743\u9650\u3002")
    val cancelled = ArbText("aiCancelled", "\u8bf7\u6c42\u5df2\u505c\u6b62")
    val stepLimit = ArbText("aiStepLimit", "\u672c\u8f6e\u8fbe\u5230\u5904\u7406\u4e0a\u9650\uff0c\u8bf7\u7f29\u5c0f\u9700\u6c42\u540e\u7ee7\u7eed\u3002")
    val viewSource = ArbText("aiViewSource", "\u67e5\u770b\u539f\u56fe")
    val pdfPage = ArbText("aiPdfPage", "PDF \u9875\u7801")
    val assistantTitle = ArbText("aiAssistantTitle", "AI \u8bfe\u8868\u52a9\u624b")
    val services = ArbText("aiServices", "AI \u670d\u52a1")
    val serviceName = ArbText("aiServiceName", "\u670d\u52a1\u540d\u79f0")
    val address = ArbText("aiAddress", "\u63a5\u53e3\u5730\u5740")
    val model = ArbText("aiModel", "\u6a21\u578b\u540d\u79f0")
    val key = ArbText("aiKey", "API Key")
    val temperature = ArbText("aiTemperature", "\u6e29\u5ea6")
    val topP = ArbText("aiTopP", "\u91c7\u6837\u8303\u56f4")
    val tokenLimit = ArbText("aiTokenLimit", "\u8f93\u51fa\u957f\u5ea6")
    val timeout = ArbText("aiTimeout", "\u8d85\u65f6\u79d2\u6570")
    val visionModel = ArbText("aiVisionModel", "\u7528\u4e8e\u8bc6\u56fe")
    val save = ArbText("aiSave", "\u4fdd\u5b58")
    val delete = ArbText("aiDelete", "\u5220\u9664")
    val test = ArbText("aiTest", "\u6d4b\u8bd5\u8fde\u63a5")
    val testVision = ArbText("aiTestVision", "\u6d4b\u8bd5\u8bc6\u56fe")
    val newService = ArbText("aiNewService", "\u65b0\u589e\u670d\u52a1")
    val send = ArbText("aiSend", "\u53d1\u9001")
    val stop = ArbText("aiStop", "\u505c\u6b62")
    val newChat = ArbText("aiNewChat", "\u65b0\u5bf9\u8bdd")
    val history = ArbText("aiHistory", "\u5386\u53f2\u5bf9\u8bdd")
    val temporary = ArbText("aiTemporary", "\u4e34\u65f6\u5bf9\u8bdd")
    val message = ArbText("aiMessage", "\u63cf\u8ff0\u4f60\u7684\u9700\u6c42")
    val chooseImage = ArbText("aiChooseImage", "\u6dfb\u52a0\u9644\u4ef6")
    val removeImage = ArbText("aiRemoveImage", "\u79fb\u9664\u9644\u4ef6")
    val confirm = ArbText("aiConfirm", "\u786e\u8ba4\u4fee\u6539")
    val allowConflict = ArbText("aiAllowConflict", "\u4fdd\u7559\u51b2\u7a81\u5e76\u4fee\u6539")
    val cancel = ArbText("aiCancel", "\u53d6\u6d88")
    val undo = ArbText("aiUndo", "\u64a4\u9500\u672c\u6b21\u4fee\u6539")
    val queryToday = ArbText("aiQueryToday", "\u67e5\u8be2\u4eca\u5929")
    val findFree = ArbText("aiFindFree", "\u67e5\u627e\u7a7a\u6863")
    val busy = ArbText("aiBusy", "\u5904\u7406\u4e2d")
    val success = ArbText("aiSuccess", "\u64cd\u4f5c\u5b8c\u6210")
    val saved = ArbText("aiSaved", "\u914d\u7f6e\u5df2\u4fdd\u5b58")
    val testPassed = ArbText("aiTestPassed", "\u8c03\u7528\u6210\u529f")
    val configureFirst = ArbText("aiConfigureFirst", "\u8bf7\u5148\u914d\u7f6e AI \u670d\u52a1")
    val requestNotice = ArbText("aiRequestNotice", "\u6d88\u606f\u3001\u6240\u9009\u9644\u4ef6\u548c\u5fc5\u8981\u8bfe\u8868\u4fe1\u606f\u5c06\u53d1\u9001\u5230\u6240\u9009\u670d\u52a1\uff0c\u53ef\u80fd\u4ea7\u751f\u8d39\u7528\u3002")
    val reviewNotice = ArbText("aiReviewNotice", "\u8bf7\u6838\u5bf9\u4fee\u6539\u524d\u540e\u7684\u8bfe\u7a0b\u3001\u65f6\u95f4\u548c\u5468\u6b21\u3002\u786e\u8ba4\u540e\u624d\u4f1a\u4fdd\u5b58\u3002")
    val error = ArbText("aiError", "\u64cd\u4f5c\u672a\u5b8c\u6210\uff0c\u8bf7\u68c0\u67e5\u914d\u7f6e\u6216\u8865\u5145\u8bfe\u7a0b\u3001\u65e5\u671f\u548c\u65f6\u95f4\u4fe1\u606f\u3002")
    val stale = ArbText("aiStale", "\u8bfe\u8868\u5df2\u53d8\u5316\uff0c\u8bf7\u91cd\u65b0\u751f\u6210\u4fee\u6539\u65b9\u6848\u3002")
    val conflict = ArbText("aiConflict", "\u4fee\u6539\u4f1a\u4ea7\u751f\u65f6\u95f4\u51b2\u7a81\uff0c\u8bf7\u6838\u5bf9\u51b2\u7a81\u6216\u8c03\u6574\u5b89\u6392\u3002")
    val calendarMissing = ArbText("aiCalendarMissing", "\u8bf7\u5148\u8bbe\u7f6e\u5f00\u5b66\u65e5\u671f\uff0c\u518d\u67e5\u8be2\u8bfe\u6b21\u6216\u7a7a\u6863\u3002")
    val missingInfo = ArbText("aiMissingInfo", "\u4fe1\u606f\u4e0d\u5b8c\u6574\uff0c\u8bf7\u8865\u5145\u8bfe\u7a0b\u540d\u79f0\u3001\u661f\u671f\u3001\u8282\u6b21\u6216\u5468\u6b21\u3002")
    val networkError = ArbText("aiNetworkError", "\u8bf7\u6c42\u672a\u6210\u529f\uff0c\u8bf7\u68c0\u67e5\u63a5\u53e3\u5730\u5740\u3001Key\u3001\u6a21\u578b\u548c\u7f51\u7edc\u3002")
    val noFree = ArbText("aiNoFree", "\u6ca1\u6709\u8db3\u591f\u7684\u8fde\u7eed\u7a7a\u6863\uff0c\u8bf7\u8c03\u6574\u65f6\u957f\u6216\u65e5\u671f\u8303\u56f4\u3002")
    val noHistory = ArbText("aiNoHistory", "\u6682\u65e0\u5386\u53f2\u5bf9\u8bdd")
    val clearHistory = ArbText("aiClearHistory", "\u6e05\u9664\u5bf9\u8bdd\u8bb0\u5f55")
    val advanced = ArbText("aiAdvanced", "\u9ad8\u7ea7\u53c2\u6570")
    val tokenParameter = ArbText("aiTokenParameter", "\u957f\u5ea6\u53c2\u6570\u540d\u79f0")
    val outputFormat = ArbText("aiOutputFormat", "\u8f93\u51fa\u683c\u5f0f")
    val toolsUnsupported = ArbText("aiToolsUnsupported", "\u6b64\u670d\u52a1\u672a\u5b8c\u6210\u5de5\u5177\u8c03\u7528\u6d4b\u8bd5\uff0c\u8bf7\u786e\u8ba4\u6a21\u578b\u652f\u6301\u5de5\u5177\u8c03\u7528\u3002")
    fun operationTitle(toolName: String): String = when {
        toolName.startsWith("settings_") -> ArbText("settingsTitle", "\u8bfe\u8868\u8bbe\u7f6e")
        toolName.startsWith("appearance_") -> ArbText("appearanceTitle", "\u5916\u89c2\u4e0e\u914d\u8272")
        toolName.startsWith("timetable_import") -> ArbText("courseImportTitle", "\u5bfc\u5165\u8bfe\u7a0b")
        toolName == "timetable_time_scheme" -> ArbText("timeSchemeTitle", "\u65f6\u95f4\u6a21\u677f")
        toolName.startsWith("timetable_") -> ArbText("timetableManagement", "\u8bfe\u8868\u7ba1\u7406")
        toolName.startsWith("transfer_") || toolName.startsWith("pickup_") -> ArbText("dataTransferTitle", "\u6570\u636e\u5907\u4efd\u4e0e\u8fc1\u79fb")
        toolName.startsWith("couple_") -> ArbText("coupleTimetableTitle", "\u60c5\u4fa3\u8bfe\u8868")
        toolName.startsWith("sync_") -> ArbText("cloudSyncTitle", "\u4e91\u540c\u6b65")
        toolName.startsWith("calendar_") -> ArbText("icsExportTitle", "\u5bfc\u51fa\u65e5\u5386")
        toolName.startsWith("statistics_") -> ArbText("statisticsTitle", "\u8bfe\u7a0b\u7edf\u8ba1")
        toolName.startsWith("widget_") -> ArbText("homeWidgetEntryTitle", "\u684c\u9762\u5c0f\u7ec4\u4ef6")
        toolName.startsWith("live_") -> ArbText("liveSettingsTitle", "\u8d85\u7ea7\u5c9b\u4e0e\u901a\u77e5")
        toolName.startsWith("weather_") -> ArbText("weatherSettingsTitle", "\u5929\u6c14")
        toolName.startsWith("holiday_") -> ArbText("holidaySettingsTitle", "\u8282\u5047\u65e5\u6807\u8bb0")
        toolName == "ai_manage" -> services
        else -> operationResult
    }.text

    fun operationAction(action: String): String = when {
        action == "undo" || action.endsWith("_undo") -> undo
        action == "enable" -> operationEnable
        action == "disable" || action in setOf("unlink", "unbind", "disconnect") -> operationDisable
        action.startsWith("delete") || action.startsWith("remove") -> operationDelete
        action.startsWith("clear") -> operationClear
        action == "reset" -> operationReset
        action.startsWith("add") || action in setOf("create", "duplicate", "new_conversation") -> operationAdd
        action.startsWith("select") || action == "switch" -> operationSelect
        action.contains("export") || action.contains("share") -> operationExport
        action.contains("import") || action.contains("restore") -> operationImport
        action.startsWith("update") || action.startsWith("set") || action.startsWith("upsert") ||
            action in setOf("rename", "save", "apply", "before", "after", "order", "apply_time_scheme") -> operationUpdate
        else -> operationExecute
    }.text

    fun operationStep(key: String): String? = when (key) {
        "courseStatus" -> stepCourses
        "macroStatus" -> stepMacro
        "bindingStatus" -> stepBinding
        "interactionStatus" -> stepInteraction
        "settingsSaved" -> stepSettingsSaved
        "runtimeRefreshed" -> stepRuntime
        "preset_time" -> stepClock
        "school_time_schemes" -> stepTimeSchemes
        "combo_schedule" -> stepScheduleRules
        else -> null
    }?.text

    fun error(code: String?): String = when {
        code == "ai_tools_unsupported" -> toolsUnsupported.text
        code == "ai_permission_denied" -> permissionDenied.text
        code == "ai_cancelled" -> cancelled.text
        code == "ai_incomplete_response" -> incomplete.text
        code in setOf("ai_http_401", "ai_http_403") -> keyError.text
        code == "ai_http_404" -> modelError.text
        code == "ai_http_429" -> limitError.text
        code == "ai_stale" -> stale.text
        code == "ai_conflict" -> conflict.text
        code == "ai_calendar_missing" -> calendarMissing.text
        code == "ai_no_free_time" -> noFree.text
        code?.startsWith("ai_http_") == true -> networkError.text
        code in setOf("ai_information_missing", "ai_weeks_missing", "ai_duration_missing") -> missingInfo.text
        else -> error.text
    }
}

