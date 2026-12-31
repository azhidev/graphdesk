export interface KeyContext {
  key: string; shiftKey: boolean; ctrlKey: boolean; metaKey: boolean; altKey: boolean;
  isComposing: boolean; altGraph?: boolean; keyCode?: number; code?: string; start: number; end: number; length: number;
  nested: boolean; task?: boolean;
}
export type Intent = 'split' | 'quick_task' | 'collapse' | 'expand' | 'indent' | 'outdent' | 'up' | 'down' | 'reorder_up' | 'reorder_down' | 'remove_empty' | 'remove_empty_forward' | 'undo' | 'redo' | 'escape';

/** Text movement, selection, bidi and composition are left to the native input. */
export function keyIntent(e: KeyContext): Intent | null {
  if (e.isComposing || e.keyCode === 229 || e.altGraph) return null;
  if (e.ctrlKey && e.shiftKey && !e.altKey && !e.metaKey) {
    if (e.code === 'BracketLeft' || (!e.code && e.key === '{')) return 'collapse';
    if (e.code === 'BracketRight' || (!e.code && e.key === '}')) return 'expand';
  }
  if (e.key === 'Enter' && e.ctrlKey && !e.metaKey && !e.shiftKey && !e.altKey) return 'quick_task';
  if ((e.ctrlKey || e.metaKey) && !e.altKey) {
    const key = shortcutLetter(e.key, e.code);
    if (key === 'z') return e.shiftKey ? 'redo' : 'undo';
    if (key === 'y') return 'redo';
    return null;
  }
  if (e.altKey) {
    // Preserve the original Alt+Shift aliases; neither chord overlaps Alt+Left/Right history.
    if (!e.ctrlKey && !e.metaKey && e.key === 'ArrowUp') return 'reorder_up';
    if (!e.ctrlKey && !e.metaKey && e.key === 'ArrowDown') return 'reorder_down';
    return null;
  }
  if (e.key === 'Escape') return 'escape';
  // Observed on Linux WebKit: Shift+Tab has key=Unidentified, code=Tab, keyCode=9.
  // Do not reinterpret unidentified text/IME keys without a known Tab code.
  if (e.key === 'Unidentified' && (e.code === 'Tab' || e.keyCode === 9)) return e.shiftKey ? 'outdent' : 'indent';
  if (e.key === 'Tab') return e.shiftKey ? 'outdent' : 'indent';
  if (e.key === 'Enter' && !e.shiftKey) return 'split';
  if (e.shiftKey || e.start !== e.end) return null;
  if (e.key === 'ArrowUp' && e.start === 0) return 'up';
  if (e.key === 'ArrowDown' && e.end === e.length) return 'down';
  if (e.key === 'Backspace' && e.start === 0) {
    if (e.length) return 'up';
    return e.nested && !e.task ? 'outdent' : 'remove_empty';
  }
  if (e.key === 'Delete' && e.length === 0 && e.start === 0) return 'remove_empty_forward';
  return null;
}

/** Preserve Latin layout meanings; only fall back for non-Latin shortcut keys. */
export function shortcutLetter(key: string, code?: string): string {
  if (/^[a-z]$/i.test(key)) return key.toLowerCase();
  return /^Key[A-Z]$/.test(code ?? '') ? code!.slice(3).toLowerCase() : key.toLowerCase();
}
