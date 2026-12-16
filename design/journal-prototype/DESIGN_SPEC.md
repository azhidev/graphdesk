# GraphDesk Journal prototype — design specification

Status: extracted design source of truth for the standalone Journal prototype.
Source files are [`original/index.html`](original/index.html) and
[`original/app.js`](original/app.js); if this document and the extracted source
disagree, the source files are authoritative. Actual rendered evidence is in
[`screenshots/`](screenshots/) with hashes and actions in
[`screenshots/manifest.json`](screenshots/manifest.json).

This is a specification of the prototype, **not** a claim that every behavior is
already present in the production Web or Android clients. Mapping, gaps and
required approvals are in [`IMPLEMENTATION_PLAN.md`](IMPLEMENTATION_PLAN.md).

## 1. Scope and limitations

The prototype is a single-page, light-only journal demo with sample data stored
in browser `localStorage`. It has no backend, accounts, graph selection, sync or
network access.

Important absences in the captured prototype:

- No dark/system theme and no theme control. Only the light palette below exists.
- No graph switcher, sidebar, page list, search, tasks view, backlinks, settings
  or preferences screen.
- No `favicon.ico`: the HAR `/favicon.ico` entry is an identical copy of
  `index.html` (SPA fallback), not an icon. No icon was invented.
- No external CSS, font, image, script or network URL. All CSS is inline in
  `index.html`; all icons/artwork are inline/procedural SVG; typography uses the
  system font stack.
- No real editor controller, SQLite persistence, recovery snapshots, error
  handling or save acknowledgement. The prototype mutates plain JavaScript
  objects and writes them to `localStorage`.
- No real per-block time-record domain in production core; prototype `time` is a
  sample pair of `HH:MM` strings. See the implementation plan before treating
  this as persisted data.
- Sample content and special tag coloring (`Personal`/`شخصی` blue) are demo
  behavior, not seed data to ship.

## 2. Visual tokens

### 2.1 Palette (light only)

| Token / role | Value |
| --- | --- |
| Page background | `#fdfefc` |
| Body text | `#222f32` |
| Accent (`--g`) | `#087866` |
| Divider (`--line`) | `#e4e9e6` |
| Header background | `#fdfefcf7` |
| Header/nav tray | `#edf1ee` |
| Nav idle text | `#687571` |
| Nav selected surface | `#ffffff`, shadow `0 1px 5px #163c311b`, radius `9px` |
| Button active/selected fill | `#ddf3ea`, text `var(--g)` |
| Button hover fill (hover-capable devices) | `#ebf3ee`, text `var(--g)` |
| Active edit row | `#edf7f2` |
| Tools active fill | `#def4e9`, text `var(--g)` |
| Tools button text | `#40524f` |
| Outline container | `white`, border `#dfe6e2` |
| Date card background | `#def3e9` |
| Date card text / secondary | `#144d42` / `#36685c` |
| Date card sticky backing | `0 -8px #fdfefc` |
| Past date card filter | `hue-rotate(32deg)`; odd past sections `hue-rotate(-30deg)` |
| Row rail | `#dce5e0` |
| Bullet dot | `#97a9a4`; root dot `var(--g)`; branch halo `#def3eb` |
| Folded dot | white with `2px solid var(--g)` border |
| Check idle / done | `#92a7a1` / `var(--g)` |
| Done copy | line-through, `#82908d` |
| Generic tag | background `#ede9fc`, text `#7051b2` |
| Blue tag (`Personal`/`شخصی`) | background `#e2f0fc`, text `#316c98` |
| Time record text / clock icon | `#667673` / `#ba7627` |
| Duration badge | text `#99621f`, background `#fff2db` |
| Drag handle | `#65817a` |
| Footer fade | `linear-gradient(transparent, #fdfefc 34%)` |
| Action bar | white, border `#dfe6e1`, shadow `0 4px 24px #20473814, 0 1px 4px #20473809` |
| Action bar button text | `#445b56` |
| Primary button | `var(--g)` fill, white text; hover `#075e50` |
| Drag ghost | `#125d50`, white text, shadow `0 6px 20px #0002` |
| Drop indicator | `3px` `var(--g)` |
| Dialog backdrop | `#102e2944` |
| Dialog secondary copy | `#546561` |
| Input border | `#cedcd5`; accent `var(--g)` |
| Toast | `#203c36`, white text; Undo `#a5f1d5` |
| Keyboard-actions active drop row | `#e2f6ec` |

