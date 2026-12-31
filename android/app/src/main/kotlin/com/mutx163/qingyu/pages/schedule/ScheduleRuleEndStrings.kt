package com.mutx163.qingyu.pages.schedule

import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic

fun TimetableSnapshot.ruleEndHint(rule: ScheduleDateRuleData, prefs: KeyValueStore): String? {
    if (!rule.enabled) return null
    val day = ScheduleDateRuleLogic.parseIsoDate(rule.endDate)?.plusDays(1) ?: return null
    val date = day.toLocalDate().toString()
    val next = ScheduleDateRuleLogic.match(day, scheduleDateRules.filterNot { it.id == rule.id })
    if (next != null) {
        val scheme = timeSchemes.firstOrNull { it.id == next.timeSchemeId }
            ?: return ScheduleStrings.locationTimeMatchUnknownScheme.text
        return ArbText("scheduleRuleNext", "{date} 起使用{scheme}").filled("date" to date, "scheme" to scheme.name)
    }
    val imported = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS)?.split(',').orEmpty()
    if (rule.id in imported) {
        val baseId = prefs.getString(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID)
        val base = timeSchemes.firstOrNull { it.id == baseId }
            ?: return ScheduleStrings.locationTimeMatchUnknownScheme.text
        return ArbText("scheduleRuleReturn", "规则生效后，仍使用此作息的课表从 {date} 起切回{scheme}")
            .filled("date" to date, "scheme" to base.name)
    }
    return ArbText("scheduleRuleNoReturn", "结束后不会自动切回。可另设从 {date} 开始的规则。").filled("date", date)
}
