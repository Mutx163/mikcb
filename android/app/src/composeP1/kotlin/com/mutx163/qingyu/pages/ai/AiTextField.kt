package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AiTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: String = "", singleLine: Boolean = false, visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true, trailingIcon: (@Composable () -> Unit)? = null,
    useLabelAsPlaceholder: Boolean = false, colors: TextFieldColors = TextFieldDefaults.textFieldColors(),
    maxLines: Int = Int.MAX_VALUE, keyboardOptions: KeyboardOptions = KeyboardOptions.Default) {
    val state = remember { TextFieldState(value) }
    val currentValue by rememberUpdatedState(value)
    val update by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) { if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value) }
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { text -> if (text != currentValue) update(text) } }
    TextField(state = state, label = label, modifier = modifier,
        useLabelAsPlaceholder = useLabelAsPlaceholder, colors = colors,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        trailingIcon = trailingIcon,
        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
        lineLimits = when (singleLine) { true -> TextFieldLineLimits.SingleLine; false -> TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines) },
        outputTransformation = when (visualTransformation == VisualTransformation.None) {
            true -> null
            false -> { { replace(0, length, "\u2022".repeat(length)) } }
        })
}
