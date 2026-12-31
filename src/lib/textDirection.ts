/** Native Unicode first-strong direction policy, deliberately NOT alignment.
 * Spread onto displayed text or native input/textarea elements. Auto resolves
 * from text/value, with the native LTR fallback for empty/neutral-only text.
 * Never change content, insert bidi controls or infer direction from UI language.
 */
export type TextDirection = 'ltr' | 'rtl';
export type TextDirectionPolicy = 'auto' | TextDirection;

export function textDirection(policy: TextDirectionPolicy = 'auto'): { dir: TextDirectionPolicy } {
  return { dir: policy };
}

/** Read a connected element's browser-resolved base direction, not visual order.
 * Uses the element's own browsing context; no custom Unicode tables/heuristics.
 * Auto, numeric/empty fallback and explicit overrides remain the browser's job.
 */
export function resolvedTextDirection(element: HTMLElement): TextDirection {
  const view = element.ownerDocument.defaultView;
  if (!view || !element.isConnected) throw new Error('Text direction requires a connected browser element');
  return view.getComputedStyle(element).direction === 'rtl' ? 'rtl' : 'ltr';
}