### 2.2 Typography

- Base: `16px/1.5 system-ui, sans-serif`; buttons/inputs inherit font.
- Brand: `21px`, weight `730`, letter-spacing `-0.8px`; logo SVG `32x34px`.
- Page heading `h1`: `34px`, line-height `1.28`, letter-spacing `-1.3px`,
  weight inherited (default bold from `h1`), inline-start margin 0 / inline-end
  auto.
- Buttons: `14px`, weight `550`, min-height `40px`, padding `0 10px`, radius
  `10px`, gap `7px`, nowrap, `touch-action: manipulation`.
- Row copy: `16px`, line-height `25px`; root copy `18px`, weight `655`.
- Date title `b`: `23px`, letter-spacing `-0.6px`; secondary `small`: `14px`,
  weight `500`, top margin `1px`, tabular numerals.
- Tags: `13px`, weight `550`, line-height `23px`, padding `0 7px`, radius `6px`,
  inline-start margin `6px`.
- Time record: `14px`, tabular numerals; duration badge weight `550`.
- Dialog `h2`: `21px`; option text `16px`; dialog `p`: `15px`.
- Toast: `14px`.
- RTL: `html[dir=rtl] * { letter-spacing: normal; }`.

### 2.3 Core spacing and dimensions

| Item | Value |
| --- | --- |
| Indent step (`--step`) | `28px`; compact `19px`; mobile `21px`; compact mobile `16px` |
| Row vertical padding (`--pad`) | `9px`; compact `5px`; mobile `8px` |
| Sticky top (`--top`) | `65px`; mobile `57px` |
| Main column | `max-width: 784px`, centered, padding `0 24px 120px`; mobile `0 14px 110px` |
| Header | height `var(--top)`, sticky top 0, padding `0 4vw`, gap `10px`, z-index 6; mobile `0 10px 0 14px`, gap `1px` |
| Brand | gap `9px`, margin-inline-end auto; mobile gap `6px`, font `18px`, logo width `27px` |
| Nav tray | radius `12px`, padding `4px`, inline-end margin `12px`; mobile margin `0 2px`, padding `3px` |
| Nav buttons | min-height `32px`, padding `0 14px`, icon `17px`; mobile padding `0 9px`, icon `19px` |
| Tools row | margin `34px 0 20px`, gap `6px`; mobile `18px 0 14px`, gap `3px` |
| Date card | height `94px`, radius `16px`, padding `0 22px`, sticky at `var(--top)`, z-index 3; mobile height `82px`, padding `0 14px` |
| Date card artwork | absolute, height 100%, bottom 0, right 0, width `58%` (`60%` at `min-width:651px`, `53%` at mobile) |
| Day list | padding `14px 0 18px`; mobile padding-top `10px` |
| Row | min-height `42px`, radius `9px`, padding-inline-start `calc(var(--n) * var(--step))`, align-items flex-start |
| Root row separation | non-first root: margin-top `13px`, top border, padding-top `12px`, radius 0; mobile `8px`; compact `3px` |
| Rail | width `1px`, inset-inline-start `calc(20px + var(--i) * var(--step))` |
| Dot / check column | dot width `40px`; dot/check height `calc(25px + 2 * var(--pad))`; check horizontal padding `9px` on inline end |
| Bullet dot | `7px` circle (`9px` root); branch halo `0 0 0 5px #def3eb`; folded dot white + `2px` accent border |
| Copy | flex 1, min-width 0, padding `var(--pad) 0`, line-height `25px`, `overflow-wrap:anywhere` |
| Drag handle | width `40px`, padding 0 |
| Empty/previous button | `.previous`: centered flex, accent text, padding `0 18px` |
| Day min-height | `calc(100dvh - var(--top) - 225px)`; `0` for empty day and compact mode; past section margin-top `16px` |
| Footer | fixed bottom, left/right 0, padding `20px 14px max(16px, env(safe-area-inset-bottom))`, z-index 7; mobile inline padding `9px` |
| Action bar | max-width `736px`, centered, white, border, padding `8px`, radius `20px`, gap `3px`; mobile padding `5px`, gap 0, radius `17px` |
| Action bar buttons | height `44px`, min-width `42px`; mobile min-width `40px`, padding `0 8px`; primary padding `0 16px` (mobile `0 12px`), radius `13px` |
| Scroll strip | flex 1, horizontal auto, hidden scrollbar, gap `3px` (mobile gap 0, snap `x proximity`, buttons `scroll-snap-align:start`) |
| Separator | `1px x 24px`, margin `0 4px` (mobile margin `0 2px`) |
| Sheet/dialog | radius `24px`, padding `20px`, width `min(440px, 96%)`, max-height `85dvh`; mobile bottom sheet: margin `auto auto 0`, width `100%`, radius `24px 24px 0 0`, bottom padding `max(24px, env(safe-area-inset-bottom))` |
| Sheet option | full width, justify flex-start, min-height `48px`, font `16px` |
| Inputs | accent-color `var(--g)`, border `1px solid #cedcd5`, radius `9px`, padding `8px`; checkbox `20x20px` |
| Toast | fixed bottom `105px`, left 50%, translateX(-50%), radius `14px`, padding `4px 14px`, z-index 10, nowrap; hidden when empty |
| Drag ghost | fixed, pointer-events none, padding `12px 18px`, radius `12px`, z-index 20, max-width `80vw`, ellipsis |
| Drop indicator | `3px` accent at top/bottom, inline inset `calc(12px + var(--step) * level)` |
| Calendar grid | `.tile`: 7 equal columns, centered, `button` padding 0 |
| Scrollbars | `html { scrollbar-width:none; overscroll-behavior-y:contain }` |

