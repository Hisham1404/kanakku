package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

private val TrackShape = RoundedCornerShape(3.dp)
private val StepShape = RoundedCornerShape(2.dp)

/**
 * A progress bar (design kit 6.19): a 6 dp track in the line colour with an ink fill, both with
 * radius 3. Onboarding 2 uses it while the first scan reads the inbox.
 *
 * @param progress how far along, from 0 to 1.
 * @param label what is progressing, for screen readers: "Messages read".
 * @param valueText the progress in words: "3,486 of 5,812 messages".
 */
@Composable
fun KanakkuProgressBar(
    progress: Float,
    label: String,
    modifier: Modifier = Modifier,
    valueText: String? = null,
) {
    val colors = KanakkuTheme.colors
    val fraction = progress.coerceIn(0f, 1f)
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(TrackShape)
            .background(colors.line)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (valueText != null) stateDescription = valueText
            },
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(TrackShape)
                .background(colors.ink),
        )
    }
}

/**
 * Where an onboarding step is (design kit 6.19): "1 of 4" in caption, then four 24 x 4 dp bars,
 * 4 dp apart. Bars up to the current step are ink; later ones are in the line colour.
 *
 * @param step the current step, from 1 to [total].
 */
@Composable
fun StepIndicator(
    step: Int,
    modifier: Modifier = Modifier,
    total: Int = 4,
) {
    val colors = KanakkuTheme.colors
    val spoken = stringResource(R.string.cd_step, step, total)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.step_count, step, total),
            style = KanakkuType.caption,
            color = colors.ink2,
            modifier = Modifier.padding(end = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (bar in 1..total) {
                Box(
                    Modifier
                        .size(width = 24.dp, height = 4.dp)
                        .clip(StepShape)
                        .background(if (bar <= step) colors.ink else colors.line),
                )
            }
        }
    }
}

/** The "Kanakku" wordmark, 20/28 bold, on onboarding and the lock screen. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.app_name),
        style = KanakkuType.wordmark,
        color = KanakkuTheme.colors.ink,
        modifier = modifier,
    )
}

/**
 * The top row of an onboarding step: the wordmark at the gutter and the [StepIndicator] on the
 * right, in a 48 dp row 8 dp under the status bar (design kit 6.19).
 */
@Composable
fun OnboardingTopRow(
    step: Int,
    modifier: Modifier = Modifier,
    total: Int = 4,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 8.dp, end = 20.dp)
            .height(KanakkuSizes.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Wordmark()
        StepIndicator(step = step, total = total)
    }
}

@KanakkuPreviews
@Composable
private fun ProgressPreview() {
    PreviewSurface {
        Column {
            OnboardingTopRow(step = 2)
            KanakkuProgressBar(
                progress = 0.6f,
                label = "Messages read",
                valueText = "3,486 of 5,812 messages",
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 20.dp),
            )
        }
    }
}
