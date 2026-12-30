package com.mutx163.qingyu.pages

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 运行期控制应用是否把返回事件交给系统的 OnBackInvoked 通道（对齐 XMillet `PredictiveBackController`）。
 *
 * 位值只在 ViewRootImpl 构造窗口时读取一次，因此切换后需重建 Activity 才生效。
 * 仅在 Android 14+ 允许开启：Android 13 的 ROM 兼容回调会把返回合成成 BACK 键事件，
 * 与自建回调形成自循环直至 ANR。
 */
object PredictiveBackController {
    private const val TAG = "PredictiveBack"
    private const val METHOD_SET_ENABLE_ON_BACK_INVOKED = "setEnableOnBackInvokedCallback"
    private const val HIDDEN_API_SIGNATURE =
        "Landroid/content/pm/ApplicationInfo;->setEnableOnBackInvokedCallback"

    val supportsPredictiveBack: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun applyPredictiveBackEnabled(app: Application, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val target = enabled && supportsPredictiveBack
        runCatching {
            HiddenApiBypass.addHiddenApiExemptions(HIDDEN_API_SIGNATURE)
            val method = ApplicationInfo::class.java.getDeclaredMethod(
                METHOD_SET_ENABLE_ON_BACK_INVOKED,
                Boolean::class.javaPrimitiveType,
            )
            method.isAccessible = true
            method.invoke(app.applicationInfo, target)
        }.onFailure { throwable ->
            Log.w(TAG, "applyPredictiveBackEnabled failed: ${throwable.javaClass.simpleName}")
        }
    }
}
