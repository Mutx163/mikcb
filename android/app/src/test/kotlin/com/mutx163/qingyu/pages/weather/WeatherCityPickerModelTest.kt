package com.mutx163.qingyu.pages.weather

import org.junit.Assert.assertEquals
import org.junit.Test

/** 定位失败原因映射到对应的操作提示。 */
class WeatherCityPickerModelTest {

    @Test
    fun `定位错误枚举提示转换严格对应预设文案`() {
        assertEquals("请先开启系统定位服务", WeatherStrings.locationFailureMessage(WeatherLocationFailure.SERVICE_DISABLED))
        assertEquals("没有位置权限，无法获取当前位置", WeatherStrings.locationFailureMessage(WeatherLocationFailure.PERMISSION_DENIED))
        assertEquals("位置权限已被拒绝，请到系统设置里允许本应用使用位置", WeatherStrings.locationFailureMessage(WeatherLocationFailure.PERMISSION_DENIED_FOREVER))
        assertEquals("定位超时，请到窗边或室外再试，或直接搜索城市", WeatherStrings.locationFailureMessage(WeatherLocationFailure.TIMEOUT))
        assertEquals("定位失败，请改用手动搜索城市", WeatherStrings.locationFailureMessage(WeatherLocationFailure.FAILED))
        assertEquals("已定位，但解析不出地名，请改用手动搜索城市", WeatherStrings.locationFailureMessage(WeatherLocationFailure.ADDRESS_UNAVAILABLE))
    }
}
