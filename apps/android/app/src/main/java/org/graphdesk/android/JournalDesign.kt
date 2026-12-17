package org.graphdesk.android

import androidx.compose.foundation.layout.heightIn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class JournalColors(
    val pageBackground: Color,
    val bodyText: Color,
    val accent: Color,
    val divider: Color,
    val headerBackground: Color,
    val headerTray: Color,
    val navIdleText: Color,
    val navSelectedSurface: Color,
    val buttonActiveFill: Color,
    val buttonHoverFill: Color,
    val activeEditRow: Color,
    val toolsActiveFill: Color,
    val toolsText: Color,
    val outlineSurface: Color,
    val outlineBorder: Color,
    val dateCardBackground: Color,
    val dateCardText: Color,
    val dateCardSecondary: Color,
    val rowRail: Color,
    val bulletDot: Color,
    val rootDot: Color,
    val branchHalo: Color,
    val foldedDot: Color,
    val checkIdle: Color,
    val checkDone: Color,
    val doneCopy: Color,
    val tagBackground: Color,
    val tagText: Color,
    val tagBlueBackground: Color,
    val tagBlueText: Color,
    val recordText: Color,
    val recordClock: Color,
    val durationText: Color,
    val durationBackground: Color,
    val dragHandle: Color,
    val actionBarBackground: Color,
    val actionBarBorder: Color,
    val actionBarText: Color,
    val primaryButton: Color,
    val onPrimaryButton: Color,
    val primaryButtonHover: Color,
    val dialogBackdrop: Color,
    val dialogSecondary: Color,
    val inputBorder: Color,
    val toastBackground: Color,
    val toastText: Color,
    val toastUndo: Color,
    val dropRow: Color,
)

