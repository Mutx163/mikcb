package com.mutx163.qingyu.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.preference.TextFieldPreference

/** 将页面草稿同步到官方行内输入，不在输入过程中提交设置。 */
@Composable
fun QingyuTextFieldPreference(
    value: String,
    onValueChange: (String) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onSubmit: (() -> Unit)? = null,
) {
    val state = rememberTextFieldState(value)
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != currentValue) currentOnValueChange(text)
        }
    }
    TextFieldPreference(
        state = state,
        title = title,
        modifier = modifier,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = { performDefaultAction ->
            // 完成键可能早于 snapshotFlow 收集到最后一笔输入，先同步再提交。
            onValueChange(state.text.toString())
            onSubmit?.invoke() ?: performDefaultAction()
        },
    )
}
