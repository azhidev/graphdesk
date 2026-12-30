package org.graphdesk.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.MobileBlockPresentation

/** Closed icon IDs shared with Core; glyphs are a UI representation, not content. */
internal data class TemplateIconChoice(val id: String, val glyph: String, val label: Int)
internal val templateIcons = listOf(
    TemplateIconChoice("focus", "🎯", R.string.template_icon_focus),
    TemplateIconChoice("tasks", "✅", R.string.template_icon_tasks),
    TemplateIconChoice("notes", "📝", R.string.template_icon_notes),
    TemplateIconChoice("review", "🔎", R.string.template_icon_review),
    TemplateIconChoice("habit", "🔁", R.string.template_icon_habit),
    TemplateIconChoice("time", "🕒", R.string.template_icon_time),
    TemplateIconChoice("idea", "💡", R.string.template_icon_idea),
    TemplateIconChoice("book", "📚", R.string.template_icon_book),
    TemplateIconChoice("star", "⭐", R.string.template_icon_star),
    TemplateIconChoice("flag", "🚩", R.string.template_icon_flag),
    TemplateIconChoice("heart", "❤️", R.string.template_icon_heart),
    TemplateIconChoice("calendar", "📅", R.string.template_icon_calendar),
)
internal fun templateIcon(id: String?) = templateIcons.firstOrNull { it.id == id }
internal fun templateHeadingLabel(id: String?) = when (id) {
    "h1" -> R.string.template_heading_1
    "h2" -> R.string.template_heading_2
    "h3" -> R.string.template_heading_3
    else -> R.string.template_heading_normal
}
internal fun templatePresentation(heading: String?, icon: String?) =
    if (heading == null && icon == null) null else MobileBlockPresentation(heading, icon)

/** Same icon reservation in both resting and editing rows; plain rows retain
 * the original block frame with no additional padding or horizontal slot. */
@Composable
internal fun JournalPresentationFrame(
    metrics: JournalMetrics,
    presentation: MobileBlockPresentation?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    JournalBlockTextFrame(metrics, modifier) {
        val icon = templateIcon(presentation?.icon)
        if (icon == null) content()
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = stringResource(icon.label)
            Text(icon.glyph, modifier = Modifier.clearAndSetSemantics { contentDescription = label },
                style = journalBlockTextStyle(presentation = presentation))
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopStart, propagateMinConstraints = true, content = content)
        }
    }
}
