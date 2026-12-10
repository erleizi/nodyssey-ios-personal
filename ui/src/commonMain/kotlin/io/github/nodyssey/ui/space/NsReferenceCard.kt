package io.github.nodyssey.ui.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.score.NsAgeSource
import io.github.nodyssey.data.score.NsBand
import io.github.nodyssey.data.score.NsField
import io.github.nodyssey.data.score.NsProblem
import io.github.nodyssey.data.score.NsReferenceScore
import io.github.nodyssey.data.score.NsScoreModel
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.ns_anomaly
import io.github.nodyssey.ui.resources.ns_band
import io.github.nodyssey.ui.resources.ns_band_0
import io.github.nodyssey.ui.resources.ns_band_15
import io.github.nodyssey.ui.resources.ns_band_30
import io.github.nodyssey.ui.resources.ns_band_45
import io.github.nodyssey.ui.resources.ns_band_60
import io.github.nodyssey.ui.resources.ns_band_75
import io.github.nodyssey.ui.resources.ns_band_90
import io.github.nodyssey.ui.resources.ns_basis
import io.github.nodyssey.ui.resources.ns_c_parts
import io.github.nodyssey.ui.resources.ns_collapse
import io.github.nodyssey.ui.resources.ns_combo_warning
import io.github.nodyssey.ui.resources.ns_comments
import io.github.nodyssey.ui.resources.ns_date_bad
import io.github.nodyssey.ui.resources.ns_days
import io.github.nodyssey.ui.resources.ns_disclaimer
import io.github.nodyssey.ui.resources.ns_elapsed
import io.github.nodyssey.ui.resources.ns_fallback
import io.github.nodyssey.ui.resources.ns_invalid
import io.github.nodyssey.ui.resources.ns_legs
import io.github.nodyssey.ui.resources.ns_legs_warning
import io.github.nodyssey.ui.resources.ns_level
import io.github.nodyssey.ui.resources.ns_low_warning
import io.github.nodyssey.ui.resources.ns_missing
import io.github.nodyssey.ui.resources.ns_no_score
import io.github.nodyssey.ui.resources.ns_origin
import io.github.nodyssey.ui.resources.ns_posts
import io.github.nodyssey.ui.resources.ns_r_parts
import io.github.nodyssey.ui.resources.ns_r_rate
import io.github.nodyssey.ui.resources.ns_s_parts
import io.github.nodyssey.ui.resources.ns_source_action
import io.github.nodyssey.ui.resources.ns_stability
import io.github.nodyssey.ui.resources.ns_stars
import io.github.nodyssey.ui.resources.ns_summary
import io.github.nodyssey.ui.resources.ns_why
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToLong

/** Same raw-input diagnostics and same explanation on a space and on a floor author's card. */
@Composable
internal fun NsReferenceCard(reference: NsReferenceScore, onRetry: () -> Unit) {
    var expanded by remember(reference) { mutableStateOf(false) }
    val score = reference as? NsReferenceScore.Calculated
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (score == null) stringResource(Res.string.ns_no_score) else stringResource(Res.string.ns_summary, score.s),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (score != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.ns_stability, score.c), Modifier.weight(1f))
                    Text(stringResource(Res.string.ns_anomaly, nsNumber(score.r)), Modifier.weight(1f))
                }
            } else {
                reference.readings.problems.forEach { (field, problem) ->
                    val label = stringResource(field.label())
                    Text(stringResource(if (problem == NsProblem.MISSING) Res.string.ns_missing else Res.string.ns_invalid, label))
                }
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
            }
            if (reference.readings.invalidCreatedAt) Text(stringResource(Res.string.ns_date_bad))
            Text(stringResource(Res.string.ns_disclaimer), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    when {
                        expanded -> stringResource(Res.string.ns_collapse)
                        score != null -> stringResource(Res.string.ns_why, score.s)
                        else -> stringResource(Res.string.ns_source_action)
                    },
                )
            }
            if (expanded) {
                Text(stringResource(Res.string.ns_origin, NsScoreModel.VERSION), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(Res.string.ns_basis))
                NsField.entries.forEach { field ->
                    reference.readings.values[field]?.let { value ->
                        val source = when {
                            field != NsField.DAYS -> field.apiKey
                            reference.readings.ageSource == NsAgeSource.CREATED_AT -> stringResource(Res.string.ns_elapsed)
                            else -> stringResource(Res.string.ns_fallback)
                        }
                        Text("${stringResource(field.label())}: ${nsNumber(value, raw = true)} · $source")
                    }
                }
                if (score != null) NsCalculationDetails(score)
            }
        }
    }
}

@Composable
private fun NsCalculationDetails(score: NsReferenceScore.Calculated) {
    val p = score.stability
    Text(stringResource(Res.string.ns_c_parts, p.age, p.level, p.stars, p.history, p.tenure))
    for (rate in score.rates) {
        Text(stringResource(Res.string.ns_r_rate, stringResource(rate.field.label()), nsNumber(rate.value), nsNumber(rate.lower, 4), nsNumber(rate.upper, 4), rate.points.toString()))
    }
    Text(stringResource(Res.string.ns_r_parts, nsNumber(score.k), score.combo, score.newCombo))
    Text(stringResource(Res.string.ns_s_parts, score.c, nsNumber(score.r), score.s))
    val bandLabel = when (score.band) {
        NsBand.VERY_HIGH -> Res.string.ns_band_0
        NsBand.HIGH -> Res.string.ns_band_15
        NsBand.MODERATE -> Res.string.ns_band_30
        NsBand.MILD -> Res.string.ns_band_45
        NsBand.LOW -> Res.string.ns_band_60
        NsBand.VERY_LOW -> Res.string.ns_band_75
        NsBand.NEAR_ZERO -> Res.string.ns_band_90
    }
    val max = NsBand.entries.getOrNull(score.band.ordinal + 1)?.let { it.minimum - 1 } ?: 100
    Text(stringResource(Res.string.ns_band, stringResource(bandLabel), score.band.minimum, max))
    if (score.rates.any { it.points > 0 && it.value < it.lower }) Text(stringResource(Res.string.ns_low_warning))
    if (score.rates.any { it.field == NsField.LEGS && it.value > 50 }) Text(stringResource(Res.string.ns_legs_warning))
    if (score.combo > 0) Text(stringResource(Res.string.ns_combo_warning))
}

private fun NsField.label() = when (this) {
    NsField.DAYS -> Res.string.ns_days
    NsField.LEVEL -> Res.string.ns_level
    NsField.LEGS -> Res.string.ns_legs
    NsField.STARS -> Res.string.ns_stars
    NsField.POSTS -> Res.string.ns_posts
    NsField.COMMENTS -> Res.string.ns_comments
}

/** Presentation only: rounding here must never feed back into a model boundary. */
internal fun nsNumber(value: Double, decimals: Int = 2, raw: Boolean = false): String {
    if (value.toLong().toDouble() == value) return value.toLong().toString()
    if (raw || abs(value) > 1e12) return value.toString()
    val scale = if (decimals == 4) 10_000L else 100L
    val fixed = (abs(value) * scale).roundToLong()
    val fraction = (fixed % scale).toString().padStart(decimals, '0').trimEnd('0')
    return (if (value < 0 && fixed != 0L) "-" else "") + (fixed / scale) + (if (fraction.isEmpty()) "" else ".$fraction")
}
