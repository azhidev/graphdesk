package org.graphdesk.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.graphdesk.ffi.JournalTaskPriority

internal data class JournalColors(
    val dark: Boolean,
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
)

/** Olive uses secondary for small copy and muted only for non-text marks. */
internal fun journalColors(dark: Boolean): JournalColors {
    val page = if (dark) Color(0xFF222421) else Color(0xFFFCFBF8)
    val paper = if (dark) Color(0xFF292C27) else Color(0xFFFFFEFA)
    val side = if (dark) Color(0xFF1C1E1B) else Color(0xFFF3F2ED)
    val ink = if (dark) Color(0xFFE7E7DF) else Color(0xFF302F2B)
    val line = if (dark) Color(0xFF363934) else Color(0xFFE7E5DE)
    val hover = if (dark) Color(0xFF30332D) else Color(0xFFEEEDE6)
    val accent = if (dark) Color(0xFFB5C794) else Color(0xFF626E46)
    val tint = if (dark) Color(0xFF39432F) else Color(0xFFE7EADC)
    // Journal links and active labels use accent directly (4.48:1 on the light tint).
    val selected = if (dark) tint else Color(0xFFEAEDDF)
    val secondary = if (dark) Color(0xFFB4B8AC) else Color(0xFF67665E)
    val muted = if (dark) Color(0xFF999E91) else Color(0xFF85847B)
    val amber = if (dark) Color(0xFFE3C484) else Color(0xFF845F20)
    val pressed = if (dark) Color(0xFFC7D7AA) else Color(0xFF59653E)
    return JournalColors(
        dark = dark,
        pageBackground = page,
        bodyText = ink,
        accent = accent,
        divider = line,
        headerBackground = if (dark) Color(0xF2222421) else Color(0xF7FCFBF8),
        headerTray = side,
        navIdleText = secondary,
        navSelectedSurface = tint,
        buttonActiveFill = selected,
        buttonHoverFill = hover,
        activeEditRow = selected,
        toolsActiveFill = selected,
        toolsText = secondary,
        outlineSurface = paper,
        outlineBorder = muted,
        dateCardBackground = tint,
        dateCardText = ink,
        dateCardSecondary = secondary,
        rowRail = line,
        bulletDot = muted,
        rootDot = accent,
        branchHalo = tint,
        foldedDot = page,
        checkIdle = secondary,
        checkDone = accent,
        doneCopy = secondary,
        tagBackground = if (dark) Color(0xFF3A3355) else Color(0xFFEDE9FC),
        tagText = if (dark) Color(0xFFCDBCF5) else Color(0xFF7051B2),
        tagBlueBackground = if (dark) Color(0xFF243D52) else Color(0xFFE2F0FC),
        tagBlueText = if (dark) Color(0xFF9FC9E8) else Color(0xFF316C98),
        recordText = secondary,
        recordClock = amber,
        durationText = amber,
        durationBackground = if (dark) Color(0xFF3C3223) else Color(0xFFFFF2DB),
        dragHandle = muted,
        actionBarBackground = paper,
        actionBarBorder = line,
        actionBarText = secondary,
        primaryButton = accent,
        onPrimaryButton = if (dark) side else paper,
        primaryButtonHover = pressed,
        dialogBackdrop = if (dark) Color(0x991C1E1B) else Color(0x44302F2B),
        dialogSecondary = secondary,
        inputBorder = secondary,
        toastBackground = ink,
        toastText = page,
        toastUndo = if (dark) Color(0xFF59653E) else Color(0xFFB5C794),
    )
}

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
        toolsMarginTop = if (mobile) 6.dp else 12.dp,
        toolsMarginBottom = if (mobile) 6.dp else 8.dp,
        dateHeight = when {
            compact -> 65.dp
            mobile -> 82.dp
            else -> 94.dp
        },
        dateRadius = if (compact) 11.dp else 16.dp,
        datePadding = if (mobile) 14.dp else 22.dp,
        dateTitleSize = when {
            compact -> 19.sp
            narrow -> 24.sp
            else -> 26.sp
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
        actionButtonMinWidth = 48.dp,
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
    family: FontFamily? = null,
): TextStyle = TextStyle(
    color = color,
    fontSize = size,
    fontWeight = weight,
    lineHeight = lineHeight,
    letterSpacing = if (rtl) 0.sp else letterSpacing,
    textDecoration = decoration,
    textAlign = textAlign,
    textDirection = TextDirection.Content,
    fontFamily = family,
)

