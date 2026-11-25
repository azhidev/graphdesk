import { shortcutLetter } from './editor/keyboard.ts';
export type AppShortcut = 'search' | 'capture' | 'pages' | 'open';
type ShortcutKey = { key: string; code?: string; ctrlKey: boolean; metaKey: boolean; altKey: boolean; shiftKey: boolean; isComposing: boolean; keyCode?: number; defaultPrevented?: boolean; repeat?: boolean; getModifierState?: (key: string) => boolean };

/** Reserved plain Alt chords; leave text movement, AltGr and preedit alone. */
export function historyDirection(e: ShortcutKey, composing: boolean): -1 | 1 | null {
  if (!e.altKey || e.ctrlKey || e.metaKey || e.shiftKey || composing || e.isComposing || e.keyCode === 229 || e.defaultPrevented || e.getModifierState?.('AltGraph')) return null;
  return e.key === 'ArrowLeft' ? -1 : e.key === 'ArrowRight' ? 1 : null;
}

export function appShortcut(e: ShortcutKey, context: { modal: boolean; composing: boolean; busy: boolean; session: boolean }): AppShortcut | null {
  if (context.modal || context.composing || context.busy || e.defaultPrevented || e.repeat || e.isComposing || e.keyCode === 229 || e.getModifierState?.('AltGraph')) return null;
  if (e.altKey) return null;
  if (!(e.ctrlKey || e.metaKey)) return null;
  const key = shortcutLetter(e.key, e.code);
  if (key === 'o' && !e.shiftKey) return 'open';
  if (!context.session) return null;
  if (key === 'k' && !e.shiftKey) return 'search';
  if (key === 'p' && !e.shiftKey) return 'pages';
  if (key === 'j' && e.shiftKey) return 'capture';
  return null;
}
