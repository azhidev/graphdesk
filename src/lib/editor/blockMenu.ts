/** Geometry only: no editor state, text direction or mutations. */
export function blockMenuPosition(anchor: { left: number; right: number; top: number; bottom?: number },
  menu: { width: number; height: number }, viewport: { width: number; height: number }, rtl: boolean,
  editor = { left: 0, right: viewport.width }) {
  const gap = 8;
  const clamp = (value: number, extent: number, available: number) => Math.max(gap, Math.min(value, available - extent - gap));
  const narrow = viewport.width <= 760;
  const min = Math.max(gap, editor.left + gap), max = Math.max(min, Math.min(viewport.width, editor.right) - menu.width - gap);
  const left = narrow ? clamp((viewport.width - menu.width) / 2, menu.width, viewport.width)
    : Math.max(min, Math.min(rtl ? anchor.right + gap : anchor.left - menu.width - gap, max));
  const overlapsAnchor = left < anchor.right && left + menu.width > anchor.left;
  return {
    left,
    top: clamp(narrow ? viewport.height - menu.height - gap : overlapsAnchor ? (anchor.bottom ?? anchor.top) + gap : anchor.top, menu.height, viewport.height),
  };
}

export function blockSubmenuPosition(parent: { left: number; right: number }, top: number,
  menu: { width: number; height: number }, viewport: { width: number; height: number }, rtl: boolean,
  editor = { left: 0, right: viewport.width }) {
  const min = Math.max(8, editor.left + 8), max = Math.max(min, Math.min(viewport.width, editor.right) - menu.width - 8);
  const preferred = rtl ? parent.left - menu.width - 4 : parent.right + 4;
  const flipped = rtl ? parent.right + 4 : parent.left - menu.width - 4;
  return { left: Math.max(min, Math.min(preferred >= min && preferred <= max ? preferred : flipped, max)),
    top: Math.max(8, Math.min(top, viewport.height - menu.height - 8)) };
}

export function blockMenuShortcut(event: { key: string; code?: string; ctrlKey: boolean; metaKey: boolean; altKey: boolean; shiftKey: boolean; isComposing: boolean; keyCode?: number }) {
  return !event.isComposing && event.keyCode !== 229 && !event.altKey && !event.shiftKey
    && (event.ctrlKey || event.metaKey) && (event.key === '.' || event.code === 'Period');
}

export interface BlockMenuItem {
  key: string; label: string; checked?: boolean; disabled?: boolean; danger?: boolean; separated?: boolean; children?: BlockMenuItem[];
}