/** Exact light palette from the prototype plus a production dark mapping. */
internal fun journalColors(dark: Boolean): JournalColors = if (dark) JournalColors(
    pageBackground = Color(0xFF171F1B),
    bodyText = Color(0xFFE7EFE7),
    accent = Color(0xFFA8D7B8),
    divider = Color(0xFF33433A),
    headerBackground = Color(0xF2171F1B),
    headerTray = Color(0xFF25342C),
    navIdleText = Color(0xFFB1C2B7),
    navSelectedSurface = Color(0xFF2D4D3A),
    buttonActiveFill = Color(0xFF2D4D3A),
    buttonHoverFill = Color(0xFF25342C),
    activeEditRow = Color(0xFF20342C),
    toolsActiveFill = Color(0xFF2D4D3A),
    toolsText = Color(0xFFB1C2B7),
    outlineSurface = Color(0xFF202A24),
    outlineBorder = Color(0xFF33433A),
    dateCardBackground = Color(0xFF234438),
    dateCardText = Color(0xFFD7F0DD),
    dateCardSecondary = Color(0xFFA8C7B4),
    rowRail = Color(0xFF3A4B42),
    bulletDot = Color(0xFF83968A),
    rootDot = Color(0xFFA8D7B8),
    branchHalo = Color(0xFF2D4D3A),
    foldedDot = Color(0xFF171F1B),
    checkIdle = Color(0xFF83968A),
    checkDone = Color(0xFFA8D7B8),
    doneCopy = Color(0xFF8FA198),
    tagBackground = Color(0xFF3A3355),
    tagText = Color(0xFFCDBCF5),
    tagBlueBackground = Color(0xFF243D52),
    tagBlueText = Color(0xFF9FC9E8),
    recordText = Color(0xFFA8B8B2),
    recordClock = Color(0xFFE2B271),
    durationText = Color(0xFFE7BE84),
    durationBackground = Color(0xFF3C3223),
    dragHandle = Color(0xFF8FAFA6),
    actionBarBackground = Color(0xFF202A24),
    actionBarBorder = Color(0xFF33433A),
    actionBarText = Color(0xFFB1C2B7),
    primaryButton = Color(0xFFA8D7B8),
    onPrimaryButton = Color(0xFF12291C),
    primaryButtonHover = Color(0xFF8FC9A3),
    dialogBackdrop = Color(0x99102E29),
    dialogSecondary = Color(0xFFB1C2B7),
    inputBorder = Color(0xFF33433A),
    toastBackground = Color(0xFF203C36),
    toastText = Color(0xFFFFFFFF),
    toastUndo = Color(0xFFA5F1D5),
    dropRow = Color(0xFF2D4D3A),
) else JournalColors(
    pageBackground = Color(0xFFFDFEFC),
    bodyText = Color(0xFF222F32),
    accent = Color(0xFF087866),
    divider = Color(0xFFE4E9E6),
    headerBackground = Color(0xF7FDFEFC),
    headerTray = Color(0xFFEDF1EE),
    navIdleText = Color(0xFF687571),
    navSelectedSurface = Color(0xFFFFFFFF),
    buttonActiveFill = Color(0xFFDDF3EA),
    buttonHoverFill = Color(0xFFEBF3EE),
    activeEditRow = Color(0xFFEDF7F2),
    toolsActiveFill = Color(0xFFDEF4E9),
    toolsText = Color(0xFF40524F),
    outlineSurface = Color(0xFFFFFFFF),
    outlineBorder = Color(0xFFDFE6E2),
    dateCardBackground = Color(0xFFDEF3E9),
    dateCardText = Color(0xFF144D42),
    dateCardSecondary = Color(0xFF36685C),
    rowRail = Color(0xFFDCE5E0),
    bulletDot = Color(0xFF97A9A4),
    rootDot = Color(0xFF087866),
    branchHalo = Color(0xFFDEF3EB),
    foldedDot = Color(0xFFFFFFFF),
    checkIdle = Color(0xFF92A7A1),
    checkDone = Color(0xFF087866),
    doneCopy = Color(0xFF82908D),
    tagBackground = Color(0xFFEDE9FC),
    tagText = Color(0xFF7051B2),
    tagBlueBackground = Color(0xFFE2F0FC),
    tagBlueText = Color(0xFF316C98),
    recordText = Color(0xFF667673),
    recordClock = Color(0xFFBA7627),
    durationText = Color(0xFF99621F),
    durationBackground = Color(0xFFFFF2DB),
    dragHandle = Color(0xFF65817A),
    actionBarBackground = Color(0xFFFFFFFF),
    actionBarBorder = Color(0xFFDFE6E1),
    actionBarText = Color(0xFF445B56),
    primaryButton = Color(0xFF087866),
    onPrimaryButton = Color(0xFFFFFFFF),
    primaryButtonHover = Color(0xFF075E50),
    dialogBackdrop = Color(0x44102E29),
    dialogSecondary = Color(0xFF546561),
    inputBorder = Color(0xFFCEDCD5),
    toastBackground = Color(0xFF203C36),
    toastText = Color(0xFFFFFFFF),
    toastUndo = Color(0xFFA5F1D5),
    dropRow = Color(0xFFE2F6EC),
)

internal val LocalJournalColors = staticCompositionLocalOf { journalColors(false) }
internal val LocalJournalCompact = staticCompositionLocalOf { false }

internal data class JournalMetrics(
    val mobile: Boolean,
    val narrow: Boolean,
    val compact: Boolean,
    val step: Dp,
    val pad: Dp,
    val top: Dp,
    val pagePadding: Dp,
    val rowShift: Dp,
    val rowMinHeight: Dp,
    val checkHeight: Dp,
    val dotWidth: Dp,
    val checkWidth: Dp,
    val disclosureWidth: Dp,
    val rootGap: Dp,
    val rootPadTop: Dp,
    val listTopPadding: Dp,
    val listBottomPadding: Dp,
    val toolsMarginTop: Dp,
    val toolsMarginBottom: Dp,
    val dateHeight: Dp,
    val dateRadius: Dp,
    val datePadding: Dp,
    val dateTitleSize: TextUnit,
    val dateSecondarySize: TextUnit,
    val headingSize: TextUnit,
    val brandSize: TextUnit,
    val brandLogoWidth: Dp,
    val brandLogoHeight: Dp,
    val headerHeight: Dp,
    val maxIndent: Int,
    val actionBarPadding: Dp,
    val actionBarRadius: Dp,
    val actionButtonMinWidth: Dp,
)

