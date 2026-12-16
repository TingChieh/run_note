package com.tingchieh.runnote.ui.strength

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/** Hold before a touch drag takes over from page scrolling, the same as the Web `scrub.ts`. */
internal const val SCRUB_HOLD_MS = 200L

/**
 * One number of a set: tap to type with the number keyboard, or press and hold ~200ms then drag up or
 * down to step it (2.5 kg, 1 rep, 5 s) while the neighbouring values float above and below in a Loupe.
 * A move within the hold is left to the page so normal vertical swipes still scroll. TalkBack gets
 * "增加 / 减少" actions for the same steps.
 *
 * [preview] returns the text [steps] away from the current value, for the stack shown while dragging.
 */
@Composable
internal fun ScrubNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    onStep: (Int) -> Unit,
    preview: (Int) -> String,
    spokenLabel: String,
    stepLabel: String,
    keyboardType: KeyboardType,
    muted: Boolean,
    error: String?,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    val view = LocalView.current
    val reduceMotion = RunNoteTheme.reduceMotion
    val latestStep by rememberUpdatedState(onStep)
    var focused by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    val stepPx = with(LocalDensity.current) { spacing.space4.toPx() }
    val borderColor = when {
        error != null -> scheme.error
        focused || scrubbing -> scheme.primary
        else -> scheme.outlineVariant
    }
    val textColor = if (muted) scheme.onSurfaceVariant else scheme.onSurface

    Box(
        modifier = modifier
            .widthIn(min = RunNoteTheme.dimens.touchMin)
            .heightIn(min = RunNoteTheme.dimens.touchMin)
            .border(
                BorderStroke(if (focused || scrubbing || error != null) RunNoteTheme.borders.rule else RunNoteTheme.borders.hairline, borderColor),
                RunNoteTheme.androidShapes.medium,
            )
            .pointerInput(stepPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    // Within the hold: lifting is a tap (the field focuses), moving is a scroll; neither is ours.
                    val interrupted = withTimeoutOrNull(SCRUB_HOLD_MS) {
                        var travelled = 0f
                        var ended = false
                        while (!ended) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                ended = true
                            } else {
                                travelled += abs(change.positionChange().y) + abs(change.positionChange().x)
                                ended = travelled > slop
                            }
                        }
                        true
                    }
                    if (interrupted != null) return@awaitEachGesture
                    scrubbing = true
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    var dy = 0f
                    var applied = 0
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            dy += change.positionChange().y
                            change.consume()
                            // Up is more: dragging the thumb up raises the number.
                            val target = (-dy / stepPx).roundToInt()
                            if (target != applied) {
                                latestStep(target - applied)
                                applied = target
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                    } finally {
                        scrubbing = false
                    }
                }
            }
            .semantics {
                contentDescription = spokenLabel
                if (error != null) error(error)
                customActions = listOf(
                    CustomAccessibilityAction("增加 $stepLabel") { latestStep(1); true },
                    CustomAccessibilityAction("减少 $stepLabel") { latestStep(-1); true },
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = RunNoteTheme.androidTypography.metricSmall.copy(color = textColor, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next, autoCorrectEnabled = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.space2, vertical = spacing.space3)
                .onFocusChanged { focused = it.isFocused }
                .testTag("${testTag}_input"),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) {
                        Text(
                            text = "—",
                            style = RunNoteTheme.androidTypography.metricSmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    inner()
                }
            },
        )
        if (scrubbing && !reduceMotion) {
            ScrubStack(preview = preview)
        }
    }
}

/** The value being dragged with its neighbours above (more) and below (less), floating over the row. */
@Composable
private fun ScrubStack(preview: (Int) -> String) {
    Popup(
        alignment = Alignment.Center,
        properties = PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        RunNoteGlassSurface(
            recipe = GlassRecipe.Loupe,
            shape = RunNoteTheme.androidShapes.large,
            shadowElevation = RunNoteTheme.androidElevation.level2,
            cornerRadiusHint = RunNoteTheme.androidSpacing.space4,
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                modifier = Modifier
                    .padding(horizontal = RunNoteTheme.androidSpacing.space4, vertical = RunNoteTheme.androidSpacing.space2)
                    .testTag("strength_scrub_stack"),
            ) {
                val faint = MaterialTheme.colorScheme.onSurfaceVariant
                Text(preview(1), style = RunNoteTheme.androidTypography.metricSmall, color = faint)
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RunNoteTheme.androidShapes.medium) {
                    Text(
                        preview(0),
                        style = RunNoteTheme.androidTypography.metricMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = RunNoteTheme.androidSpacing.space3),
                    )
                }
                Text(preview(-1), style = RunNoteTheme.androidTypography.metricSmall, color = faint)
            }
        }
    }
}
