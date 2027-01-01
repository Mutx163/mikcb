package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.app.HomeBackdropChrome
import com.mutx163.qingyu.app.HomeMenuStyle
import com.mutx163.qingyu.app.HomeNavigationForm
import com.mutx163.qingyu.app.HomeTitleStyle
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.rememberHomeBackdropChrome
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.shell.HomeDockNavModel
import com.mutx163.qingyu.pages.shell.HomeGlassDock
import com.mutx163.qingyu.pages.shell.HomeNavIcons
import com.mutx163.qingyu.pages.shellTimetableMenuSupported
import com.mutx163.qingyu.pages.timetable.TimetableChromeBandGlass
import com.mutx163.qingyu.pages.timetable.TimetableMenuGrid
import com.mutx163.qingyu.pages.timetable.TimetableTopBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HomeMenuEditorPreview(settingsModel: TimetableSettingsModel) {
    val entries = settingsModel.homeGridMenuActions.map { HomeNavIcons.menuItem(it) }
    if (settingsModel.homeMenuStyle == HomeMenuStyle.GRID) {
        QingyuCard(
            modifier = Modifier.fillMaxWidth().padding(bottom = QingyuSectionGap),
            insideMargin = PaddingValues(4.dp),
        ) {
            TimetableMenuGrid(
                entries = entries,
                accent = MiuixTheme.colorScheme.primary,
                onSelect = {},
            )
        }
        return
    }
    EditorPreviewSurface(settingsModel, 128.dp) { chrome, backdrop ->
        TimetableChromeBandGlass(
            material = chrome.material,
            hasBackdrop = chrome.hasBackdrop,
            backdrop = backdrop,
            solidColor = chrome.pageColorArgb?.let { Color(it) } ?: MiuixTheme.colorScheme.background,
            overdrawDp = 0.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TimetableTopBar(
                brand = settingsModel.homeTitleStyle == HomeTitleStyle.BRAND,
                inkPolarity = chrome.chromeInk,
                homeMenuStyle = settingsModel.homeMenuStyle,
                menuItems = entries,
                backdrop = backdrop,
            )
        }
    }
}

@Composable
internal fun GlassDockEditorPreview(
    settingsModel: TimetableSettingsModel,
    timetableSettings: TimetableSettings,
) {
    val previewModel = settingsModel.copy(homeNavigationForm = HomeNavigationForm.GLASS_DOCK)
    var selectedId by remember(settingsModel.timetableHomeViewMode) {
        mutableStateOf(
            when (settingsModel.timetableHomeViewMode) {
                TimetableHomeViewMode.WEEK -> HomeDockNavModel.ACTION_WEEK
                TimetableHomeViewMode.DAY -> HomeDockNavModel.ACTION_DAY
                TimetableHomeViewMode.MONTH -> "monthView"
            },
        )
    }
    EditorPreviewSurface(previewModel, 160.dp) { chrome, backdrop ->
        HomeGlassDock(
            settingsModel = previewModel,
            selectedId = selectedId,
            isNavigable = ::shellTimetableMenuSupported,
            onSelect = { id -> if (HomeDockNavModel.rendersAsRoot(id)) selectedId = id },
            onRoundButton = {},
            backdrop = backdrop,
            wallpaperLuminance = chrome.bands?.dock,
            semesterStartDate = timetableSettings.semesterStartDate?.toLocalDate(),
            semesterWeekCount = timetableSettings.semesterWeekCount,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** 录制实际壁纸，供顶栏按钮或玻璃坞采样。 */
@Composable
private fun EditorPreviewSurface(
    settingsModel: TimetableSettingsModel,
    height: Dp,
    content: @Composable BoxScope.(HomeBackdropChrome, Backdrop?) -> Unit,
) {
    val chrome = rememberHomeBackdropChrome(settingsModel)
    val backdrop = rememberLayerBackdrop()
    val glassAvailable = isRuntimeShaderSupported()
    QingyuCard(modifier = Modifier.fillMaxWidth().padding(bottom = QingyuSectionGap)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(height)
                .background(chrome.pageColorArgb?.let { Color(it) } ?: MiuixTheme.colorScheme.background),
        ) {
            Box(
                modifier = Modifier.matchParentSize().then(
                    when (glassAvailable) {
                        true -> Modifier.layerBackdrop(backdrop)
                        false -> Modifier
                    },
                ),
            ) {
                chrome.backdrop?.invoke(this)
            }
            content(chrome, backdrop.takeIf { glassAvailable })
        }
    }
}
