package com.mutx163.qingyu.pages

import android.content.Context

/**
 * 导航返回动画与手势偏好存储（独立 prefs 文件，不污染课表备份的 `timetable_settings` JSON）。
 */
class NavigationBackPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enablePredictiveBack: Boolean
        get() = prefs.getBoolean(KEY_PREDICTIVE_BACK, true)
        set(value) {
            check(prefs.edit().putBoolean(KEY_PREDICTIVE_BACK, value).commit()) { "navigation_save_failed" }
        }

    var enableSwipeBack: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_BACK, true)
        set(value) {
            check(prefs.edit().putBoolean(KEY_SWIPE_BACK, value).commit()) { "navigation_save_failed" }
        }

    var backAnimationMode: BackAnimationMode
        get() = BackAnimationMode.fromPreferenceIndex(
            prefs.getInt(KEY_BACK_ANIMATION, BackAnimationMode.Miuix.preferenceIndex),
        )
        set(value) {
            check(prefs.edit().putInt(KEY_BACK_ANIMATION, value.preferenceIndex).commit()) { "navigation_save_failed" }
        }

    var backExitDirection: BackExitDirection
        get() = BackExitDirection.fromPreferenceIndex(
            prefs.getInt(KEY_BACK_EXIT_DIRECTION, BackExitDirection.FollowGesture.preferenceIndex),
        )
        set(value) {
            check(prefs.edit().putInt(KEY_BACK_EXIT_DIRECTION, value.preferenceIndex).commit()) { "navigation_save_failed" }
        }

    private companion object {
        const val PREFS_NAME = "qingyu_nav_back_prefs"
        const val KEY_PREDICTIVE_BACK = "ui_predictive_back"
        const val KEY_SWIPE_BACK = "ui_swipe_back"
        const val KEY_BACK_ANIMATION = "ui_back_animation"
        const val KEY_BACK_EXIT_DIRECTION = "ui_back_exit_direction"
    }
}
