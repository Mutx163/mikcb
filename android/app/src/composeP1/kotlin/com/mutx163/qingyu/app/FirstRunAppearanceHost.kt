package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.pages.live.DisplaySettingsStrings
import com.mutx163.qingyu.pages.settings.BingGalleryBinaryHttp
import com.mutx163.qingyu.pages.settings.BingGalleryHost
import com.mutx163.qingyu.pages.settings.BingGalleryHttp
import com.mutx163.qingyu.pages.settings.BingWallpaperStore
import com.mutx163.qingyu.pages.settings.FirstRunAppearanceDraft
import com.mutx163.qingyu.pages.settings.SettingsStringsExt2
import com.mutx163.qingyu.pages.settings.WallpaperPositionPickerHost
import com.mutx163.qingyu.pages.shellPageIdForRoute
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

private object FirstRunEditor : NavKey
private object FirstRunGallery : NavKey
private object FirstRunPosition : NavKey

/** 引导及壁纸子页共享内存草稿，离开引导前不改正式设置。 */
@Composable
fun FirstRunAppearanceHost(
    store: TimetableSettingsModelStore,
    repository: TimetableRepository,
    bingHttp: BingGalleryHttp,
    bingBinaryHttp: BingGalleryBinaryHttp,
    onHome: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalAppSnackbar.current
    val bingStore = remember(context) { BingWallpaperStore(PrefsKeyValueStore(context)) }
    val draft = rememberSaveable(store, saver = Saver(
        save = { it.save() },
        restore = FirstRunAppearanceDraft::restore,
    )) { FirstRunAppearanceDraft.create(store, bingStore) }
    val backStack = remember { navBackStackOf(FirstRunEditor) }
    val childSessionId = rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val previewRepository = rememberAppearancePreviewRepository(repository)
    val firstWeek = remember(previewRepository) {
        previewRepository.snapshot.scheduledCourses.flatMap { it.activeWeeks }.minOrNull()
    }
    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        transition = NavTransitions.MiuixDefault,
        effects = NavDisplayEffects.Default,
    ) {
        entry<FirstRunEditor> {
            AppearanceEditorHost(
                store = draft.settings, repository = previewRepository, onBack = onHome,
                bingHttp = bingHttp, bingBinaryHttp = bingBinaryHttp,
                firstRun = true, draftBingStore = draft.wallpapers, homeSelectedWeek = firstWeek,
                onApplyDraft = {
                    val applied = runCatching { draft.applyTo(store, bingStore) }.getOrDefault(false)
                    if (!applied) snackbar.show(SettingsStringsExt2.saveFailed.text)
                    applied
                },
                onNavigate = { route ->
                    childSessionId.value = route.substringAfter("editorSessionId=", "").substringBefore('&').takeIf { it.isNotEmpty() }
                    when (shellPageIdForRoute(route)) {
                        "b.bingGallery" -> backStack.add(FirstRunGallery)
                        "b.wallpaperPosition" -> backStack.add(FirstRunPosition)
                    }
                },
            )
        }
        entry<FirstRunGallery> {
            BingGalleryHost(
                store = draft.settings, editorSessionId = childSessionId.value,
                onBack = { backStack.removeLastOrNull() },
                bingHttp = bingHttp, bingBinaryHttp = bingBinaryHttp,
            )
        }
        entry<FirstRunPosition> {
            WallpaperPositionPickerHost(
                store = draft.settings, editorSessionId = childSessionId.value,
                onBack = { backStack.removeLastOrNull() },
            )
        }
    }
}

@Composable
internal fun rememberAppearancePreviewRepository(repository: TimetableRepository): TimetableRepository = remember(repository) {
    if (repository.snapshot.scheduledCourses.isNotEmpty()) return@remember repository
    val sample = TimetableRepository(TimetableStore(InMemoryKeyValueStore()))
    val sections = sample.snapshot.settings.sections
    (1..5).forEach { day ->
        val start = if (day % 2 == 1) 1 else 3
        sample.addCourse(Course(
            id = "appearance-sample-$day",
            name = if (day % 2 == 1) DisplaySettingsStrings.sampleCourse.text else DisplaySettingsStrings.sampleNextClass.text,
            teacher = DisplaySettingsStrings.sampleTeacher.text,
            location = DisplaySettingsStrings.sampleLocation.text,
            dayOfWeek = day, startSection = start, endSection = start + 1,
            startTime = sections[start - 1].startTime, endTime = sections[start].endTime,
            color = listOf("#3B82F6", "#8B5CF6", "#10B981", "#F59E0B", "#EC4899")[day - 1],
        ))
    }
    sample
}
