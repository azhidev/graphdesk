import type { EditorController } from './controller';
import type { MessageKey } from '../i18n';

/** Derive presentation only. Never acknowledges, clears or schedules a write. */
export function savePresentation(editor: Pick<EditorController, 'error' | 'needsReconciliation' | 'protectionError' | 'composing' | 'saving' | 'dirty' | 'working'>): { label: MessageKey; problem: boolean; pending: boolean } {
  const label: MessageKey = editor.error ? (editor.needsReconciliation ? 'Unconfirmed' : 'Save failed')
    : editor.composing ? 'Composing'
    : editor.saving ? 'Saving' : editor.dirty || editor.working ? 'Pending' : editor.protectionError ? 'Recovery failed' : 'Saved';
  return { label, problem:!!(editor.error || editor.protectionError), pending:editor.dirty || editor.saving || editor.working || editor.composing };
}
