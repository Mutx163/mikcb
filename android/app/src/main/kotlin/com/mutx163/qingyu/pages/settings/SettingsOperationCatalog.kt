package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.app.SettingsActionDispatcher
import com.mutx163.qingyu.app.SettingsActionKind
import com.mutx163.qingyu.app.SettingsDispatch
import com.mutx163.qingyu.app.HomeNavigationForm
import com.mutx163.qingyu.app.CourseCardSurfaceStyle
import com.mutx163.qingyu.app.TimetableSettingsModel

/** The visible page specs are also the AI settings allowlist and value contract. */
object SettingsOperationCatalog {
    /** Stable allowlist across prerequisite states; execution still resolves the actual page rows. */
    fun allRows(screenshotSupported: Boolean): List<SettingsRow> = HomeNavigationForm.entries.flatMap { form ->
        CourseCardSurfaceStyle.entries.flatMap { surface ->
            listOf(false, true).flatMap { glass ->
                rows(TimetableSettingsModel(homeNavigationForm = form, courseCardSurfaceStyle = surface,
                    frostedBlurEnabled = glass, linkLiquidGlassTuning = false, glassDockShowAddButton = true,
                    timetableUseUnifiedCardColor = true, widgetShowCountdown = true,
                    homePageWallpaperPath = "catalog-image"), screenshotSupported)
            }
        }
    }.distinctBy { it.id }
    fun changedKeys(model: TimetableSettingsModel, row: SettingsRow): Set<String> {
        val values: List<Any?> = when {
            row.switchValue != null -> listOf(!row.switchValue)
            row.options.isNotEmpty() -> row.options.map { it.id }
            row.slider != null -> listOf(row.slider.min, row.slider.max)
            row.component == MiuixRowComponent.COLOR_SWATCH -> listOf("#123456", "#654321")
            else -> emptyList()
        }
        return values.flatMap { value ->
            com.mutx163.qingyu.app.SettingsOperations.changedFields(model.toJsonPatch(),
                assign(model, row.copy(enabled = true), value).toJsonPatch()).keys
        }.toSet()
    }

    fun rows(model: TimetableSettingsModel, screenshotSupported: Boolean = false): List<SettingsRow> {
        val state = SettingsPageBridge.toSettingsPageState(model)
        val appearance = AppearanceEditorBridge.toState(model)
        return listOf(
            SettingsGeneralPage.spec(state),
            SettingsAppearancePage.spec(state),
            SettingsCourseCardPage.spec(state),
            SettingsTimetablePageSettingsPage.spec(SettingsPageBridge.toTimetablePageState(model, screenshotSupported)),
            SettingsHomeNavigationPage.spec(SettingsPageBridge.toHomeNavigationState(model)),
            SettingsMaterialGeneralPage.spec(state, appearance.material),
            SettingsMaterialCourseCardPage.spec(state, appearance.material),
            SettingsBackdropFlowPage.settingsPage(SettingsPageBridge.toBackdropFlowState(appearance.wallpaper)),
            SettingsHomeWidgetPage.spec(SettingsPageBridge.toHomeWidgetState(model)),
        ).flatMap { it.nodes.flattenedSettingsRows() }
            .filter { it.action == SettingsAction.WRITE_SETTING || it.action == SettingsAction.COLOR_PICKER }
            .distinctBy { it.id } + if (model.timetableUseUnifiedCardColor) listOf(settingsRow(
                SettingsActionDispatcher.ROW_CARD_COLOR_CHIPS, MiuixRowComponent.DROPDOWN,
                SettingsStrings.unifiedCourseCardColorTitle, options = SettingsCourseCardPage.CARD_COLORS.map { nativeOption(it, it) },
                selectedOptionId = model.timetableUnifiedCardColor, action = SettingsAction.WRITE_SETTING)) else emptyList()
    }

    fun assign(model: TimetableSettingsModel, row: SettingsRow, value: Any?): TimetableSettingsModel {
        require(row.enabled) { "setting_disabled:${row.id}" }
        if (row.switchValue != null) {
            require(value is Boolean) { "boolean_required" }
            if (row.switchValue == value) return model
        }
        if (row.options.isNotEmpty()) require(row.options.any { it.id == value }) { "invalid_option" }
        val slider = row.slider
        if (slider != null) {
            require(value is Number && value.toDouble().isFinite() &&
                value.toDouble() in slider.min..slider.max) { "value_out_of_range" }
        }
        if (row.component == MiuixRowComponent.COLOR_SWATCH) {
            require(value is String && Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(value)) { "invalid_color" }
        }
        val target = if (slider != null) SettingsSliderValueLogic.normalize(
            (value as Number).toDouble(), slider.min, slider.max, slider.divisions).toString()
            else value?.toString()
        val result = SettingsActionDispatcher.dispatch(SettingsActionKind.WRITE_SETTING, target, row.id, model)
        require(result is SettingsDispatch.Write && result.wallpaperTarget == null) { "unsupported_setting:${row.id}" }
        return result.model
    }

    fun arrange(model: TimetableSettingsModel, area: String, action: String, id: String?,
        relativeTo: String?, order: List<String>?): TimetableSettingsModel {
        require(area == "menu" || area == "dock") { "invalid_area" }
        val menu = area == "menu"
        val current = if (menu) SettingsHomeMenuEditorPage.editorSeed(model.homeGridMenuActions)
            else SettingsGlassDockEditorPage.sanitize(model.glassDockActions, false).ifEmpty {
                SettingsHomeNavigationPage.DOCK_DEFAULT_ACTIONS }
        val available = if (menu) SettingsHomeNavigationPage.catalog(false).filter { it.visible(false) }.map { it.id }
            else SettingsGlassDockEditorPage.sanitize(
                listOf("day", "week") + DockCategory.entries.flatMap { category ->
                    SettingsGlassDockEditorPage.candidates(category, emptyList(), false).map { it.id } }, false)
        val next = when (action) {
            "reset" -> if (menu) SettingsHomeNavigationPage.GRID_DEFAULT_ACTIONS else SettingsHomeNavigationPage.DOCK_DEFAULT_ACTIONS
            "add" -> {
                require(id in available) { "entry_unavailable" }
                if (id in current) current else current + requireNotNull(id)
            }
            "remove" -> {
                require(!menu || id != "settings") { "settings_entry_pinned" }
                current.filterNot { it == id }
            }
            "order" -> {
                require(order != null && order.toSet() == current.toSet() && order.size == current.size) { "order_must_include_enabled_entries" }
                order
            }
            "before", "after" -> {
                require(id in current && relativeTo in current && id != relativeTo) { "invalid_relative_entry" }
                val remaining = current.filterNot { it == id }.toMutableList()
                remaining.add(remaining.indexOf(relativeTo) + if (action == "after") 1 else 0, requireNotNull(id))
                remaining
            }
            else -> error("invalid_arrangement_action")
        }
        require(next.size in 1..if (menu) 8 else 5) { "entry_limit" }
        return if (menu) model.copy(homeGridMenuActions = next) else model.copy(glassDockActions = next)
    }
}