Compact overrides (`.compact`): `--step:19px`, `--pad:5px`; date height `65px`,
radius `11px`, date title `19px`; root row separation `3px`; row min-height
`36px`; root copy `16px`; dot/check min-height `35px`; day min-height 0;
compact mobile sets `--step:16px` and date small `12px`.

Narrow overrides (`max-width:650px`): body tokens above; compact `--step:16px`;
brand `18px` (logo `27px`), nav buttons padding `0 9px` (icon `19px`), direct
header buttons padding `0 8px`, `.wide` labels hidden; heading `28px`; date title
`21px`, date secondary `13px` (max-width `49vw`, art mask `transparent 4%, #000
46%`), tag `12px`, check min-width `32px`; rows shift inline-start `-6px`; root
copy `17px`; dialog becomes bottom sheet. At `max-width:359px`: brand `16px`,
header inline padding `6px`, date secondary `12px`, tag margin-inline-start `2px`.
Desktop `min-width:651px`: resting copy containing a record but no textarea uses
`display:flex; justify-content:space-between; gap:12px`, record is `flex:none`.
Prototype JS caps indentation depth at `4` when `innerWidth < 500`, otherwise `9`.

### 2.4 Date artwork

The date card includes an inline SVG `.art` (`viewBox="0 0 430 100"`,
`preserveAspectRatio="xMaxYMid slice"`) with mask
`linear-gradient(to right, transparent, #000 36%)` (mobile `transparent 4%, #000
46%`). In RTL it is mirrored (`scaleX(-1)`) and anchored left.

The exact SVG is generated by `art()` in `original/app.js`; implementation should
reuse that geometry/markup rather than approximate it:

- Sun circle at `(316,39)` radius `23`, fill `#ffce80`.
- Two cloud paths, fill `#f3fbec`.
- Layered hills/landscape fills `#b5dfcd`, `#8dcab6`, `#5caf9d`, `#309184`,
  foreground group `#176e65`.
- 41 procedural tree paths plus foreground hill inside the `#176e65` group.
- Three bird strokes `#246559`, `stroke-width:1.6`.

### 2.5 Icons

24×24 inline SVG paths from `paths` in `original/app.js`; `logo` is filled
`currentColor`, all others use `fill="none"` and `stroke="currentColor"` with
round caps/joins, `stroke-width:1.9` (`3.3` for `more` and `drag`). Default SVG
box is `21x21px` unless overridden (brand `32x34`, nav `17`, record clock `18`,
mobile brand `27`, mobile nav `19`). Icons used: logo, outline, compact, lang,
more, filter, calendar, clock, box, task, ok, plus, close, down, up, first, last,
indent, outdent, tomorrow, drag, keyboard, undo.

## 3. Component anatomy

### 3.1 Header

Ordered flex header:

1. Brand: logo + **Graphdesk** (no separate wordmark asset).
2. Segmented nav tray with **Outline** (`outline` icon) and **Compact**
   (`compact` icon) buttons; active mode gets `.on`; captions wrapped in
   `<span class="wide">` so narrow view shows icons only.
