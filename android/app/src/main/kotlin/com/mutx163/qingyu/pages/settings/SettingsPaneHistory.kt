package com.mutx163.qingyu.pages.settings

internal data class SettingsPaneEntry(val pageId: String?, val token: Long)

/** 设置分类与详情的返回历史；空 pageId 是窄屏分类页。 */
internal data class SettingsPaneHistory(
    val entries: List<SettingsPaneEntry> = listOf(SettingsPaneEntry(null, 0)),
    val categoryId: String = "b.general",
    val nextToken: Long = 1,
) {
    fun selectCategory(pageId: String): SettingsPaneHistory? {
        if (pageId !in categories) return null
        return copy(
            entries = listOf(entries.first(), SettingsPaneEntry(pageId, nextToken)),
            categoryId = pageId,
            nextToken = nextToken + 1,
        )
    }

    fun expand(): SettingsPaneHistory =
        if (entries.size == 1) checkNotNull(selectCategory(categoryId)) else this

    fun openChild(expected: SettingsPaneEntry, pageId: String): SettingsPaneHistory? {
        if (entries.last() != expected || pageId !in children[expected.pageId].orEmpty()) return null
        return copy(
            entries = entries + SettingsPaneEntry(pageId, nextToken),
            nextToken = nextToken + 1,
        )
    }

    /** null 表示交还外层，不能把宽屏详情根弹成空白。 */
    fun back(expected: SettingsPaneEntry, wide: Boolean): SettingsPaneHistory? {
        if (entries.last() != expected || entries.size <= if (wide) 2 else 1) return null
        return copy(entries = entries.dropLast(1))
    }

    fun consumesBack(wide: Boolean): Boolean = entries.size > if (wide) 2 else 1

    fun visibleEntries(wide: Boolean): List<SettingsPaneEntry> =
        if (wide) expand().entries.drop(1) else entries

    private companion object {
        val categories = setOf(
            "b.general", "b.appearance", "b.homeNavigation", "b.weather",
            "b.live", "b.homeWidget", "b.holiday",
        )
        // 仅接管这些分类真实发出的普通设置子页；独立编辑与跨域流程沿用外层。
        val children = mapOf(
            "b.appearance" to setOf("b.theme"),
            "b.homeNavigation" to setOf("b.glassDock", "b.glassDockIcon", "b.homeMenuEditor"),
            "b.weather" to setOf("j.weatherCity"),
            "b.live" to setOf("j.keepAlive", "j.reminderTiming", "j.displayBefore", "j.displayDuring", "b.liveSelfCheck"),
            "b.holiday" to setOf("b.holidayAdvanced"),
        )
    }
}
