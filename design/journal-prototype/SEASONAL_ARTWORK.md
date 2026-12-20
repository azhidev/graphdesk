# Seasonal Journal date cards · AND-JOURNAL-06 (P2)

Open [the comparison board](seasonal-artwork.html) directly
from disk in a modern browser. It is a single HTML file with inline SVG, CSS
and JavaScript; no server or fetches are needed. The four pairs compare the same
date and writing rows with **Current · archive** and **Proposed · seasonal**
artwork. Theme, English/LTR or Persian/RTL, calendar, Outline/Compact, width and
100%/200% sample text are independent controls. Phone and Narrow profiles
represent 390 and 320 px viewports with 14 px gutters; Wide fits a 736 px card
when space permits. The 200% preset doubles sample type only; it is not Android
font scaling. The board keeps its original comparison labels; “Current” refers
to the previous archive art, and “Proposed” to the design now integrated in the
Android source. None of the PNGs below are Android screenshots.

## Browser PNG previews

- [Spring — blossom branch above soft green slopes](screenshots/seasonal-spring.png)
- [Summer — golden sun over a lake and distant hills](screenshots/seasonal-summer.png)
- [Autumn — amber canopy and falling leaves](screenshots/seasonal-autumn.png)
- [Winter — white ridgeline and firs, shown at 200% text](screenshots/seasonal-light-outline-english-320px-200-percent.png)
- [Combined light Outline comparison, English LTR](screenshots/seasonal-light-outline-english.png)
- [Dark Compact, Persian RTL, narrow cards at 200%: large date labels with art tucked into the left corner](screenshots/seasonal-dark-compact-persian-200-percent.png)
- [Dark Compact, Persian RTL, 390 px viewport: stacked summer and autumn comparisons](screenshots/seasonal-dark-compact-persian-390px.png)
- [Light Outline, English LTR, 320 px viewport at 200%: winter firs and a date that wraps without crossing the art](screenshots/seasonal-light-outline-english-320px-200-percent.png)
- [Dark Outline, English LTR, wide Jalali cards: spring, summer and autumn comparisons](screenshots/seasonal-dark-wide-outline-english.png)

## What stays and what changes

- **Reference reviewed:** [original HTML/CSS](original/index.html), the
  `art()` SVG in [original JavaScript](original/app.js), and the [design spec](DESIGN_SPEC.md)
  (§§2.3–2.4, 3.3, 5). Captures reviewed: [01 desktop Outline](screenshots/01-journal-desktop-en.png),
  [02 desktop Compact](screenshots/02-journal-compact-desktop-en.png),
  [03 desktop RTL](screenshots/03-journal-rtl-desktop-fa.png),
  [13 previous days](screenshots/13-previous-days-desktop-en.png),
  [18 mobile Outline](screenshots/18-journal-mobile-en.png) and
  [19 mobile Compact RTL](screenshots/19-journal-mobile-compact-rtl-fa.png).
  The original is light-only, with date text at inline start, cropped and faded
  artwork at inline end, and a mirrored landscape in RTL. Compact keeps the
  hierarchy with a shorter card; prior days change hue, not geometry.
- **Previous native reference:** the 430×100 landscape had 41 procedural trees,
  an edge crop, a fade, an RTL mirror and archive tints (+32°/−30° by position,
  with Today unrotated). The board reproduces that geometry and HSV recoloring
  for its fixed archive examples.
- **Seasonal treatment:** blossom branch and meadow (spring), sun and lake
  (summer), amber canopy and falling leaves (autumn), snow ridge and firs
  (winter). Silhouettes differ without relying on hue. Keep native base surface
  and date colors constant in each theme; remove archive hue on the proposed
  cards so the same scene reads consistently whether current, archived or
  future. The existing relative-day label, localized date and feed context
  still convey time, not the illustration.
- **Readability:** give art an inline-end slot (44% normally, 30% in the large
  text sample), anchor it to the bottom corner and mirror the scene once for
  RTL. Adopt the geometry as a starting point, not fixed Android percentages
  regardless of content. Keep date text off the art, let the card grow and
  reduce or omit decoration before date copy would be truncated. The board
  hides decoration at card widths of 250 px or less and in forced colors.
  Plain surfaces give title/secondary contrast of **8.34:1 / 5.50:1** in Light
  and **8.90:1 / 5.88:1** in Dark (sRGB token calculation, not measured native
  rendering). Keep the entire date card a calendar picker target, existing
  heading and accessible action semantics intact, and art hidden from
  accessibility. Do not add a season label to the production card.

## Season rule

Take the **displayed section's canonical civil `LocalDate`**, not a timestamp,
system clock month, active feed anchor or graph open time. Resolve the effective
display calendar the same way as the existing date label. Use its numeric month:

| Season | Gregorian months, inclusive | Jalali/Persian months, inclusive |
| --- | --- | --- |
| Spring | 03–05, March–May | 01–03, Farvardin–Khordad |
| Summer | 06–08, June–August | 04–06, Tir–Shahrivar |
| Autumn | 09–11, September–November | 07–09, Mehr–Azar |
| Winter | 12 and 01–02, December–February | 10–12, Dey–Esfand |

