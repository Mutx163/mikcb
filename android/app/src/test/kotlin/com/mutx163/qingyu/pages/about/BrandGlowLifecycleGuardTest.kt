package com.mutx163.qingyu.pages.about

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandGlowLifecycleGuardTest {
    private val source = readKotlinSourceNoStrings(
        "android/app/src/composeP1/kotlin/com/mutx163/qingyu/components/QingyuBrandGlow.kt",
    )

    @Test
    fun `navigation lifecycle changes must not replace the shader with a static gradient`() {
        val renderingChoice = source.substringAfter("internal fun QingyuBrandGlow(").substringBefore("val points =")
        assertSourceContains(renderingChoice, "isRuntimeShaderSupported()")
        assertSourceContains(renderingChoice, "Brush.linearGradient(")
        assertSourceLacks(renderingChoice, "Lifecycle.State.RESUMED")
        assertSourceLacks(renderingChoice, "LocalLifecycleOwner")
    }

    @Test
    fun `resuming animation keeps the last phase and excludes time spent paused`() {
        val phase = source.indexOf("val phase = remember { mutableFloatStateOf(0f) }")
        val playback = source.indexOf("LaunchedEffect(lifecycle)")
        assertTrue("流光进度必须保留在生命周期播放协程外", phase >= 0 && playback > phase)
        assertSourceContains(source, "if (lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect")
        assertSourceContains(source, "val startPhase = phase.floatValue")
        assertSourceContains(source, "val origin = withFrameNanos { it }")
        assertSourceContains(source, "val elapsedPhase = (now - origin) / 1_000_000_000f")
        assertSourceContains(source, "phase.floatValue = startPhase + elapsedPhase")
        assertSourceContains(source, "val time = phase.floatValue")
    }
}
