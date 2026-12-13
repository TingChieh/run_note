package com.tingchieh.runnote.ui.medications

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.Symptom

/** One side-effect name, in the error tone with a border so it does not depend on colour alone. */
@Composable
private fun EffectTag(text: String, modifier: Modifier = Modifier) {
    val fixed = RunNoteTheme.fixed
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = fixed.onErrorContainer,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .border(RunNoteTheme.borders.hairline, fixed.errorBorder, RunNoteTheme.androidShapes.full)
            .background(fixed.errorContainer, RunNoteTheme.androidShapes.full)
            .padding(horizontal = RunNoteTheme.androidSpacing.space2),
    )
}

/**
 * The side effects of one dose on a single line: tags that fit are shown whole, the rest are
 * counted in a "+N" tag (a lone tag too long for the line is shortened inside its own tag, as on
 * the Web). Widths are worked out from the text first, so only the tags actually shown (and one
 * counter) are composed and reach the accessibility tree. [onHidden] reports how many are counted.
 */
@Composable
private fun OneLineEffectTags(names: List<String>, onHidden: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(MaterialTheme.typography.bodySmall)
    val gapDp = RunNoteTheme.androidSpacing.space1
    val padDp = RunNoteTheme.androidSpacing.space2
    SubcomposeLayout(modifier = modifier.testTag("medications_dose_effects_line")) { constraints ->
        val gap = gapDp.roundToPx()
        val max = constraints.maxWidth
        // One pixel of slack per tag so rounding never pushes the last one past the edge.
        fun estimate(text: String): Int = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width + 2 * padDp.roundToPx() + 1
        val widths = names.map(::estimate)
        fun widthOf(shown: Int): Int {
            val tagsWidth = widths.take(shown).sum() + gap * (shown - 1).coerceAtLeast(0)
            return if (shown < names.size) tagsWidth + gap + estimate("+${names.size - shown}") else tagsWidth
        }
        val shown = (names.size downTo 1).firstOrNull { widthOf(it) <= max } ?: 1
        val hidden = names.size - shown
        val counter = if (hidden > 0) {
            subcompose("more") { EffectTag("+$hidden", Modifier.testTag("medications_dose_effect_more")) }.single().measure(Constraints(maxWidth = max))
        } else {
            null
        }
        // A lone tag that does not fit whole is shortened to the room left beside the counter.
        val room = (max - (counter?.let { it.width + gap } ?: 0)).coerceAtLeast(0)
        val placed = (0 until shown).map { index ->
            val limit = if (shown == 1) room else max
            subcompose("tag$index") { EffectTag(names[index], Modifier.testTag("medications_dose_effect_tag")) }
                .single()
                .measure(Constraints(maxWidth = limit))
        }
        onHidden(hidden)
        val items = placed + listOfNotNull(counter)
        val height = items.maxOf { it.height }
        val width = (items.sumOf { it.width } + gap * (items.size - 1)).coerceIn(constraints.minWidth, max)
        layout(width, height) {
            var x = 0
            items.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + gap
            }
        }
    }
}

/**
 * A dose's side effects under the dose line. When some are counted in "+N", tapping the line shows
 * them all (and tapping again folds them); the full names are always in the spoken description.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DoseEffectTags(doseId: String, names: List<String>, enabled: Boolean) {
    if (names.isEmpty()) return
    var expanded by rememberSaveable(doseId) { mutableStateOf(false) }
    var hidden by remember(doseId, names) { mutableIntStateOf(0) }
    val spoken = "副作用：${names.joinToString("、")}"
    val toggles = expanded || hidden > 0
    val modifier = Modifier
        .fillMaxWidth()
        .testTag("medications_dose_effects")
        .then(
            if (toggles) {
                Modifier
                    .heightIn(min = RunNoteTheme.touchTargets.minAndroid)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = if (expanded) "收起副作用" else "展开全部副作用",
                    ) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = spoken }
            } else {
                Modifier
            },
        )
    Column(modifier = modifier, verticalArrangement = Arrangement.Center) {
        if (expanded) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                names.forEach { EffectTag(it, Modifier.testTag("medications_dose_effect_tag")) }
                EffectTag("收起", Modifier.testTag("medications_dose_effect_fold"))
            }
        } else {
            OneLineEffectTags(names, onHidden = { if (hidden != it) hidden = it })
        }
    }
}

/**
 * Side effects of old data that are tied to no dose of this day. They can only be removed here;
 * new ones are always written with a dose.
 */
@Composable
internal fun LooseSymptoms(rows: List<Symptom>, busy: Boolean, onDelete: (String) -> Unit) {
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth().testTag("medications_loose_symptoms"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Text(
            text = "没有关联到某次服药的副作用",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().testTag("medications_loose_symptom"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                Text(
                    text = row.symptom,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_delete,
                    contentDescription = "删除副作用记录 ${row.symptom}",
                    onClick = { onDelete(row.id) },
                    enabled = !busy,
                    tint = RunNoteTheme.fixed.error,
                    modifier = Modifier.testTag("medications_loose_symptom_delete"),
                )
            }
        }
    }
}
