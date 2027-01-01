package com.mutx163.qingyu.pages.live

data class LiveSettingOperation(
    val id: String, val title: String, val schema: Map<String, Any?>,
    val apply: (LiveDisplayState, Any?) -> LiveDisplayState,
)

/** Explicit display operations use the same state and value tables as the manual editor. */
object LiveOperationCatalog {
    private fun boolean(id: String, title: String, apply: (LiveDisplayState, Boolean) -> LiveDisplayState) =
        LiveSettingOperation(id, title, mapOf("type" to "boolean")) { state, value ->
            require(value is Boolean) { "boolean_required" }; apply(state, value)
        }
    private fun number(id: String, title: String, min: Double, max: Double,
        apply: (LiveDisplayState, Double) -> LiveDisplayState) =
        LiveSettingOperation(id, title, mapOf("type" to "number", "minimum" to min, "maximum" to max)) { state, value ->
            require(value is Number && value.toDouble() in min..max) { "number_out_of_range" }
            apply(state, value.toDouble())
        }
    private fun <T> option(id: String, title: String, values: List<T>, wire: (T) -> String,
        apply: (LiveDisplayState, T) -> LiveDisplayState) =
        LiveSettingOperation(id, title, mapOf("type" to "string", "enum" to values.map(wire))) { state, value ->
            val selected = values.firstOrNull { wire(it) == value } ?: error("invalid_option")
            apply(state, selected)
        }

    fun display(state: LiveDisplayState, duringEnd: Boolean, includeUnavailable: Boolean = false): List<LiveSettingOperation> = buildList {
        if (duringEnd) add(boolean("follow_before", "Follow before-class display settings") { s, v -> s.withDuringEndFollowBeforeClass(v) })
        if (!includeUnavailable && duringEnd && state.duringEndFollowBeforeClass) return@buildList
        add(boolean("course_name", "Show course name") { s, v -> s.withShowCourseName(v) })
        add(boolean("short_name", "Prefer short name") { s, v -> s.withUseShortName(v) })
        add(boolean("location", "Show location") { s, v -> s.withShowLocation(v) })
        add(boolean("countdown", "Show countdown") { s, v -> s.withShowCountdown(v) })
        add(boolean("stage", "Show stage text") { s, v -> s.withShowStageText(v) })
        add(boolean("hide_prefix", "Hide countdown prefix") { s, v -> s.withHidePrefixText(v) })
        if (includeUnavailable || state.showCountdown) add(option("countdown_style", "Countdown format", LiveCountdownTextStyle.entries,
            { it.wireValue() }) { s, v -> s.withCountdownTextStyle(v) })
        if (!duringEnd) {
            add(option("quick_action", "Before-class quick action", LiveBeforeClassQuickAction.entries, { it.wireValue() }) { s, v -> s.withBeforeClassQuickAction(v) })
            if (includeUnavailable || state.beforeClassQuickAction != LiveBeforeClassQuickAction.NONE) add(option("quick_action_minutes", "Quick action automatic lead minutes",
                LiveDisplayLogic.quickActionAutoMinuteOptions(), { it.toString() }) { s, v -> s.withBeforeClassQuickActionAutoMinutes(v) })
        }
        add(boolean("label_image", "Enable label image") { s, v -> s.withEnableMiuiIslandLabelImage(v) })
        if (includeUnavailable || state.enableMiuiIslandLabelImage) {
            add(option("label_style", "Label style", MiuiIslandLabelStyle.entries, { it.wireValue() }) { s, v -> s.withMiuiIslandLabelStyle(v) })
            add(option("label_content", "Label text content", MiuiIslandLabelContent.entries, { it.wireValue() }) { s, v -> s.withMiuiIslandLabelContent(v) })
            add(option("label_color", "Label text color", LiveDisplayLogic.LABEL_COLORS, { it }) { s, v -> s.withMiuiIslandLabelFontColor(v) })
            add(option("label_weight", "Label font weight", MiuiIslandLabelFontWeight.entries, { it.wireValue() }) { s, v -> s.withMiuiIslandLabelFontWeight(v) })
            add(option("label_quality", "Label render quality", MiuiIslandLabelRenderQuality.entries, { it.wireValue() }) { s, v -> s.withMiuiIslandLabelRenderQuality(v) })
            add(number("label_size", "Label font size", LiveDisplayLogic.LABEL_FONT_SIZE_MIN, LiveDisplayLogic.LABEL_FONT_SIZE_MAX) { s, v -> s.withMiuiIslandLabelFontSize(v) })
            add(number("label_x", "Label X offset", LiveDisplayLogic.LABEL_OFFSET_MIN, LiveDisplayLogic.LABEL_OFFSET_MAX) { s, v -> s.withMiuiIslandLabelOffsetX(v) })
            add(number("label_y", "Label Y offset", LiveDisplayLogic.LABEL_OFFSET_MIN, LiveDisplayLogic.LABEL_OFFSET_MAX) { s, v -> s.withMiuiIslandLabelOffsetY(v) })
            if (includeUnavailable || (state.miuiIslandLabelStyle == MiuiIslandLabelStyle.ICON_AND_TEXT && !state.miuiIslandLabelLogoPath.isNullOrEmpty())) add(number("logo_radius", "Label logo corner radius",
                LiveDisplayLogic.LABEL_LOGO_CORNER_MIN, LiveDisplayLogic.LABEL_LOGO_CORNER_MAX) { s, v -> s.withMiuiIslandLabelLogoCornerRadius(v) })
        }
        add(option("expanded_icon_mode", "Expanded icon style", MiuiIslandExpandedIconMode.entries, { it.wireValue() }) { s, v ->
            val next = s.withMiuiIslandExpandedIconMode(v)
            if (v == MiuiIslandExpandedIconMode.CUSTOM_IMAGE) next else next.withMiuiIslandExpandedIconPath(null)
        })
        add(LiveSettingOperation("detail_order", "Expanded detail visibility and order; an empty list hides all fields", mapOf(
            "type" to "array", "items" to mapOf("type" to "string", "enum" to LiveDisplayLogic.defaultDetailFieldsForStage(duringEnd).map { it.wireValue }),
            "uniqueItems" to true)) { s, value ->
            require(value is List<*> && value.distinct().size == value.size) { "invalid_detail_order" }
            s.withExpandedDetailFields(value.map { raw ->
                LiveDisplayLogic.defaultDetailFieldsForStage(duringEnd).firstOrNull { it.wireValue == raw } ?: error("invalid_detail_field") })
        })
    }
}
