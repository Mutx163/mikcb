package com.mutx163.qingyu.app

import android.content.Context
import android.util.Log
import com.mutx163.qingyu.R
import com.mutx163.qingyu.pages.live.LiveCourseTestSessions
import com.mutx163.qingyu.pages.live.LiveCourseTestStage
import com.mutx163.qingyu.pages.live.LiveDisplayCodec
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The same native preview refresh used by the manual editor, including its notification acknowledgement. */
object AiLivePreviewRefresh {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val refreshMutex = Mutex()

    fun refresh(context: Context, repository: TimetableRepository) {
        if (LiveCourseTestSessions.current() == null) return
        scope.launch {
            refreshMutex.withLock {
            val session = LiveCourseTestSessions.current() ?: return@withLock
            val settings = repository.settingsJson()
            val display = if (session.stage == LiveCourseTestStage.BEFORE_CLASS) LiveDisplayCodec.readBeforeClass(settings)
                else LiveDisplayCodec.readDuringEnd(settings)
            val trigger = LiveTestTrigger(context.applicationContext, repository, repository::settingsJson) { key ->
                context.getString(if (key == com.mutx163.qingyu.widgetdata.MILESTONE_RECENT_END_LABEL_KEY)
                    R.string.milestone_recent_end else R.string.milestone_next_start)
            }
            try {
                trigger.hotUpdateIfSettingsChanged(display)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Log.w("AiLivePreviewRefresh", "Preview refresh failed", error)
            }
            }
        }
    }
}