3. Language button (`lang` icon; accessible label/title is the other language:
   `فارسی` in English UI, `English` in Persian UI).
4. More button (`more` icon; label `More options` / `بیشتر`).

No graph name, sidebar toggle, theme control, account or sync status exists.

### 3.2 Journal tools

- `<h1>`: `Journal` / `ژورنال`.
- **Today**: outline-styled button with calendar icon and caption
  `Today`/`امروز`.
- **Calendar**: down-chevron icon; label/title `Calendar`/`تقویم`.
- **Filter**: filter icon; caption `Filter`/`فیلتر` normally, `Open`/`باز` when
  completed tasks are hidden; class `outline` and `.on` while hidden.

### 3.3 Feed and date card

The feed renders one section per visible day. Normally today (`0`) plus the
first `count - 1` nonempty older days (`old()` ascending offsets >0); with a
focused day it renders only that day.

Section (`section.day[data-day]`, classes `past` when offset != 0, `empty` when
no visible content):

- Sticky date card: label is `Today`/`Yesterday`/`Tomorrow` for offsets
  `0`/`1`/`-1`, otherwise the localized weekday. Secondary line uses weekday
  only for `|offset| <= 1`, plus numeric day, long month and year. Both use the
  Persian calendar locale `en-US-u-ca-persian` (English UI) or
  `fa-IR-u-ca-persian` (Persian UI), with ` AP` stripped. Today is derived from
  `Asia/Tehran` date at local noon; offsets subtract civil days from that date.
- Date artwork SVG at the inline-end edge.
- `.list` of rows, or an empty-day button (`plus` icon, caption `Write your
  first note` / `اولین یادداشت را بنویسید`).
- At the bottom of feed, if not focused and `count <= old().length`, a centered
  `Previous days` / `روزهای قبل` button with down icon and class `previous
  outline`.

Past sections get hue-rotated date cards and `margin-top:16px`.

### 3.4 Outline rows

Each row is `.row` with `.root` for depth 0, `.selected`, `.done`, `.active`,
inline `--n: <depth clamped>`, and `data-id`. Structure:

1. `level` rail `<i class="rail" style="--i:i">` elements (one per depth level).
2. Dot button (`.dot`, `data-a="dot"`), class `branch` when node has children,
   `fold` when folded; icon empty, accessible label `Block options` /
   `گزینه‌های بلوک`. It is a 40px-wide hit target with a 7px (9px root) dot.
3. Completion button (`.check`, `data-a="check"`) rendered only when
   `done !== null`: `ok` icon when done, `box` icon otherwise; label `Toggle
   completion` / `تغییر وضعیت`.
4. `.copy`:
   - When active: `<textarea class="edit" dir="auto" placeholder="Write a
     note…/یادداشتی بنویسید…">` auto-sized to scrollHeight, focused with caret
     at end on render.
   - Otherwise: `<span class="txt" dir="auto">` containing escaped text.
     Empty text displays `New note`/`یادداشت جدید`. Text is HTML-escaped, then
     hashtags matching `/#[^\s]+/g` are wrapped in `<span class="tag">`;
     `Personal`/`شخصی` add `blue`. No Markdown parsing or link rendering.
   - If `time` exists: `.record` with clock icon, `<bdi>HH:MM – HH:MM</bdi>`, and
     `.dur` badge. Duration is computed modulo 24h: hours part `Xh ` /
     `Xساعت ` when ≥60m, plus remaining minutes `Ym` / `Yدقیقه` when nonzero
     (zero duration shows `0m`/`0دقیقه`).
5. When selection is non-empty, a drag handle button (`.handle`,
   `data-a="grab"`, `drag` icon, label `Drag to move`/`برای جابه‌جایی بکشید`).
6. Children recursively rendered unless folded, at depth + 1. A folded node
   hides its children. When hiding completed tasks, a done node is skipped and
   its children are rendered with the same depth/parent-selection state.

Root rows after the first get a top divider and spacing; nested rows show one
rail per ancestor/depth. Selected state includes descendants visually when an
ancestor is selected. `.row.selected` gets radius `10px` and shared selected
background/text.

### 3.5 Footer action bar

Fixed footer containing `.bar`:

- If selection non-empty: cancel button (`close` icon, label `Cancel`/`لغو`) and
  bold selected count.
