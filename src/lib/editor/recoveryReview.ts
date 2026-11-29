import type { Block, EditorTransport, Outline, RecoveryDraft } from './types.ts';

export interface RecoveryGroup {
  blockId: string;
  graphId: string;
  snapshots: RecoveryDraft[]; // includes copies identical to current text for explicit group cleanup
  choices: RecoveryDraft[];
  block: Block | null;
  revision: number | null;
}

export interface RecoveryChoice {
  graph_id: string; page_id: string; block_id: string; snapshot_id: string; expected: string; revision: number;
}
export interface RecoveryApplied { backup_id: string; revision: number }

/** Startup discovery is read-only with respect to graph data. Identical copies
 * need no decision, but don't delete them on the strength of a cached read. */
export async function recoveryGroups(graphId: string, records: RecoveryDraft[], read: (page: string) => Promise<Outline>) {
  const pages = new Map<string, Outline | null>();
  let readFailed = false;
  const blocks = new Map<string, RecoveryDraft[]>();
  for (const draft of records) {
    if (draft.graph_id !== graphId) continue;
    const group = blocks.get(draft.block_id);
    if (group) group.push(draft); else blocks.set(draft.block_id, [draft]);
  }
  const groups: RecoveryGroup[] = [], history: RecoveryGroup[] = [];
  for (const [blockId, snapshots] of blocks) {
    let block: Block | null = null, revision: number | null = null;
    for (const draft of snapshots) {
      if (!pages.has(draft.page_id)) {
        pages.set(draft.page_id, await read(draft.page_id).catch(() => { readFailed = true; return null; }));
      }
      const page = pages.get(draft.page_id);
      const candidate = page?.blocks.find(b => b.id === blockId && b.page_id === draft.page_id);
      if (candidate) {
        block = candidate; revision = page?.revisions?.[blockId] ?? null; break;
      }
    }
    // Use exact text, never relative length, time or older revision as a license
    // to discard. If the source is unavailable, keep every choice copyable.
    for (const retained of [false, true]) {
      const versions = snapshots.filter(d => !!d.retained === retained);
      const seen = new Set<string>();
      const choices = versions.filter(d => {
        if ((!retained && revision !== null && d.content === block?.content) || seen.has(d.content)) return false;
        seen.add(d.content); return true;
      });
      if (choices.length) (retained ? history : groups).push({ blockId, graphId, snapshots: versions, choices, block, revision });
    }
  }
  return { groups, history, readFailed };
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

export function recoveryChoice(graphId: string, group: RecoveryGroup, draft: RecoveryDraft): RecoveryChoice {
  if (group.graphId !== graphId || draft.graph_id !== graphId) throw new Error('The graph session changed. Reopen its recovery list.');
  if (!group.block || group.revision === null) throw new Error('Original block unavailable');
  return { graph_id: graphId, page_id: group.block.page_id, block_id: group.blockId,
    snapshot_id: draft.id, expected: group.block.content, revision: group.revision };
}

export async function acknowledgeRecovery<T>(request: Promise<T>, timeout = 10000): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([request, new Promise<never>((_, reject) => {
      timer = setTimeout(() => reject(new Error('Recovery save was not confirmed. Copies are retained; refresh the comparison before trying again.')), timeout);
    })]);
  } finally { if (timer) clearTimeout(timer); }
}

/** Only the explicitly confirmed Keep action removes exact reviewed IDs. */
export async function keepRecoveryChoice(session: string, graphId: string, group: RecoveryGroup, io: {
  list: (session: string) => Promise<RecoveryDraft[]>;
  apply: EditorTransport['apply'];
  remove: (session: string, blockId: string, ids: string[]) => Promise<void>;
}, ackTimeout = 10000): Promise<void> {
  if (group.graphId !== graphId) throw new Error('The graph session changed. Reopen its recovery list.');
  const block = group.block;
  if (!block || group.revision === null) throw new Error('Original block unavailable');
  const ids = new Set(group.snapshots.map(copy => copy.id));
  const copies = (await io.list(session)).filter(copy => copy.graph_id === graphId && copy.block_id === group.blockId &&
    !!copy.retained === !!group.snapshots[0]?.retained);
  if (copies.length !== ids.size || copies.some(copy => !ids.has(copy.id))) {
    throw new Error('The recovery drafts changed. Refresh the comparison before resolving.');
  }
  await acknowledgeRecovery(io.apply(session, block.page_id, { kind: 'save_text', id: group.blockId,
    expected: block.content, revision: group.revision, content: block.content }, null), ackTimeout);
  await io.remove(session, group.blockId, [...ids]);
}
