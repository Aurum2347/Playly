package com.playly.player.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.res.stringResource
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme

/**
 * Playly's text field: raised surface, placeholder [label] (also read by TalkBack), optional
 * leading icon. Multi-line when [singleLine] is false.
 */
@Composable
fun PlaylyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: Int? = null,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    /** Adds a "Clear" button while there is text (filters). */
    onClear: (() -> Unit)? = null,
    /** Number for digits-only fields (year, track number). */
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    FieldFrame(value.isEmpty(), label, modifier, leadingIcon, onClear) { fieldModifier, textStyle, onFocus ->
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 5,
            textStyle = textStyle,
            cursorBrush = SolidColor(PlaylyTheme.colors.accent),
            keyboardOptions = KeyboardOptions(
                capitalization = if (keyboardType == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                keyboardType = keyboardType,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(onAny = { onImeAction() }),
            modifier = fieldModifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { onFocus(it.isFocused) },
        )
    }
}

/**
 * The same field over a [TextFieldValue], for text set from outside with the cursor placed
 * (search: a picked history entry puts the cursor at its end). Single line, no auto-capitals.
 */
@Composable
fun PlaylyTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: Int? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    onClear: (() -> Unit)? = null,
) {
    FieldFrame(value.text.isEmpty(), label, modifier, leadingIcon, onClear) { fieldModifier, textStyle, onFocus ->
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(PlaylyTheme.colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onImeAction() }),
            modifier = fieldModifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { onFocus(it.isFocused) },
        )
    }
}

/** Surface, border, placeholder, icon and clear button shared by both fields. */
@Composable
private fun FieldFrame(
    isEmpty: Boolean,
    label: String,
    modifier: Modifier,
    leadingIcon: Int?,
    onClear: (() -> Unit)?,
    field: @Composable (Modifier, TextStyle, (Boolean) -> Unit) -> Unit,
) {
    val colors = PlaylyTheme.colors
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) colors.textFaint else colors.borderSoft, PlaylyTheme.motion.tint(), label = "fieldBorder")
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clip(PlaylyTheme.shapes.medium)
            .background(colors.surface)
            .border(PlaylyTheme.spacing.hairline, border, PlaylyTheme.shapes.medium)
            .padding(horizontal = PlaylyTheme.spacing.sm, vertical = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            // 2.1: the icon (search's magnifier) plays its motion when the field gains focus.
            PlaylyIcon(leadingIcon, contentDescription = null, tint = colors.textMuted, size = 20.dp, playOn = riseCount(focused))
            Box(Modifier.padding(start = PlaylyTheme.spacing.xs))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (isEmpty) Text(label, style = PlaylyTheme.typography.body, color = colors.textMuted, maxLines = 1)
            field(
                Modifier.fillMaxWidth().semantics { contentDescription = label },
                PlaylyTheme.typography.body.copy(color = colors.textPrimary),
            ) { focused = it }
        }
        if (onClear != null && !isEmpty) {
            PlaylyIconButton(
                R.drawable.ic_close,
                stringResource(R.string.action_clear),
                onClear,
                tint = colors.textSecondary,
                size = 32.dp,
                iconSize = 20.dp,
            )
        }
    }
}
