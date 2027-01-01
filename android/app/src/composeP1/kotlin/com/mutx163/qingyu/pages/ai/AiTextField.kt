package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import top.yukonga.miuix.kmp.basic.TextField

@Composable
internal fun AiTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: String = "", singleLine: Boolean = false, visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true, trailingIcon: (@Composable () -> Unit)? = null) {
    val state = remember { TextFieldState(value) }
    val currentValue by rememberUpdatedState(value)
    val update by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) { if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value) }
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { text -> if (text != currentValue) update(text) } }
    TextField(state = state, label = label, modifier = modifier,
        enabled = enabled,
        trailingIcon = trailingIcon,
        lineLimits = when (singleLine) { true -> TextFieldLineLimits.SingleLine; false -> TextFieldLineLimits.Default },
        outputTransformation = when (visualTransformation == VisualTransformation.None) {
            true -> null
            false -> { { replace(0, length, "\u2022".repeat(length)) } }
        })
}
