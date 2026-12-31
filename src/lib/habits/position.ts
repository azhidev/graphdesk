/** Compact entry must be short in its own right, not merely scrollable inside
 * the viewport. Reserve breathing room; full timestamp forms belong in panels. */
export function compactSurfaceFits(size: { width: number; height: number }, viewport: { width: number; height: number }): boolean {
  return size.width > 0 && size.height > 0 && size.width <= viewport.width - 48
    && size.height <= Math.min(480, viewport.height * .6, viewport.height - 48);
}

/** Fixed-position coordinates in viewport CSS pixels, aligned to inline-start.
 * Callers constrain oversized surfaces to the viewport and provide scrolling.
 */
export function anchoredPosition(
  rect: { left: number; right: number; top: number; bottom: number },
  size: { width: number; height: number },
  viewport: { width: number; height: number },
  rtl: boolean,
): { left: number; top: number } {
  const margin = 8, gap = 8;
  const clamp = (value: number, extent: number, limit: number) =>
    Math.max(margin, Math.min(value, limit - extent - margin));
  const below = viewport.height - rect.bottom - gap - margin;
  const above = rect.top - gap - margin;
  const top = size.height > below && above > below
    ? rect.top - gap - size.height
    : rect.bottom + gap;
  return {
    left: clamp(rtl ? rect.right - size.width : rect.left, size.width, viewport.width),
    top: clamp(top, size.height, viewport.height),
  };
}
