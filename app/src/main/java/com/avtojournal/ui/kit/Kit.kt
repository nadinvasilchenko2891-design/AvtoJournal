package com.avtojournal.ui.kit

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Свои кнопки и поля («Чистый и светлый», холст V29–V30). Названия и параметры — как у Material,
 * поэтому на экранах меняется только import: com.avtojournal.ui.kit.Button вместо androidx.compose.material3.Button.
 * Новые экраны — тоже отсюда, чтобы всё приложение выглядело одинаково.
 */

private val ButtonShape = RoundedCornerShape(16.dp)
private val ButtonPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)

@Composable
fun isDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Кнопка чуть «проседает» под пальцем. Нажатие и отпускание проигрываются по очереди,
 * поэтому движение видно даже при быстром касании.
 */
@Composable
fun Modifier.pressScale(source: InteractionSource, to: Float = 0.96f): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source) {
        source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> scale.animateTo(to, tween(70))
                is PressInteraction.Release, is PressInteraction.Cancel ->
                    scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
            }
        }
    }
    return this.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** Мягкая цветная тень под синей кнопкой. В тёмной теме тени не видны — не рисуем. */
@Composable
fun Modifier.glow(shape: Shape, color: Color, elevation: Dp = 8.dp): Modifier =
    if (isDark()) this else this.shadow(elevation, shape, clip = false, ambientColor = color, spotColor = color)

/** Мягкая тень карточки (для готовых Card; остальным — softCard). В тёмной теме теней нет. */
@Composable
fun Modifier.cardShadow(radius: Dp = 18.dp): Modifier {
    if (isDark()) return this
    val tint = Color(0xFF1D345A).copy(alpha = 0.35f)
    return this.shadow(5.dp, RoundedCornerShape(radius), clip = false, ambientColor = tint, spotColor = tint)
}

/** Белая карточка с мягкой тенью. */
@Composable
fun Modifier.softCard(radius: Dp = 18.dp, color: Color = MaterialTheme.colorScheme.surfaceContainer): Modifier {
    return cardShadow(radius).clip(RoundedCornerShape(radius)).background(color)
}

/** Короткая вибрация «записано». Разрешение не нужно; если вибрация отклика выключена в телефоне — её не будет. */
@Composable
fun rememberSavedBuzz(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
            )
            Unit
        }
    }
}

/** Главное действие: синяя, с тенью. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    // свои цвета (белая «Обновить», красная «Позвонить») — без синей тени
    val glow = if (enabled && colors == null) Modifier.glow(shape, scheme.primary) else Modifier
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = modifier.pressScale(source).then(glow).heightIn(min = 48.dp),
        enabled = enabled, shape = shape,
        colors = colors ?: ButtonDefaults.buttonColors(
            disabledContainerColor = scheme.surfaceVariant, disabledContentColor = scheme.onSurfaceVariant,
        ),
        contentPadding = contentPadding, interactionSource = source, content = content,
    )
}

/** Второе действие: светло-синяя заливка вместо серой рамки. */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    colors: ButtonColors? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = modifier.pressScale(source).heightIn(min = 48.dp),
        enabled = enabled, shape = shape,
        colors = colors ?: ButtonDefaults.outlinedButtonColors(
            containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer,
            disabledContainerColor = scheme.surfaceVariant, disabledContentColor = scheme.onSurfaceVariant,
        ),
        border = border, contentPadding = contentPadding, interactionSource = source, content = content,
    )
}

@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    contentPadding: PaddingValues = ButtonPadding,
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(onClick, modifier, enabled, shape, contentPadding = contentPadding, content = content)

/** Тихое действие: только текст. */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.TextButton(
        onClick = onClick, modifier = modifier.pressScale(source), enabled = enabled, shape = shape,
        colors = colors, contentPadding = contentPadding, interactionSource = source, content = content,
    )
}

/** Выбор из нескольких: выбранный — сплошной синий. */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    colors: SelectableChipColors? = null,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.FilterChip(
        selected = selected, onClick = onClick, label = label,
        modifier = modifier.pressScale(source), enabled = enabled,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        shape = RoundedCornerShape(12.dp),
        colors = colors ?: FilterChipDefaults.filterChipColors(
            containerColor = scheme.surfaceContainer,
            selectedContainerColor = scheme.primary, selectedLabelColor = scheme.onPrimary,
            selectedLeadingIconColor = scheme.onPrimary, selectedTrailingIconColor = scheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(enabled, selected, borderColor = fieldLine(), borderWidth = 1.5.dp),
        interactionSource = source,
    )
}

/** Рамка полей и невыбранных кнопок. */
@Composable
private fun fieldLine(): Color = if (isDark()) Color(0xFF41526D) else Color(0xFFBFCCE0)

/** Фон поля, которое приложение заполнило само (по фото или голосом). */
@Composable
fun filledByAppColor(): Color = if (isDark()) Color(0xFF3A3214) else Color(0xFFFFF6D6)

@Composable
fun filledByAppColors(): TextFieldColors {
    val c = filledByAppColor()
    return OutlinedTextFieldDefaults.colors(unfocusedContainerColor = c, focusedContainerColor = c)
}

/** Поле ввода: белая плашка с рамкой, название — внутри сверху, введённое — крупнее и плотнее. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val fill = colors.unfocusedContainerColor.takeIf { it.alpha > 0f } ?: scheme.surfaceContainer
    val line = when {
        isError -> scheme.error
        focused -> scheme.primary
        else -> fieldLine()
    }
    val style: TextStyle = LocalTextStyle.current.merge(
        TextStyle(color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant, fontWeight = if (singleLine) FontWeight.SemiBold else FontWeight.Normal)
    )
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier
            .semantics { if (isError) error("Проверьте значение") }
            // отступ сверху — как у прежних полей, чтобы расстояния на экранах не изменились
            .padding(top = if (label != null) 8.dp else 0.dp)
            .defaultMinSize(minWidth = OutlinedTextFieldDefaults.MinWidth, minHeight = OutlinedTextFieldDefaults.MinHeight),
        enabled = enabled, readOnly = readOnly, textStyle = style,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        visualTransformation = visualTransformation, interactionSource = source,
        cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
        decorationBox = { inner ->
            TextFieldDefaults.DecorationBox(
                value = value, innerTextField = inner, enabled = enabled, singleLine = singleLine,
                visualTransformation = visualTransformation, interactionSource = source, isError = isError,
                label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
                prefix = prefix, suffix = suffix, supportingText = supportingText, colors = colors,
                container = {
                    Box(Modifier.background(fill, shape).border(if (focused || isError) 2.dp else 1.5.dp, line, shape))
                },
            )
        },
    )
}
