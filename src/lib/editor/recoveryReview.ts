import type { Block, EditorTransport, Outline, RecoveryDraft } from './types.ts';

export interface RecoveryGroup {
  blockId: string;
  graphId: string;
  snapshots: RecoveryDraft[]; // includes copies identical to current text for explicit group cleanup
  choices: RecoveryDraft[];
  block: Block | null;
  revision: number | null;
  checkedAt: number | null;
}

/** Startup discovery is read-only with respect to graph data. Identical copies
 * need no decision, but don't delete them on the strength of a cached read. */
export async function recoveryGroups(graphId: string, records: RecoveryDraft[], read: (page: string) => Promise<Outline>): Promise<RecoveryGroup[]> {
  const pages = new Map<string, Outline | null>();
  const blocks = new Map<string, RecoveryDraft[]>();
  for (const draft of records) {
    if (draft.graph_id !== graphId) continue;
    const group = blocks.get(draft.block_id);
    if (group) group.push(draft); else blocks.set(draft.block_id, [draft]);
  }
  const groups = [];
  for (const [blockId, snapshots] of blocks) {
    let block: Block | null = null, revision: number | null = null;
    for (const draft of snapshots) {
      if (!pages.has(draft.page_id)) {
        pages.set(draft.page_id, await read(draft.page_id).catch(() => null));
      }
      const page = pages.get(draft.page_id);
      const candidate = page?.blocks.find(b => b.id === blockId && b.page_id === draft.page_id);
      if (candidate) {
        block = candidate; revision = page?.revisions?.[blockId] ?? null; break;
      }
    }
    // Use exact text, never relative length, time or older revision as a license
    // to discard. If the source is unavailable, keep every choice copyable.
    const seen = new Set<string>();
    const choices = snapshots.filter(d => {
      if ((revision !== null && d.content === block?.content) || seen.has(d.content)) return false;
      seen.add(d.content); return true;
    });
    if (choices.length) groups.push({ blockId, graphId, snapshots, choices, block, revision, checkedAt: block ? Date.now() : null });
  }
  return groups;
}

/** A bounded preview of the changed span, not a patch. Full exact originals
 * are always present alongside it. Compare code points to avoid split emoji. */
export function recoveryDifference(current: string, selected: string): [string, string] {
  const a = Array.from(current), b = Array.from(selected);
  let start = 0, end = 0;
  while (start < a.length && start < b.length && a[start] === b[start]) start++;
  while (end < a.length - start && end < b.length - start && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
  function changed(s: string[]) {
    const stop = s.length - end;
    return stop - start > 240 ? s.slice(start, start + 120).join('') + '…' + s.slice(stop - 120, stop).join('') : s.slice(start, stop).join('');
  }
  return [changed(a), changed(b)];
}

/** Neither a rejected nor a missing save response authorizes private cleanup. */
export async function resolveRecoveryChoice(session: string, graphId: string, group: RecoveryGroup, draft: RecoveryDraft | null, io: {
  list: (session: string) => Promise<RecoveryDraft[]>;
  apply: EditorTransport['apply'];
  reload: (pageId: string) => Promise<void>;
  remove: (session: string, blockId: string, ids: string[]) => Promise<void>;
}, ackTimeout = 10000): Promise<void> {
  if (group.graphId !== graphId) throw new Error('The graph session changed. Reopen its recovery list.');
  const block = group.block;
  if (!block || group.revision === null) throw new Error('Original block unavailable');
  const ids = new Set(group.snapshots.map(copy => copy.id));
  const copies = (await io.list(session)).filter(copy => copy.graph_id === graphId && copy.block_id === group.blockId);
  const chosen = draft ? copies.find(copy => copy.id === draft.id && copy.content === draft.content) : null;
  if (copies.length !== ids.size || copies.some(copy => !ids.has(copy.id)) || (draft && !chosen)) {
    throw new Error('The recovery drafts changed. Refresh the comparison before resolving.');
  }
  // A guarded no-op for Keep and a transactional expected revision/text write for Restore.
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    await Promise.race([
      io.apply(session, block.page_id, { kind: 'save_text', id: group.blockId,
        expected: block.content, revision: group.revision, content: chosen?.content ?? block.content }, null),
      new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error('Recovery save was not confirmed. Copies are retained; refresh the comparison before trying again.')), ackTimeout);
      }),
    ]);
  } finally { if (timer) clearTimeout(timer); }
  if (chosen) await io.reload(block.page_id);
  await io.remove(session, group.blockId, [...ids]);
}