- `.scroll` horizontally scrollable action buttons in `actions` order excluding
  `off`; while selection exists, `clock` is also omitted. Default order:
  `task`, `outdent`, `indent`, `up`, `down`, `clock`, `tomorrow`, `first`,
  `last`. Default `off`: `first`, `last`.
- Separator.
- Customize button (`keyboard` icon, label `Customize toolbar`/`ویرایش نوار
  ابزار`).
- Primary button: when selection or active exists, `Done`/`تأیید` with `ok`
  icon; otherwise `New block`/`بلوک جدید` with plus icon and `.wide` caption
  (icon-only on narrow).

Action labels: Toggle task/تغییر نوع کار, Move up/بالا, Move down/پایین, Move
to top/ابتدا, Move to bottom/انتها, Indent/تورفتگی, Outdent/کاهش تورفتگی, Time
record/ثبت زمان, Move to tomorrow/انتقال به فردا.

### 3.6 Sheets/dialogs and toast

All sheets use one native `<dialog>` with heading `h2`, close button (`dismiss`,
`close` icon, label Close/بستن), `.spread` heading margin-bottom `8px`, and
backdrop click closes when the dialog element itself is the event target.
Options use `.option` buttons with icon and label.

- **Block** (dot tap/long-press): `Select blocks` (task icon), conditional
  `Collapse`/`Expand` (`up`/`down` icon), `Toggle task`, `Time record`,
  `Add child` (indent icon), `Delete block and children` (close icon).
- **Task visibility** (Filter): `Show completed tasks` and `Hide completed
  tasks`, each showing `ok` when selected.
- **Time record** (clock action or record click): start/end `<input type=time>`
  in a spread row; defaults `09:00`/`10:00` for a block without time; `Save`
  primary (validates both nonempty and unequal, otherwise reopens the sheet);
  `Remove` only when time exists.
- **Keyboard actions** (customize button or More): explanatory paragraph; one
  `.order` row per action with checkbox, action icon, label, `up` raise,
  `down` lower, and drag handle (`sort`); checked means enabled; reorder via
  raise/lower or pointer drag with drop row `.on`; `Done` primary.
- **Calendar** (tools Calendar): spread month header with `Previous`/`Next`
  text buttons around Persian-calendar month/year; 7-column `.tile` grid.
  Weekdays are Saturday-first: `Sa Su Mo Tu We Th Fr` or `ش ی د س چ پ ج`.
  Grid starts with blank cells based on `(date(month).getDay()+1)%7`; up to 31
  day buttons until Persian day number wraps to 1. Day button label uses
  relative label (`Today`/weekday etc.), visible number is Persian-calendar day
  number; today uses `.primary`, days with entries use `.on`. Caption `Tinted
  days have entries.`/`روزهای رنگی یادداشت دارند.`
- **More** (header more): heading `Graphdesk`; options `Customize toolbar`,
  `Gesture guide`, `Undo last change`, `Reset sample journal`.
- **Gesture guide**: two paragraphs covering tap to edit, dot options, hold
  text then tap blocks to select, drag grip to move group, sideways drag changes
  depth, swipe up at end for older days, calendar opens empty date, changes stay
  in browser.
- **Discard local changes?** (reset): confirmation with single destructive
  option `Restore sample data`/`بازنشانی داده‌ها`; clears localStorage key and
  reloads.
- **Toast**: bottom-center status; optional Undo button (`undo` icon, label
  Undo/واگرد); clears after 3500ms and is replaced by newer toast.

## 4. Interaction specification

### 4.1 State and persistence

Prototype state: `days` (map of day offset → block list), `seq`, `fa`,
`compact`, `hide`, `actions`, `off`, plus session-only `selected` Set, `fold`
Set, `active` id, `focusDay`, `count` (starts 1), `historyStack`, dialog
`target`, calendar `month`, drag `g`, `ignore` click-suppression timestamp.

Block model: `{id, en, persian, kids, done, time}`. Editing textarea sets
`en = persian = value` (the prototype loses per-language distinction on edit).
`done` is `null` (no check), `false` (unchecked task) or `true` (done);
`time` is `null` or `[start, end]` strings. Sample data includes day offsets
`0,1,2,4,5,6,8`; root sample ids are 4, 7, 10, 13 due to nested allocation order.

