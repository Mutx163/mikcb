package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.WallpaperHistoryRowModel
import com.mutx163.qingyu.core.MiniJson

class WallpaperHistoryUndoLedger(private val now: () -> Long = System::currentTimeMillis) {
    private data class Removal(val profileId: String?, val before: List<WallpaperHistoryRowModel>, val after: String, val expires: Long)
    private val removals = mutableMapOf<String, Removal>()

    fun record(key: String, profileId: String?, before: List<WallpaperHistoryRowModel>, after: List<WallpaperHistoryRowModel>) {
        removals.entries.removeAll { it.value.expires < now() }
        removals[key] = Removal(profileId, before, version(after), now() + 2500)
    }

    fun consume(key: String, profileId: String?, current: List<WallpaperHistoryRowModel>): List<WallpaperHistoryRowModel> {
        val removal = requireNotNull(removals.remove(key)) { "undo_unavailable" }
        check(removal.profileId == profileId && now() <= removal.expires && version(current) == removal.after) { "undo_expired_or_history_changed" }
        return removal.before
    }

    private fun version(history: List<WallpaperHistoryRowModel>) = MiniJson.encode(history.map { it.toJson() })
}
