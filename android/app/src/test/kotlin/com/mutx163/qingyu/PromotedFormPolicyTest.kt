package com.mutx163.qingyu

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PromotedFormPolicy] 的**行为断言**（JVM 直测，第三轮返工 hy2 点名的「核心改动零行为测试」）。
 *
 * 三档必须覆盖：小米形态（miui.focus.param 上岛不看 SDK）、通知开关关闭、渠道关闭；
 * 另加 R19：小米但 ROM 不支持焦点通知（或用户关了）时不得按「会上岛」逐秒刷新。
 */
class PromotedFormPolicyTest {

    private fun promote(
        stage: String? = "beforeClass",
        shouldPromote: Boolean = true,
        isXiaomiFocusCapable: Boolean = false,
        sdkInt: Int = 36,
        notificationsAllowed: Boolean = true,
        channelEnabled: Boolean = true,
        canPostPromoted: Boolean = true,
    ) = PromotedFormPolicy.isPromotedFormActive(
        stage = stage,
        shouldPromote = shouldPromote,
        isXiaomiFocusCapable = isXiaomiFocusCapable,
        sdkInt = sdkInt,
        notificationsAllowed = notificationsAllowed,
        channelEnabled = channelEnabled,
        canPostPromoted = canPostPromoted,
    )

    @Test
    fun `小米形态 低SDK且系统未授权 仍视为会上岛`() {
        // miui.focus.param 上岛不看 SDK：不看 sdkInt / canPostPromoted。
        assertTrue(
            promote(isXiaomiFocusCapable = true, sdkInt = 30, canPostPromoted = false),
        )
    }

    @Test
    fun `小米但ROM不支持焦点通知 退回通用promoted判据`() {
        val capable = PromotedFormPolicy.isXiaomiFocusCapable(
            isXiaomiFamily = true, focusProtocol = 0, focusAllowed = null,
        )
        assertFalse(capable)
        assertFalse(promote(isXiaomiFocusCapable = capable, sdkInt = 34, canPostPromoted = false))
        // 不支持焦点通知但已是 Android 16 且系统授权 promoted：仍按原生岛算。
        assertTrue(promote(isXiaomiFocusCapable = capable, sdkInt = 36, canPostPromoted = true))
    }

    @Test
    fun `小米焦点通知能力 按协议版本与权限判`() {
        assertTrue(PromotedFormPolicy.isXiaomiFocusCapable(true, focusProtocol = 1, focusAllowed = true))
        assertTrue(PromotedFormPolicy.isXiaomiFocusCapable(true, focusProtocol = 3, focusAllowed = null))
        // 用户关了本应用焦点通知权限。
        assertFalse(PromotedFormPolicy.isXiaomiFocusCapable(true, focusProtocol = 3, focusAllowed = false))
        // 非小米即便读到协议值也不算。
        assertFalse(PromotedFormPolicy.isXiaomiFocusCapable(false, focusProtocol = 3, focusAllowed = true))
    }

    @Test
    fun `通知总开关关闭 一律不上岛`() {
        assertFalse(promote(notificationsAllowed = false))
        assertFalse(promote(isXiaomiFocusCapable = true, notificationsAllowed = false))
    }

    @Test
    fun `渠道被关 一律不上岛`() {
        assertFalse(promote(channelEnabled = false))
        assertFalse(promote(isXiaomiFocusCapable = true, channelEnabled = false))
    }

    @Test
    fun `非小米 需要SDK36且系统授权`() {
        assertFalse(promote(sdkInt = 35, canPostPromoted = true))
        assertFalse(promote(sdkInt = 36, canPostPromoted = false))
        assertTrue(promote(sdkInt = 36, canPostPromoted = true))
    }

    @Test
    fun `状态栏上课模式或未要求promote 不上岛`() {
        assertFalse(promote(stage = "duringClassStatusBar"))
        assertFalse(promote(shouldPromote = false))
    }
}