/** Persian UI uses the bundled Vazirmatn family; Latin UI keeps the platform default. */
@Composable
private fun journalFontFamily(): FontFamily? = if (LocalPersianUi.current) VazirmatnFontFamily else null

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
    return journalStyle(metrics.brandSize, lineHeight, FontWeight(730), (-0.8f).sp, palette.bodyText, rtl, TextAlign.Start,
        family = journalFontFamily())
}

@Composable
internal fun journalHeadingTextStyle(): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val lineHeight = if (metrics.mobile) 36.sp else 44.sp
    return journalStyle(metrics.headingSize, lineHeight, FontWeight(700), (-1.3f).sp, palette.bodyText, rtl, TextAlign.Start,
        family = journalFontFamily())
}

@Composable
internal fun journalButtonTextStyle(color: Color? = null): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return journalStyle(14.sp, 20.sp, FontWeight(550), 0.sp, color ?: palette.bodyText, rtl, TextAlign.Start,
        family = journalFontFamily())
}

/**
 * Single source of row geometry for resting, editing and selected blocks at
 * every depth. Indentation only changes horizontal position; these dimensions
 * never depend on focus, selection, task status or nesting.
 */
internal data class JournalBlockGeometry(
    val minHeight: Dp,
    val verticalPadding: Dp,
    val leadingWidth: Dp,
)

internal fun journalBlockGeometry(metrics: JournalMetrics) = JournalBlockGeometry(
    minHeight = metrics.rowMinHeight,
    verticalPadding = metrics.pad,
    leadingWidth = metrics.dotWidth,
)

/**
 * Shared content frame for resting and edited journal block text. Keeping the
 * same width, vertical padding, and top alignment in both states prevents text
 * and following rows from shifting when a block enters or leaves edit mode.
 */
@Composable
internal fun JournalBlockTextFrame(
    metrics: JournalMetrics,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val geometry = journalBlockGeometry(metrics)
    Box(
        modifier.fillMaxWidth().padding(vertical = geometry.verticalPadding),
        contentAlignment = Alignment.TopStart,
        propagateMinConstraints = true,
        content = content,
    )
}

/**
 * One typography scale for every outline depth and every block state. Root and
 * nested blocks deliberately share size, line height and weight so entering or
 * leaving edit mode, selecting a row, or changing nesting never changes the
 * measured text frame. Deliberately styled template headings are the only
 * exception to the default scale, and use the same style in both states.
 */
@Composable
internal fun journalBlockTextStyle(done: Boolean = false, presentation: org.graphdesk.ffi.MobileBlockPresentation? = null): TextStyle {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return journalStyle(
        size = when (presentation?.heading) { "h1" -> 24.sp; "h2" -> 21.sp; "h3" -> 18.sp; else -> 16.sp },
        lineHeight = when (presentation?.heading) { "h1" -> 34.sp; "h2" -> 30.sp; "h3" -> 27.sp; else -> 25.sp },
        weight = when (presentation?.heading) { "h1", "h2" -> FontWeight(700); "h3" -> FontWeight(600); else -> FontWeight(400) },
        letterSpacing = 0.sp,
        color = if (done) palette.doneCopy else palette.bodyText,
        rtl = rtl,
        textAlign = if (rtl) TextAlign.Right else TextAlign.Left,
        decoration = if (done) TextDecoration.LineThrough else null,
        family = journalFontFamily(),
    ).copy(
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
            trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
        ),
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
    solid: Boolean = false,
) {
    val palette = LocalJournalColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(shapeRadius)
    val background = when {
        active -> activeFill ?: palette.buttonActiveFill
        hovered && enabled -> palette.buttonHoverFill
        solid -> palette.headerTray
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
            .then(if (solid) Modifier.heightIn(min = height) else Modifier.height(height))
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
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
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
                maxLines = if (solid) Int.MAX_VALUE else 1,
                softWrap = solid,
            )
        }
    }
}

@Composable
internal fun JournalBaseButtonTextStyle(color: Color? = null): TextStyle = journalButtonTextStyle(color)

/** Give the copy first claim on width, including both logical insets. Keep sticky
 * headers short by dropping the scene before large type has to squeeze beside it. */
internal fun journalDateArtworkWidth(width: Dp, fontScale: Float, metrics: JournalMetrics): Dp {
    val copy = if (metrics.compact) 142.dp else 170.dp
    val available = width - metrics.datePadding * 2 - copy * fontScale
    return minOf(width * 0.47f, available, metrics.dateHeight * 3)
        .takeIf { it >= 80.dp } ?: 0.dp
}

