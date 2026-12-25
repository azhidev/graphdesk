package org.graphdesk.android

import java.text.Normalizer
import java.util.Locale
import org.graphdesk.ffi.WorkspacePage

/** Canonical key shared with Rust `title_parts` for inline references and stored titles. */
internal fun journalTitleKey(title: String): String {
    val normalized = Normalizer.normalize(title.trim(), Normalizer.Form.NFC)
    return Normalizer.normalize(normalized.lowercase(Locale.ROOT), Normalizer.Form.NFC)
}

/** Mirrors `canonical_page_title`; null means the title cannot be stored or linked safely. */
internal fun canonicalPageTitle(input: String): String? {
    val segments = input.split('/').map { segment ->
        val normalized = Normalizer.normalize(segment.trim(), Normalizer.Form.NFC)
        if (normalized.isEmpty() || normalized.any { it in "[]\r\n" }) return null
        normalized
    }
    if (segments.isEmpty()) return null
    return segments.joinToString("/")
}

/** Mirrors `normalized_path_segments` for hierarchy prefixes and rename collisions. */
internal fun normalizedPathSegments(title: String): List<String> =
    title.split('/').map { segment ->
        val normalized = Normalizer.normalize(segment.trim(), Normalizer.Form.NFC)
        Normalizer.normalize(normalized.lowercase(Locale.ROOT), Normalizer.Form.NFC)
    }

internal fun pagePathKey(title: String): String = normalizedPathSegments(title).joinToString("/")

/** Mirrors the core duplicate check: stored title key OR normalized slash path. */
internal fun pageTitleConflicts(existingTitles: List<String>, candidate: String): Boolean {
    val canonical = canonicalPageTitle(candidate) ?: return false
    val candidateKey = journalTitleKey(canonical)
    val candidatePath = pagePathKey(canonical)
    return existingTitles.any { title ->
        journalTitleKey(title) == candidateKey || pagePathKey(title) == candidatePath
    }
}

internal fun String.isUsableJournalLink(): Boolean = isNotBlank() && none { it in "[]\r\n" }

internal data class InlinePageLink(
    val start: Int,
    val end: Int,
    val label: String,
    val key: String,
)

/**
 * Mirrors Rust `inline_title_tokens` over UTF-16 string offsets. Invalid tokens
 * are skipped after consuming their closing brackets, matching the core parser.
 */
internal fun inlinePageLinks(text: String): List<InlinePageLink> {
    val result = mutableListOf<InlinePageLink>()
    var cursor = 0
    while (cursor < text.length) {
        val start = text.indexOf("[[", cursor)
        if (start < 0) break
        val labelStart = start + 2
        val close = text.indexOf("]]", labelStart)
        if (close < 0) break
        val end = close + 2
        cursor = end
        val raw = text.substring(labelStart, close)
        if (raw.any { it in "[]\r\n" }) continue
        val label = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
        if (label.isEmpty()) continue
        result += InlinePageLink(start, end, label, journalTitleKey(label))
    }
    return result
}

internal fun inlineLinkAt(text: String, cursor: Int): InlinePageLink? =
    inlinePageLinks(text).firstOrNull { cursor in (it.start + 1) until it.end }

internal fun inlineLinkLabel(raw: String): String =
    Normalizer.normalize(raw.removePrefix("[[").removeSuffix("]]").trim(), Normalizer.Form.NFC)

internal data class PageTreeRow(
    val key: String,
    val page: WorkspacePage?,
    val pathKey: String,
    val label: String,
    val depth: Int,
    val hasChildren: Boolean,
    val synthetic: Boolean,
)

private class PageTreeNode(
    val key: String,
    val segments: List<String>,
) {
    val pages = mutableListOf<WorkspacePage>()
    val children = linkedMapOf<String, PageTreeNode>()
}

/**
 * Builds a collapsible slash-path tree from flat pages. Existing slash titles
 * without a parent page get synthetic ancestor rows whose tap materializes the
 * real page path so no page is dropped. Duplicate normalized paths keep every
 * page row in one node.
 */
internal fun buildPageTreeRows(
    pages: List<WorkspacePage>,
    collapsed: Set<String>,
): List<PageTreeRow> {
    val sorted = pages.sortedWith(compareBy({ journalTitleKey(it.title) }, { it.id }))
    val roots = linkedMapOf<String, PageTreeNode>()
    for (page in sorted) {
        val displaySegments = page.title.split('/').map {
            Normalizer.normalize(it.trim(), Normalizer.Form.NFC)
        }
        val normalized = normalizedPathSegments(page.title)
        var siblings = roots
        var node: PageTreeNode? = null
        for (depth in 1..normalized.size) {
            // Full normalized path distinguishes same-named children under different parents.
            val key = normalized.take(depth).joinToString("/")
            val next = siblings.getOrPut(key) {
                PageTreeNode(key, displaySegments.take(depth))
            }
            node = next
            siblings = next.children
        }
        node?.pages?.add(page)
    }
    val rows = mutableListOf<PageTreeRow>()
    fun emit(node: PageTreeNode) {
        val depth = node.segments.size - 1
        if (node.pages.isEmpty()) {
            rows += PageTreeRow(
                key = "group:${node.key}",
                page = null,
                pathKey = node.key,
                label = node.segments.joinToString("/"),
                depth = depth,
                hasChildren = node.children.isNotEmpty(),
                synthetic = true,
            )
        } else {
            val ordered = node.pages.sortedWith(compareBy({ journalTitleKey(it.title) }, { it.id }))
            ordered.forEachIndexed { index, page ->
                rows += PageTreeRow(
                    key = "page:${page.id}",
                    page = page,
                    pathKey = node.key,
                    label = page.title,
                    depth = depth,
                    hasChildren = index == 0 && node.children.isNotEmpty(),
                    synthetic = false,
                )
            }
        }
        if (node.key !in collapsed) {
            for (child in node.children.values.sortedBy { it.key }) emit(child)
        }
    }
    for (root in roots.values.sortedBy { it.key }) emit(root)
    return rows
}
