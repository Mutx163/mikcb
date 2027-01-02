package com.mutx163.qingyu.pages.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

internal data class SettingsPaneKey(val entry: SettingsPaneEntry) : NavKey

/** 跟随外层条目的 ViewModelStore，宿主被 opaqueDepth 卸载时仍保留详情历史。 */
internal class SettingsPaneNavigationState(initial: SettingsPaneHistory) : ViewModel() {
    var history by mutableStateOf(initial)
        private set
    val compactStack = navBackStackOf(*history.visibleEntries(false).map(::SettingsPaneKey).toTypedArray())
    val wideStack = navBackStackOf(*history.visibleEntries(true).map(::SettingsPaneKey).toTypedArray())

    fun update(next: SettingsPaneHistory) {
        if (history == next) return
        compactStack.clear()
        compactStack.addAll(next.visibleEntries(false).map(::SettingsPaneKey))
        wideStack.clear()
        wideStack.addAll(next.visibleEntries(true).map(::SettingsPaneKey))
        history = next
    }
}

@Composable
internal fun rememberSettingsPaneNavigation(wide: Boolean): SettingsPaneNavigationState {
    var savedHistory by rememberSaveable(stateSaver = SettingsPaneHistorySaver) {
        mutableStateOf(SettingsPaneHistory().let { if (wide) it.expand() else it })
    }
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val navigation = remember(owner) {
        ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsPaneNavigationState(savedHistory) as T
        })[SettingsPaneNavigationState::class.java]
    }
    SideEffect { savedHistory = navigation.history }
    return navigation
}

private val SettingsPaneHistorySaver = listSaver<SettingsPaneHistory, String>(
    save = { history ->
        listOf(history.categoryId, history.nextToken.toString()) + history.entries.flatMap {
            listOf(it.pageId.orEmpty(), it.token.toString())
        }
    },
    restore = { saved ->
        SettingsPaneHistory(
            entries = saved.drop(2).chunked(2).map { SettingsPaneEntry(it[0].takeIf(String::isNotEmpty), it[1].toLong()) },
            categoryId = saved[0],
            nextToken = saved[1].toLong(),
        )
    },
)

/** rc08 NavDisplay 的条目 dispatcher 配方：底栏预组合的设置页不能抢当前根页返回。 */
@Composable
internal fun SettingsPaneBackScope(active: Boolean, content: @Composable () -> Unit) {
    val parent = checkNotNull(LocalNavigationEventDispatcherOwner.current)
    val dispatcher = remember(parent) {
        NavigationEventDispatcher(parent = parent.navigationEventDispatcher).also { it.isEnabled = active }
    }
    SideEffect {
        try {
            dispatcher.isEnabled = active
        } catch (_: IllegalStateException) {
            // 与官方一致：祖先先 dispose 时，子树的延后清理不能再次写入。
        }
    }
    DisposableEffect(dispatcher) {
        onDispose {
            try {
                dispatcher.dispose()
            } catch (_: IllegalStateException) {
                // 父 dispatcher 的级联清理已完成。
            }
        }
    }
    val owner = remember(dispatcher) {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = dispatcher
        }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner, content = content)
}
