package app.dalbit.player.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.ui.theme.DalbitTheme

/*
 * The only button, selection and row grammar the app uses (see docs/superpowers/plans/
 * 2026-12-09-redesign-iina-dark-material.md §3): light pill (primary), translucent pill (secondary),
 * text button, bare icon button; one segmented control; grouped rows with dividers.
 */

private val PillShape = RoundedCornerShape(percent = 50)

@Composable
private fun Pill(
    text: String,
    onClick: () -> Unit,
    background: Color,
    content: Color,
    modifier: Modifier,
    @DrawableRes leadingIcon: Int?,
    enabled: Boolean,
    border: Color? = null,
) {
    Row(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(PillShape)
            .background(if (enabled) background else background.copy(alpha = background.alpha * 0.4f))
            .then(if (border != null) Modifier.border(1.dp, border, PillShape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val tint = if (enabled) content else content.copy(alpha = 0.5f)
        if (leadingIcon != null) {
            Icon(painterResource(leadingIcon), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** The one primary action on a surface: light gray pill (pure white glares in a dark room). */
@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
) = Pill(
    text, onClick, MaterialTheme.colorScheme.inverseSurface, MaterialTheme.colorScheme.inverseOnSurface,
    modifier, leadingIcon, enabled,
)

/** Secondary action: translucent white pill, readable over both the background and a video frame. */
@Composable
fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
) = Pill(text, onClick, DalbitTheme.colors.glassFill, DalbitTheme.colors.onGlassPrimary, modifier, leadingIcon, enabled)

/** Destructive confirmation (delete); only inside a confirmation dialog. */
@Composable
fun DangerPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Pill(text, onClick, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, modifier, null, enabled)

/**
 * The opening skip offer, after the streaming players (Netflix, Laftel): a squared box at the
 * screen's lower right, dark translucent fill with a light 1dp edge and white text. Pressing it
 * fills it white, the same inversion a focused TV button gets.
 */
@Composable
fun SkipButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(shape)
            .background(if (pressed) DalbitTheme.colors.onGlassPrimary else DalbitTheme.colors.glassChip)
            .border(1.dp, DalbitTheme.colors.onGlassSecondary, shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (pressed) DalbitTheme.colors.glassDrawer else DalbitTheme.colors.onGlassPrimary,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

/** Floating button over video (unlock): dark capsule with a bright edge. */
@Composable
fun OverlayPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIcon: Int? = null,
    @DrawableRes leadingIcon: Int? = null,
) {
    Row(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(PillShape)
            .background(DalbitTheme.colors.glassChip)
            .border(1.dp, DalbitTheme.colors.glassBorderStrong, PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val tint = DalbitTheme.colors.onGlassPrimary
        if (leadingIcon != null) Icon(painterResource(leadingIcon), null, tint = tint, modifier = Modifier.size(18.dp))
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (trailingIcon != null) Icon(painterResource(trailingIcon), null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** Bare 48dp icon button; [contentDescription] is required because the icon carries no text. */
@Composable
fun DalbitIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Int = 24,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(iconSize.dp),
        )
    }
}

/** The one selection control: neutral track, the chosen segment filled with the moonlight accent. */
@Composable
fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 48 dp outer track with a 3 dp inset leaves the 42 dp item DESIGN.md specifies.
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(3.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(option) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    // Tabular figures keep a 5-slot speed row from reflowing as digits change.
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

/** Small section heading above a group or list. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

/**
 * Rounded group of rows (IINA/macOS settings grouping). Put [GroupRow]s inside and separate them
 * with [GroupDivider]; no per-row borders.
 */
@Composable
fun GroupedSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    shape: Shape = RoundedCornerShape(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        if (title != null) SectionHeader(title)
        Column(Modifier.fillMaxWidth().clip(shape).background(container), content = content)
        if (footer != null) {
            Text(
                footer,
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
    }
}

@Composable
fun GroupDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier.padding(start = 16.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * One row of a [GroupedSection]: label (and optional supporting line) on the left; on the right a
 * value, an accent check when [selected], or a custom [trailing] control. The whole row is the
 * touch target when [onClick] is set — no chevrons. Pass [selected] only for choice rows; action
 * rows leave it null so TalkBack does not announce a selection state.
 */
@Composable
fun GroupRow(
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    value: String? = null,
    selected: Boolean? = null,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                when {
                    onClick == null -> Modifier
                    selected != null -> Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                    else -> Modifier.clickable(role = Role.Button, onClick = onClick)
                }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = labelColor, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (supporting != null) {
                Text(
                    supporting,
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        if (selected == true) {
            Spacer(Modifier.width(12.dp))
            Icon(
                painterResource(R.drawable.ic_check),
                // A selectable row already announces its state.
                contentDescription = if (onClick != null) null else "선택됨",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * A [GroupRow] whose whole row is one switch target: the row carries the [Role.Switch] toggle
 * semantics and the [Switch] itself is inert, so TalkBack sees a single control. Colors match the
 * playback drawer's switch.
 */
@Composable
fun GroupSwitchRow(
    label: String,
    supporting: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    GroupRow(
        label = label,
        supporting = supporting,
        labelColor = if (enabled) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        },
    )
}

/** −  value  + stepper with 36dp round buttons inside 48dp touch targets. */
@Composable
fun RoundStepper(
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    decreaseLabel: String,
    increaseLabel: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", decreaseLabel, onDecrease)
        Text(
            value,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 4.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepButton("+", increaseLabel, onIncrease)
    }
}

@Composable
private fun StepButton(sign: String, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(DalbitTheme.colors.glassFill),
            contentAlignment = Alignment.Center,
        ) {
            // A drawn bar, not a glyph, so − and + share one weight.
            Box(Modifier.width(12.dp).height(1.6.dp).background(MaterialTheme.colorScheme.onSurface))
            if (sign == "+") Box(Modifier.width(1.6.dp).height(12.dp).background(MaterialTheme.colorScheme.onSurface))
        }
    }
}

/** Left-aligned empty or error state: title, one sentence, actions. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (detail != null) Text(detail, color = DalbitTheme.colors.textTertiary, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
    }
}

/** 1px separator between rows of a library list. */
@Composable
fun ListDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = DalbitTheme.colors.listDivider)
}