@Composable
internal fun JournalDateCard(
    title: String,
    secondary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    season: JournalSeason? = null,
    anchorDay: Boolean = true,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(metrics.dateRadius)
    val fontScale = LocalDensity.current.fontScale
    val titleLineHeight = (metrics.dateTitleSize.value * 1.3f).sp
    val secondaryLineHeight = (metrics.dateSecondarySize.value * 1.35f).sp
    val titleStyle = journalStyle(
        metrics.dateTitleSize, titleLineHeight, FontWeight(700), (-0.6f).sp,
        palette.dateCardText, rtl, if (rtl) TextAlign.Right else TextAlign.Left,
        family = journalFontFamily(),
    )
    val secondaryStyle = journalStyle(
        metrics.dateSecondarySize, secondaryLineHeight, FontWeight(500), 0.sp,
        palette.dateCardSecondary, rtl, if (rtl) TextAlign.Right else TextAlign.Left,
        family = journalFontFamily(),
    )
    val tint = palette.dateCardBackground
    val surface = remember(palette.buttonHoverFill, tint, rtl) {
        if (rtl) Brush.horizontalGradient(0f to tint, 0.47f to tint, 1f to palette.buttonHoverFill)
        else Brush.horizontalGradient(0f to palette.buttonHoverFill, 0.53f to tint, 1f to tint)
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = metrics.dateHeight)
            .clip(shape)
            .background(surface)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.journal_choose_day), onClick = onClick),
    ) {
        // Reserve a separate inline-end slot. Decoration never measures the card or sits behind copy.
        val artWidth = if (season != null && constraints.hasBoundedWidth) {
            journalDateArtworkWidth(maxWidth, fontScale, metrics)
        } else 0.dp
        if (season != null && artWidth > 0.dp) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomEnd) {
                JournalDateArtwork(
                    season, palette.dark,
                    Modifier.width(artWidth).fillMaxHeight().clipToBounds()
                        .alpha(if (anchorDay) 1f else 0.7f)
                        .drawWithCache {
                            val clear = tint.copy(alpha = 0f)
                            val edge = if (rtl) Brush.horizontalGradient(0f to clear, 0.68f to clear, 1f to tint)
                                else Brush.horizontalGradient(0f to tint, 0.32f to clear, 1f to clear)
                            onDrawWithContent {
                                drawContent()
                                drawRect(edge)
                            }
                        },
                )
            }
        }
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(
                    start = metrics.datePadding,
                    end = metrics.datePadding + artWidth,
                    top = 6.dp,
                    bottom = 6.dp,
                ),
        ) {
            Text(title, style = titleStyle)
            if (secondary.isNotEmpty()) {
                Spacer(Modifier.height(if (metrics.compact) 1.dp else 4.dp))
                Text(secondary, style = secondaryStyle)
            }
        }
    }
}

/** Journal feed only. The existing gutter owns focus, actions, state descriptions and sizing. */
@Composable
internal fun JournalEntryGlyph(
    status: String?,
    priority: JournalTaskPriority?,
    heading: Boolean,
    folded: Boolean,
    active: Boolean = false,
) {
    val palette = LocalJournalColors.current
    val shape = RoundedCornerShape(5.dp)
    when (status) {
        null -> if (folded) {
            JournalBulletDot(root = heading, hasChildren = true, folded = true)
        } else {
            val color = if (heading || active) palette.accent else palette.bulletDot
            Box(Modifier.size(if (heading) 8.dp else 6.dp).background(color, CircleShape))
        }
        "todo" -> {
            // The localized priority label remains the source of meaning.
            val stroke = when (priority) {
                JournalTaskPriority.HIGH -> MaterialTheme.colorScheme.error
                JournalTaskPriority.MEDIUM -> palette.durationText
                JournalTaskPriority.LOW -> palette.accent
                null -> palette.checkIdle
            }
            Box(Modifier.size(18.dp).border(1.5.dp, stroke, shape))
        }
        "done" -> Canvas(Modifier.size(18.dp).background(palette.checkDone, shape)) {
            val joint = Offset(7.5.dp.toPx(), 12.dp.toPx())
            val stroke = 2.dp.toPx()
            drawLine(palette.onPrimaryButton, Offset(4.5.dp.toPx(), 9.dp.toPx()), joint, stroke, StrokeCap.Round)
            drawLine(palette.onPrimaryButton, joint, Offset(13.5.dp.toPx(), 6.dp.toPx()), stroke, StrokeCap.Round)
        }
        else -> JournalTaskGlyph(status)
    }
}

/** Task artwork only. The caller owns the gutter/box so task status cannot move text. */
@Composable
internal fun JournalTaskGlyph(status: String) {
    val palette = LocalJournalColors.current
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
