package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.app.TimetableRepository

/** 手动、自动及 AI 检查共享同一仓储的在途读取。 */
internal object WarehouseCourseCheckGate {
    private val owners = mutableMapOf<TimetableRepository, Any>()
    @Synchronized fun acquire(repository: TimetableRepository, owner: Any): Boolean {
        if (owners[repository] === owner) return true
        if (owners.containsKey(repository)) return false
        owners[repository] = owner
        return true
    }
    @Synchronized fun release(repository: TimetableRepository, owner: Any) {
        if (owners[repository] === owner) owners.remove(repository)
    }
    @Synchronized fun busy(repository: TimetableRepository) = owners.containsKey(repository)
}
