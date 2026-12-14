package app.dalbit.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.playback.SortDirection
import app.dalbit.player.ui.theme.DalbitTheme

private val SortTrackShape = RoundedCornerShape(8.dp)
private val SortActiveShape = RoundedCornerShape(6.dp)

/**
 * [SegmentedChoice] with a direction arrow: the selected segment shows which way the list reads,
 * and tapping it again flips the direction.
 */
@Composable
fun <T> SortSegmentedChoice(
    options: List<T>,
    selected: T,
    direction: SortDirection,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val backdrop = LocalLibraryBackdrop.current
    val ascending = direction == SortDirection.Ascending
    if (options.size == 1) {
        SortToggleChip(
            label = label(options.first()),
            ascending = ascending,
            onToggle = { onSelect(options.first()) },
            modifier = modifier,
        )
        return
    }
    Box(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(vertical = 7.dp)
                .liquidGlass(
                    backdrop = backdrop,
                    shape = SortTrackShape,
                    tint = DalbitTheme.colors.segmentedTrack.copy(alpha = if (backdrop != null) 0.78f else 1f),
                    blurRadius = 16.dp,
                    refractionHeight = 6.dp,
                    refractionAmount = 12.dp,
                    subtleHighlight = false,
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(SortActiveShape)
                        .dalbitFocusRing(SortActiveShape)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(option) })
                        .semantics {
                            if (isSelected) {
                                stateDescription = if (ascending) {
                                    "오름차순, 다시 누르면 내림차순"
                                } else {
                                    "내림차순, 다시 누르면 오름차순"
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .heightIn(min = 28.dp)
                            .clip(SortActiveShape)
                            .then(
                                if (isSelected) Modifier.background(segmentSelectedFill())
                                else Modifier,
                            )
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        ) {
                            Text(
                                label(option),
                                color = if (isSelected) segmentSelectedContent() else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = if (isSelected) 0.dp else 8.dp),
                            )
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_upward),
                                    contentDescription = null,
                                    tint = segmentSelectedContent(),
                                    modifier = Modifier.size(14.dp).rotate(if (ascending) 0f else 180f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A sort control with a single option: a content-width chip on the segmented track that shows the
 * current direction and flips it when tapped, instead of a half-empty two-segment track.
 */
@Composable
private fun SortToggleChip(
    label: String,
    ascending: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backdrop = LocalLibraryBackdrop.current
    Box(
        modifier = modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(SortActiveShape)
                .dalbitFocusRing(SortActiveShape)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics {
                    stateDescription = if (ascending) {
                        "오름차순, 다시 누르면 내림차순"
                    } else {
                        "내림차순, 다시 누르면 오름차순"
                    }
                }
                .liquidGlass(
                    backdrop = backdrop,
                    shape = SortActiveShape,
                    tint = DalbitTheme.colors.segmentedTrack.copy(alpha = if (backdrop != null) 0.78f else 1f),
                    blurRadius = 16.dp,
                    refractionHeight = 6.dp,
                    refractionAmount = 12.dp,
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            Text(
                label,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_upward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp).rotate(if (ascending) 0f else 180f),
            )
        }
    }
}