The first civil day of each interval changes the scene. Leap days stay in their
month's season. For Jalali, take the month from the existing Android ICU civil
conversion in [WorkspaceCalendar.kt](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceCalendar.kt)
(`Calendar.MONTH + 1`; already used by `numericDate`). Don't parse localized
display text, derive from a UTC instant shifted to the device zone, add a second
conversion library or widen supported dates. Today keeps its existing rollover
policy. Apply the same mapping to empty, archived and future displayed dates.
If the existing display path cannot determine a supported month, omit optional
art; do not guess a season or change the date/error UI.

This is a fixed **northern-temperate depiction**, not meteorology or a locale,
location or hemisphere preference. Language, direction, digit style, device
zone and theme are not inputs to the mapping. A language change alone leaves
art unchanged for a fixed calendar; if the existing *default calendar* resolves
differently after a language change, the scene may change because the display
calendar changed. Even directly switching calendars may change the scene around
season boundaries without changing the stored day, page identity, picker
behavior or Journal navigation.

Boundary examples (Gregorian and Jalali outputs are for the same stored dates):

| Stored day(s) | Gregorian scene | Jalali date(s) and scene |
| --- | --- | --- |
| 2026-02-28 → 2026-03-01 | Winter → Spring | Both Esfand: Winter |
| 2026-03-20 → 2026-03-21 | Both Spring | 1404-12-29 → 1405-01-01: Winter → Spring |
| 2026-05-31 → 2026-06-01 | Spring → Summer | Both Khordad: Spring |
| 2026-06-21 → 2026-06-22 | Both Summer | 1405-03-31 → 1405-04-01: Spring → Summer |
| 2026-08-31 → 2026-09-01 | Summer → Autumn | Both Shahrivar: Summer |
| 2026-09-22 → 2026-09-23 | Both Autumn | 1405-06-31 → 1405-07-01: Summer → Autumn |
| 2026-11-30 → 2026-12-01 | Autumn → Winter | Both Azar: Autumn |
| 2026-12-21 → 2026-12-22 | Both Winter | 1405-09-30 → 1405-10-01: Autumn → Winter |
| 2028-02-29 | Winter | 1406-12-10: Winter |

The comparison board uses four fixed in-season days that agree across the two
calendars. Its calendar control reformats the date fixtures using browser Intl;
it is not a test of Android ICU or an implementation of season selection.

## Provenance, size and gate

- **Proposed scenes:** original hand-authored vector path/shape definitions in
  `scenes` and authored color tokens in `seasonal-artwork.html`, contributed
  under the [repository MIT license](../../LICENSE), copyright © 2026 Graphdesk
  contributors. No third-party artwork, imagery, fonts or icon assets included.
  6–7 SVG elements per scene (26 total), 240×100 units, two flat palettes; no
  filters, masks, animation or network needed for the proposed art. The entire
  comparison HTML (including its reference and UI) is about 20 KB uncompressed.
- **Comparison artwork only:** reproduced from the existing MIT repository
  vector, whose source is the captured prototype `art()` in `original/app.js`.
  The [extraction manifest](original/MANIFEST.md) documents its origin; this
  study neither modifies those files nor sources assets from the capture host.
- **Android implementation:** [JournalArtwork.kt](../../apps/android/app/src/main/java/org/graphdesk/android/JournalArtwork.kt)
  lazily caches static Compose vectors by season and theme; the vector mirrors
  once in RTL. [JournalDesign.kt](../../apps/android/app/src/main/java/org/graphdesk/android/JournalDesign.kt)
  clips art to the card without the old offscreen fade. It reserves a separate
  inline-end slot based on actual card width and font scale; the slot shrinks or
  disappears before it crowds the date. The text can wrap and grow the card,
  and the entire card still opens the picker. Season selection is remembered with
  the displayed civil date and calendar, outside the drawing path.

## Evidence and limits

On Ubuntu 24.04 with WebKitGTK 2.52.6 under Xvfb, the board loaded as a single
local resource. Browser geometry checks covered all 96 selector combinations:
four pairs each, matching date strings, decorative/mirrored SVG, no overlap of
the proposed art and date, and no document horizontal overflow. Separate
captures (cropped to the compared cards and writing rows) covered
Light/Outline/LTR at phone width, Dark/Compact/RTL/Jalali at 200% text with
narrow cards, actual 320 and 390 px viewports, and a wide card.
In the 320 px / 200% winter sample the reference illustration crosses the
secondary date; the proposed date wraps on plain ground instead. No native
Android build, device or TalkBack verification, cold-start or scroll benchmark
was run. The browser evidence is not acceptance for any of those checks.

Compare the silhouettes and date-first hierarchy in both themes, then try
Narrow + 200% in both directions and densities. Native checks still need to
verify boundary cases, the full-card picker target, TalkBack and Android font
scaling, and compare matched native cold-start and Journal scroll traces against
the previous vector per the
[Android roadmap](../../docs/android/roadmap.md#and-journal-06--seasonal-journal-date-card-artwork-p2).
