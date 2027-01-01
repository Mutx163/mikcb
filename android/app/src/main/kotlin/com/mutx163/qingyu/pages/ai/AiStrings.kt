package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.ArbText

object AiStrings {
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
    val chooseImage = ArbText("aiChooseImage", "\u9009\u62e9\u622a\u56fe")
    val imageSelected = ArbText("aiImageSelected", "\u5df2\u9009\u62e9\u56fe\u7247")
    val removeImage = ArbText("aiRemoveImage", "\u79fb\u9664\u56fe\u7247")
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
    val requestNotice = ArbText("aiRequestNotice", "\u6d88\u606f\u3001\u6240\u9009\u56fe\u7247\u548c\u5fc5\u8981\u8bfe\u8868\u4fe1\u606f\u5c06\u53d1\u9001\u5230\u6240\u9009\u670d\u52a1\uff0c\u53ef\u80fd\u4ea7\u751f\u8d39\u7528\u3002")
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

