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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.ui.theme.DalbitTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/*
 * Shared button, selection, and grouped-row primitives aligned with DESIGN.md: filled primary pill,
 * translucent secondary pill, text button, bare icon button, Liquid Glass segmented choice, and
 * 1 px-divided grouped sections.
 */

private val ButtonShape = RoundedCornerShape(10.dp)
private val SegmentedTrackShape = RoundedCornerShape(8.dp)
private val SegmentedActiveShape = RoundedCornerShape(6.dp)

/** Draws a high-contrast focus ring for keyboard and D-pad navigation. */
fun Modifier.dalbitFocusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ringColor = MaterialTheme.colorScheme.primary
    onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, ringColor, shape) else Modifier)
}

/** Ambient artwork backdrop captured by LibraryScreen for real-time Liquid Glass surfaces. */
val LocalLibraryBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Applies Kyant0 AndroidLiquidGlass (`drawBackdrop` + vibrancy/blur/lens) when [backdrop] is
 * provided, falling back to a flat translucent surface when unavailable (tests/video overlay).
 */
fun Modifier.liquidGlass(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    blurRadius: Dp = 20.dp,
    refractionHeight: Dp = 8.dp,
    refractionAmount: Dp = 16.dp,
    subtleHighlight: Boolean = false,
): Modifier {
    if (backdrop == null) {
        return clip(shape).background(tint)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blurRadius.toPx())
            if (refractionHeight > 0.dp && refractionAmount > 0.dp) {
                lens(refractionHeight.toPx(), refractionAmount.toPx())
            }
        },
        highlight = if (subtleHighlight) {
            { Highlight.Ambient.copy(alpha = 0.20f, width = 0.5.dp) }
        } else {
            null
        },
        shadow = null,
        onDrawSurface = { drawRect(tint) },
    )
}

@Composable
private fun Pill(
    text: String,
    onClick: () -> Unit,
    background: Color,
    content: Color,
    modifier: Modifier,
    @DrawableRes leadingIcon: Int?,
    enabled: Boolean,
) {
    Box(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(ButtonShape)
            .dalbitFocusRing(ButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(ButtonShape)
                .background(if (enabled) background else background.copy(alpha = background.alpha * 0.4f))
                .padding(horizontal = 18.dp, vertical = 8.dp),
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
}

/** The one primary action on a surface: Phase Indigo fill, never a glaring white pill. */
@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
) = Pill(
    text, onClick, DalbitTheme.colors.primaryAction, DalbitTheme.colors.onPrimaryAction,
    modifier, leadingIcon, enabled,
)

/** Secondary action: translucent darkroom button, readable over background or video. */
@Composable
fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
) = Pill(
    text, onClick, DalbitTheme.colors.glassFill, MaterialTheme.colorScheme.onSurface,
    modifier, leadingIcon, enabled,
)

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
            .dalbitFocusRing(shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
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

/** Floating button over video (unlock): dark button with a crisp 1dp border. */
@Composable
fun OverlayPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIcon: Int? = null,
    @DrawableRes leadingIcon: Int? = null,
) {
    Box(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(ButtonShape)
            .dalbitFocusRing(ButtonShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(ButtonShape)
                .background(DalbitTheme.colors.glassChip)
                .border(1.dp, DalbitTheme.colors.glassBorderStrong, ButtonShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tint = DalbitTheme.colors.onGlassPrimary
            if (leadingIcon != null) Icon(painterResource(leadingIcon), null, tint = tint, modifier = Modifier.size(18.dp))
            Text(text, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (trailingIcon != null) Icon(painterResource(trailingIcon), null, tint = tint, modifier = Modifier.size(18.dp))
        }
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
            .dalbitFocusRing(CircleShape)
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

/** Fill of the selected segment chip: indigo container in dark, plain white chip in light. */
@Composable
internal fun segmentSelectedFill(): Color =
    if (DalbitTheme.colors.isDark) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainer

/** Label/icon color on a selected segment chip. */
@Composable
internal fun segmentSelectedContent(): Color =
    if (DalbitTheme.colors.isDark) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.primary

/** The one selection control: font-scale-safe track inside a 48 dp touch target, refracting ambient glass when present. */
@Composable
fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backdrop = LocalLibraryBackdrop.current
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
                    shape = SegmentedTrackShape,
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
                        .clip(SegmentedActiveShape)
                        .dalbitFocusRing(SegmentedActiveShape)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(option) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .heightIn(min = 28.dp)
                            .clip(SegmentedActiveShape)
                            .then(
                                if (isSelected) Modifier.background(segmentSelectedFill())
                                else Modifier,
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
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
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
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
    shape: Shape = RoundedCornerShape(10.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        if (title != null) SectionHeader(title)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(container),
            content = content,
        )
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
 * touch target when [onClick] is set. Pass [selected] only for choice rows; action rows leave it
 * null so TalkBack does not announce a selection state. Set [showChevron] for rows that push a
 * screen or leave the app, so they read as navigation rather than a plain action.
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
    showChevron: Boolean = false,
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
        if (showChevron) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = DalbitTheme.colors.textTertiary,
                modifier = Modifier.size(16.dp),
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
                    checkedThumbColor = DalbitTheme.colors.onPrimaryAction,
                    checkedTrackColor = DalbitTheme.colors.primaryAction,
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

/** Compact darkroom inline search input shared by Continue Watching and NAS Browser. */
@Composable
fun InlineSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = DalbitTheme.colors.textTertiary,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            DalbitIconButton(
                icon = R.drawable.ic_close,
                contentDescription = if (query.isEmpty()) "검색 닫기" else "검색 지우기",
                onClick = {
                    if (query.isNotEmpty()) onQueryChange("") else onClose()
                },
                tint = MaterialTheme.colorScheme.secondary,
                iconSize = 18,
            )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        shape = RoundedCornerShape(8.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
    )
}
