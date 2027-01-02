package com.mutx163.qingyu.pages.guide

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.mutx163.qingyu.UmengApplication
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.platform.PrefsKeyValueStore

/** 取消首课操作后传入 returnToWelcome，保留已保存的同意，允许重新选择。 */
@Composable
fun FirstRunPrivacyGate(
    wiring: ShellWiring,
    returnToWelcome: Boolean = false,
    onCompleted: (routePageId: String?) -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val privacy = remember { PrivacyConsentPreferences(PrefsKeyValueStore(context)) }
    val startup = remember { StartupFlowPreferences(PrefsKeyValueStore(context)) }
    val accepted = remember { privacy.hasAcceptedPrivacyPolicy() }
    val seen = remember { privacy.hasSeenUserGuide() }
    if (!returnToWelcome && !FirstRunPrivacyFlow.needsGuide(accepted, seen)) {
        LaunchedEffect(Unit) { onCompleted(null) }
        return
    }

    fun follow(target: GuideTarget) {
        if (target == GuideTarget.Import || target == GuideTarget.Manual ||
            target == GuideTarget.Home || target == GuideTarget.Restore || target == GuideTarget.Appearance
        ) {
            UmengApplication.refreshPrivacyConsentGate(context)
        }
        when (target) {
            GuideTarget.Import -> onCompleted("g1.importEntry")
            GuideTarget.Manual -> onCompleted("d1.addCourse")
            GuideTarget.Appearance -> onCompleted("b.appearanceEditor")
            GuideTarget.Home -> onCompleted(null)
            GuideTarget.Exit -> context.findActivity()?.finish()
            GuideTarget.SaveFailed -> appSnackbar.show(GuideStrings.saveFailed.text)
            GuideTarget.Restore, GuideTarget.Privacy,
            GuideTarget.Welcome, GuideTarget.NewProfile -> Unit
        }
    }

    val back = { follow(FirstRunPrivacyFlow.onWelcomeBack(privacy, startup)) }
    BackHandler(onBack = back)
    UserGuideHost(
        wiring = wiring,
        onBack = back,
        onOpenPage = onCompleted,
        requirePrivacyConsent = FirstRunPrivacyFlow.requiresConsent(accepted),
        initialPrivacyChecked = accepted,
        onFirstRunChoice = { choice, checked ->
            FirstRunPrivacyFlow.proceed(choice, privacy, startup, checked).also(::follow)
        },
    )
}

/**
 * 从任意 Context 找宿主 Activity。
 *
 * 不能直接 `context as? Activity`：Compose 拿到的 Context 经常是 `ContextThemeWrapper`，
 * 直接转型会一直失败，于是「退出应用」按钮点了没反应（同款坑见 `PickupCodesHost`）。
 */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