internal fun journalMetrics(widthDp: Int, compact: Boolean): JournalMetrics {
    val mobile = widthDp <= 650
    val narrow = widthDp <= 359
    val pad = if (compact) 5.dp else if (mobile) 8.dp else 9.dp
    return JournalMetrics(
        mobile = mobile,
        narrow = narrow,
        compact = compact,
        step = when {
            mobile && compact -> 16.dp
            mobile -> 21.dp
            compact -> 19.dp
            else -> 28.dp
        },
        pad = pad,
        top = if (mobile) 57.dp else 65.dp,
        pagePadding = if (mobile) 14.dp else 24.dp,
        rowShift = if (mobile) 6.dp else 0.dp,
        rowMinHeight = if (compact) 36.dp else 42.dp,
        checkHeight = 25.dp + pad * 2,
        dotWidth = 40.dp,
        checkWidth = if (mobile) 32.dp else 30.dp,
        disclosureWidth = 32.dp,
        rootGap = if (compact) 3.dp else if (mobile) 8.dp else 13.dp,
        rootPadTop = if (compact) 3.dp else if (mobile) 8.dp else 12.dp,
        listTopPadding = if (mobile) 10.dp else 14.dp,
        listBottomPadding = 18.dp,
        toolsMarginTop = if (mobile) 18.dp else 34.dp,
        toolsMarginBottom = if (mobile) 14.dp else 20.dp,
        dateHeight = when {
            compact -> 65.dp
            mobile -> 82.dp
            else -> 94.dp
        },
        dateRadius = if (compact) 11.dp else 16.dp,
        datePadding = if (mobile) 14.dp else 22.dp,
        dateTitleSize = when {
            compact -> 19.sp
            mobile -> 21.sp
            else -> 23.sp
        },
        dateSecondarySize = when {
            mobile && compact -> 12.sp
            mobile -> 13.sp
            else -> 14.sp
        },
        headingSize = if (mobile) 28.sp else 34.sp,
        brandSize = when {
            narrow -> 16.sp
            mobile -> 18.sp
            else -> 21.sp
        },
        brandLogoWidth = if (mobile) 27.dp else 32.dp,
        brandLogoHeight = if (mobile) 34.dp else 34.dp,
        headerHeight = if (mobile) 57.dp else 65.dp,
        maxIndent = if (widthDp < 500) 4 else 9,
        actionBarPadding = if (mobile) 5.dp else 8.dp,
        actionBarRadius = if (mobile) 17.dp else 20.dp,
        actionButtonMinWidth = if (mobile) 40.dp else 42.dp,
    )
}

private fun journalStyle(
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
    letterSpacing: TextUnit,
    color: Color,
    rtl: Boolean,
    textAlign: TextAlign,
    decoration: TextDecoration? = null,
): TextStyle = TextStyle(
    color = color,
    fontSize = size,
    fontWeight = weight,
    lineHeight = lineHeight,
    letterSpacing = if (rtl) 0.sp else letterSpacing,
    textDecoration = decoration,
    textAlign = textAlign,
    textDirection = TextDirection.Content,
)

@Composable
internal fun journalBrandTextStyle(): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val lineHeight = when {
        metrics.narrow -> 20.sp
        metrics.mobile -> 23.sp
        else -> 26.sp
    }
    return journalStyle(metrics.brandSize, lineHeight, FontWeight(730), (-0.8f).sp, palette.bodyText, rtl, TextAlign.Start)
}

@Composable
internal fun journalHeadingTextStyle(): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val lineHeight = if (metrics.mobile) 36.sp else 44.sp
    return journalStyle(metrics.headingSize, lineHeight, FontWeight(700), (-1.3f).sp, palette.bodyText, rtl, TextAlign.Start)
}

@Composable
internal fun journalButtonTextStyle(color: Color? = null): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return journalStyle(14.sp, 20.sp, FontWeight(550), 0.sp, color ?: palette.bodyText, rtl, TextAlign.Start)
}

@Composable
internal fun journalBlockTextStyle(root: Boolean = false, done: Boolean = false): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val size = when {
        !root -> 16.sp
        metrics.compact -> 16.sp
        metrics.mobile -> 17.sp
        else -> 18.sp
    }
    return journalStyle(
        size = size,
        lineHeight = 25.sp,
        weight = if (root) FontWeight(655) else FontWeight(400),
        letterSpacing = 0.sp,
        color = if (done) palette.doneCopy else palette.bodyText,
        rtl = rtl,
        textAlign = if (rtl) TextAlign.Right else TextAlign.Left,
        decoration = if (done) TextDecoration.LineThrough else null,
    )
}