`localStorage` key `graphdesk-journal-v1` stores
`{stamp, days, seq, fa, compact, hide, actions, off}`. `save()` runs after every
render and text input; errors are ignored. On load, if `stamp` differs, day
keys are shifted by `stamp - data.stamp` and `days[0]` ensured. No backend or
save failure UI exists.

Rendering sets `html.dir` (`rtl`/`ltr`) and `html.lang` (`fa`/`en`) from `fa`,
toggles `body.compact`, then rerenders header/tools/feed/footer and saves.

### 4.2 Editing and keyboard

- Clicking row copy/row background when not active calls `edit(id)`: clears
  selection/active, snapshots days, sets active, renders, focuses textarea
  (`preventScroll`), places caret at end, auto-sizes.
- Clicking outside rows/dialog/footer while active clears active and renders.
- `Enter` without Shift while editing and not composing adds an empty sibling
  immediately after active block (in active block's list), makes it active,
  clears selection, renders and scrolls into view if needed. `Shift+Enter`
  remains newline. `Tab` indents; `Shift+Tab` outdents; both prevent default.
  `Escape` clears active/selection and renders. Composition (`isComposing`)
  suppresses Enter/Tab handling.
- Footer pointerdown on a button while active calls `preventDefault()` to avoid
  losing editor focus before the button action.
- Row copy placeholder when empty: `New note`/`یادداشت جدید`; textarea
  placeholder `Write a note…`/`یادداشتی بنویسید…`.
- Context menu is prevented on rows except inside textarea.
- Global keyboard shortcuts are limited to Escape/Enter/Tab handling above;
  dialogs block global keydown handlers while open.

### 4.3 Long-press, selection, drag

- Primary pointer button 0 (not textarea) starts row tracking. Holding 420ms
  without moving >8px opens Block options if target is `.dot`; otherwise selects
  that row. Moving >8px cancels the timer. `.check` target does not arm row
  hold.
- Selection mode: `selected` non-empty; every row gets `.handle`; clicking a
  row toggles its id; `roots()` returns topmost selected ids (excluding
  descendants of another selected id), or active block if no selection.
- Pointerdown on `.handle` starts drag: adds target/ancestors selection if
  needed, creates fixed ghost text `count · firstRootTitle`, pointer capture,
  body `.dragging`.
- Drag updates ghost at `(clamp(x-65, 8, innerWidth-ghostWidth-8), y-65)`.
  Auto-scrolls `-10px` when `y<130`, `+10px` when `y>innerHeight-105` each
  frame. Nearest row by center picks target; `after` is pointer below row
  center. Horizontal delta `±30px` (sign inverted in RTL) moves into target
  children (toward inline end) or out to parent list (toward inline start);
  otherwise dropping after a row with expanded children enters child list at
  index 0. Drop indicator `.before`/`.after` at row edge with inset
  `calc(12px + var(--step) * level)`. Dropping into own descendant or selection
  is rejected with toast `Cannot move inside selection`; valid drop snapshots,
  clears selection, toasts `Blocks moved` with Undo.
- Keyboard-actions drag uses `.order .handle`, pointer capture, highlights
  hovered `.order` row and reorders action list on release; reorder persists and
  rerenders sheet/footer.
- After held/long-press/reorder drag, click handling is ignored for 100ms.

### 4.4 Toolbar actions and block operations

- Target set is `roots()` (selected roots or active block). With no target:
  - `task` adds a new task block (`done:false`) at current day and activates it;
  - `clock` opens time sheet with no block target; saving creates a new block
    with the chosen time at current day;
  - `tomorrow` reveals tomorrow (`focusDay=-1`);
  - all other actions toast `Tap a block to edit it first`/`ابتدا یک بلوک را لمس
    کنید`.
- With target(s):
  - `task`: snapshot; each root toggles `done = done === null ? false : null`
    (prototype does not toggle true/false through this action).
  - `clock`: opens time sheet for first root (unless selection mode hides the
    button; row record still opens it).
  - `tomorrow`: moves roots to end of `days[-1]`, clears state, toasts `Moved to
    tomorrow` with Undo.
  - `indent`: if previous sibling exists, moves roots to end of that sibling's
    children and unfolds it; else toast edge.
  - `outdent`: if parent exists, moves roots after parent in parent's list; else
    toast edge.
  - `up`/`down`/`first`/`last`: reorder roots within sibling list; moving uses
    snapshot after validation, offsets insertion for removed earlier siblings,
    rejects moving into own descendant; out-of-range is toast `Already at the
    edge`.
- Check click: snapshot; `done = !done`; if hiding completed and becomes done,
  clear and toast `Completed` with Undo.
- Block options:
  - Select blocks enters selection (clears active); fold toggles and clears
    active/selection; convert/toggle task same `null↔false` toggle; record opens
    time sheet; add child snapshots, appends empty child, unfolds, clears and
    activates child; delete snapshots, removes subtree, clears, toasts `Deleted`
    with Undo.
- `move()` handles group movement: verifies roots nonempty and none is ancestor
  of target parent, snapshots only after validation, removes items from their
  lists, inserts offset-adjusted into target list, unfolds target parent.
- Task visibility: hide mode recursively skips done nodes (children promoted at
  same depth); `clear()` runs on switching show/hide. Filter button gets `.on`
  and caption `Open` while hidden.
- Calendar date selection calls `reveal(offset)`: clears active/selection,
  sets `focusDay`, `count=1`, renders, scrolls top. Today calls `reveal(null)`.
  Previous/Next month calls `calendar(month+1)`/`calendar(month-32)` based on
  prototype's offset arithmetic.
- Older days: `older(scroll)` no-ops if focused, active, selection, or no more
  old days; increments `count += 4` (loads up to four additional nonempty old
  days), renders, and if scroll scrolls smoothly to first newly shown day below
  header. Touch swipe up at bottom (>4px threshold from bottom, upward delta
  >35px, no dialog/ghost drag) calls `older(false)`.
- Undo: snapshots of `days` pushed before mutations, max 40 (drop oldest); More
  → Undo last change pops latest; empty stack toasts `Nothing to undo`; no redo
  in prototype. Reset clears key and reloads.
- Time sheet validation: saving requires both inputs nonempty and unequal;
  otherwise sheet reopens with defaults/current. Duration display wraps modulo
  1440 minutes.

## 5. Responsive, direction and RTL rules

- Layout uses CSS logical properties (`inline-start/end`, `margin-inline`,
  `inset-inline`, `padding-inline`) so mirroring works from `html[dir=rtl]`.
- RTL flips date artwork (`scaleX(-1)`, anchored left), check horizontal
  padding, tag margin-inline-start, and drag horizontal depth direction in JS.
- Copy and textarea use `dir="auto"` for content direction while row/heading
  alignment follows page direction; CSS resets letter-spacing in RTL.
- Desktop breakpoint >650px has full nav/button labels (`.wide` visible); at
  ≤650px labels in header/nav/primary new block are hidden and spacing compacts;
  at ≤359px brand/date/tag sizes shrink further.
- Compact mode reduces vertical rhythm and type while preserving hierarchy;
  mobile compact uses 16px indent step.
- `html` hides scrollbar and sets `overscroll-behavior-y:contain`. The page
  uses `100dvh` minimums for day height and dialog max-height; footer respects
  `env(safe-area-inset-bottom)` and visualViewport resize adjusts footer bottom
  by keyboard inset (`innerHeight - visualViewport.height - offsetTop`) and
  scrolls active editor into view when keyboard opens.
- No theme media queries exist; appearance is always light.

## 6. Accessibility and behavior observations

The prototype has `aria-label`/`title` on icon buttons, `aria-hidden` on SVG,
`dir="auto"` on user text, `role="status"` on toast, `aria-label="Note"` on
textarea, and semantic button elements. It does **not** implement visible focus
styles, focus trapping/restoration for sheets, keyboard reorder, reduced-motion
handling, screen-reader row grouping, or a complete contrast/accessibility
audit. These gaps must not be copied as production requirements; existing
client accessibility, focus management, IME/composition, busy/lock and recovery
safeguards remain authoritative.

## 7. Actual capture index

The 22 screenshots are grouped as:

- Desktop 1360×1000: default EN, compact, RTL Persian, edit mode, nested folded,
  selection mode, task visibility sheet, hide-completed state, block options,
  time record sheet, calendar sheet, empty day, previous days, keyboard actions
  customization, More sheet, gesture guide, move-to-tomorrow undo toast.
- Mobile 390×844: default EN, compact RTL Persian, edit mode, selection mode,
  More bottom sheet.

All capture states and hashes are in [`screenshots/manifest.json`](screenshots/manifest.json).
They are local WebKitGTK/Xvfb renders of the extracted prototype, not native
Android/Fedora application screenshots.
