package com.mutx163.qingyu.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** 用户字重调整保留标题与详情的角色差，并限制最大字重。 */
class QingyuTypographyTest {

    @Test fun `resolveShiftedWeight保留角色差`() {
        // 用户 500：标题 700→800、详情 400→500，差值 300 不变。
        assertEquals(800, QingyuTypography.resolveShiftedWeight(500, 700, 0))
        assertEquals(500, QingyuTypography.resolveShiftedWeight(500, 400, 0))
        // 极值收敛：用户 900 时标题顶到 900。
        assertEquals(900, QingyuTypography.resolveShiftedWeight(900, 700, 0))
    }

}
