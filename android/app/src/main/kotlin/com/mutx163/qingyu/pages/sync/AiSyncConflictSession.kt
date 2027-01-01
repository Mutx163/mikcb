package com.mutx163.qingyu.pages.sync

import com.mutx163.qingyu.sync.SyncConflictInfo
import java.util.concurrent.ConcurrentHashMap

object AiSyncConflictSession {
    private val conflicts = ConcurrentHashMap<String, SyncConflictInfo>()
    fun register(id: String, conflict: SyncConflictInfo) { check(conflicts.putIfAbsent(id, conflict) == null) }
    fun find(id: String): SyncConflictInfo? = conflicts[id]
    fun remove(id: String) { conflicts.remove(id) }
}