@Composable
internal fun JournalToolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    label: String? = null,
    contentDescription: String? = null,
    outline: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    minWidth: Dp = 0.dp,
    horizontalPadding: Dp = 10.dp,
    iconSize: Dp = 21.dp,
    color: Color? = null,
    activeFill: Color? = null,
    activeColor: Color? = null,
    shapeRadius: Dp = 10.dp,
) {
    val palette = LocalJournalColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(shapeRadius)
    val background = when {
        active -> activeFill ?: palette.buttonActiveFill
        hovered && enabled -> palette.buttonHoverFill
        outline -> palette.outlineSurface
        else -> Color.Transparent
    }
    val tint = when {
        active -> activeColor ?: palette.accent
        hovered && enabled -> palette.accent
        else -> color ?: palette.toolsText
    }
    val border = if (outline) Modifier.border(1.dp, palette.outlineBorder, shape) else Modifier
    Row(
        modifier
            .defaultMinSize(minWidth = minWidth, minHeight = height)
            .height(height)
            .clip(shape)
            .background(background)
            .then(border)
            .hoverable(interaction, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = horizontalPadding)
            .then(
                if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription }
                else Modifier,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = tint,
            )
        }
        if (label != null) {
            Text(
                text = label,
                style = journalButtonTextStyle(tint),
                color = tint,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun JournalBaseButtonTextStyle(color: Color? = null): TextStyle = journalButtonTextStyle(color)

/**
 * Hue rotation matching the prototype's `filter: hue-rotate(...)` on past date cards.
 * Implemented in pure Kotlin so the same translation applies to text and vector artwork
 * without requiring API 31 render effects.
 */
internal fun journalHueRotate(color: Color, degrees: Float): Color {
    if (degrees == 0f) return color
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val value = max
    val saturation = if (max == 0f) 0f else delta / max
    var hue = when {
        delta == 0f -> 0f
        max == r -> (((g - b) / delta) % 6f + 6f) % 6f * 60f
        max == g -> ((b - r) / delta + 2f) * 60f
        else -> ((r - g) / delta + 4f) * 60f
    }
    hue = (hue + degrees) % 360f
    if (hue < 0f) hue += 360f
    val chroma = value * saturation
    val x = chroma * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
    val m = value - chroma
    val (r1, g1, b1) = when {
        hue < 60f -> Triple(chroma, x, 0f)
        hue < 120f -> Triple(x, chroma, 0f)
        hue < 180f -> Triple(0f, chroma, x)
        hue < 240f -> Triple(0f, x, chroma)
        hue < 300f -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m, color.alpha)
}

@Composable
internal fun JournalDateCard(
    title: String,
    secondary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hueDegrees: Float = 0f,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(metrics.dateRadius)
    val artFraction = if (metrics.mobile) 0.53f else 0.60f
    val titleLineHeight = (metrics.dateTitleSize.value * 1.22f).sp
    val secondaryLineHeight = (metrics.dateSecondarySize.value * 1.35f).sp
    val cardText = journalHueRotate(palette.dateCardText, hueDegrees)
    val cardSecondary = journalHueRotate(palette.dateCardSecondary, hueDegrees)
    val cardBackground = journalHueRotate(palette.dateCardBackground, hueDegrees)
    val titleStyle = journalStyle(
        metrics.dateTitleSize, titleLineHeight, FontWeight(700), (-0.6f).sp,
        cardText, rtl, if (rtl) TextAlign.Right else TextAlign.Left,
    )
    val secondaryStyle = journalStyle(
        metrics.dateSecondarySize, secondaryLineHeight, FontWeight(500), 0.sp,
        cardSecondary, rtl, if (rtl) TextAlign.Right else TextAlign.Left,
    )
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = metrics.dateHeight)
            .clip(shape)
            .background(cardBackground)
            .clickable(onClickLabel = stringResource(R.string.journal_choose_day), onClick = onClick),
    ) {
        // Absolute bias: rtl is resolved here, so BiasAlignment would mirror these placements twice.
        Box(
            Modifier
                .align(BiasAbsoluteAlignment(if (rtl) -1f else 1f, 0f))
                .fillMaxHeight()
                .fillMaxWidth(artFraction),
        ) {
            JournalDateArtwork(Modifier.matchParentSize(), mobile = metrics.mobile, hueDegrees = hueDegrees)
        }
        Column(
            Modifier
                .align(BiasAbsoluteAlignment(if (rtl) 1f else -1f, 0f))
                .padding(horizontal = metrics.datePadding, vertical = 6.dp),
        ) {
            Text(title, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (secondary.isNotEmpty()) {
                Text(
                    secondary,
                    style = secondaryStyle,
                    modifier = Modifier.padding(top = 1.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun JournalModeTray(compact: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, compact)
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.headerTray)
            .padding(if (metrics.mobile) 3.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JournalModeButton(
            selected = !compact,
            icon = R.drawable.journal_outline,
            label = stringResource(R.string.journal_outline),
            showLabel = !metrics.mobile,
            mobile = metrics.mobile,
            onClick = { onChange(false) },
        )
        JournalModeButton(
            selected = compact,
            icon = R.drawable.journal_compact,
            label = stringResource(R.string.journal_compact),
            showLabel = !metrics.mobile,
            mobile = metrics.mobile,
            onClick = { onChange(true) },
        )
    }
}

@Composable
private fun JournalModeButton(
    selected: Boolean,
    icon: Int,
    label: String,
    showLabel: Boolean,
    mobile: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalJournalColors.current
    val shape = RoundedCornerShape(9.dp)
    val tint = if (selected) palette.accent else palette.navIdleText
    val shadow = if (selected) Modifier.shadow(1.dp, shape, clip = false) else Modifier
    Row(
        Modifier
            .then(shadow)
            .clip(shape)
            .background(if (selected) palette.navSelectedSurface else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 32.dp)
            .padding(horizontal = if (mobile) 9.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = if (showLabel) null else label,
            modifier = Modifier.size(if (mobile) 19.dp else 17.dp),
            tint = tint,
        )
        if (showLabel) {
            Text(label, style = journalButtonTextStyle(tint), color = tint, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
internal fun JournalTaskCheck(status: String, modifier: Modifier = Modifier) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    Box(
        modifier
            .height(metrics.checkHeight)
            .widthIn(min = metrics.checkWidth)
            .padding(end = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            "done" -> Icon(
                painterResource(R.drawable.journal_ok), null, Modifier.size(21.dp), tint = palette.checkDone,
            )
            "todo" -> Icon(
                painterResource(R.drawable.journal_box), null, Modifier.size(21.dp), tint = palette.checkIdle,
            )
            "doing" -> Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.journal_box), null, Modifier.size(21.dp), tint = palette.checkDone)
                Box(Modifier.size(5.dp).background(palette.checkDone, CircleShape))
            }
            "cancelled" -> Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.journal_box), null, Modifier.size(21.dp), tint = palette.checkIdle)
                Icon(painterResource(R.drawable.journal_close), null, Modifier.size(11.dp), tint = palette.checkIdle)
            }
        }
    }
}

@Composable
internal fun JournalBulletDot(
    root: Boolean,
    hasChildren: Boolean,
    folded: Boolean,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalJournalColors.current
    val size = if (root) 9.dp else 7.dp
    val color = when {
        selected && !folded -> palette.accent
        root -> palette.rootDot
        else -> palette.bulletDot
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (hasChildren) {
            Box(Modifier.size(size + 10.dp).background(palette.branchHalo, CircleShape))
        }
        if (folded) {
            Box(
                Modifier
                    .size(size)
                    .background(palette.foldedDot, CircleShape)
                    .border(2.dp, palette.accent, CircleShape),
            )
        } else {
            Box(
                Modifier
                    .size(size)
                    .background(color, CircleShape),
            )
        }
    }
}

internal fun JournalFormatDateParts(
    date: java.time.LocalDate,
    today: java.time.LocalDate,
    calendar: WorkspaceCalendar,
    locale: java.util.Locale,
    todayLabel: String,
    yesterdayLabel: String,
    tomorrowLabel: String,
): Pair<String, String> {
    val delta = java.time.temporal.ChronoUnit.DAYS.between(today, date)
    val primary = when {
        date == today -> todayLabel
        delta == -1L -> yesterdayLabel
        delta == 1L -> tomorrowLabel
        else -> calendar.formatDay(date, locale, "EEEE")
    }
    val secondary = calendar.formatDay(date, locale, if (kotlin.math.abs(delta) <= 1L) "EEEEyMMMMd" else "yMMMMd")
    return primary to secondary
}
