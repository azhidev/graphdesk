# Prototype extraction manifest

This directory contains the unmodified resources extracted from the local
`prototype.har` capture for the GraphDesk Journal prototype. The HAR file itself is
not copied into the design directory or committed; only the two actual prototype
resources and safe metadata are recorded here.

## Source

- HAR version: `1.2`
- Recorder: `Zen 1.25b`
- Entries: 3, all with HTTP status `200`
- Origin host (shown in HAR): `graphdesk-journal-azhi-48.echodevs-team.chatgpt.site`
- Query strings, request/response headers, cookies, authorization/session data and
  other sensitive metadata are deliberately omitted from this manifest.

## Extraction method

- Parsed with `/usr/bin/python3`; response bodies were read from
  `log.entries[].response.content.text`. No entry used Base64 encoding
  (`content.encoding` was absent for all entries).
- Wrote the text as UTF-8 without reformatting, trimming, minifying or otherwise
  changing the captured source.
- SHA-256 values below were computed on the extracted bytes and verified against
  the HAR response text encoded as UTF-8.
- No external resource URLs, cookies, auth headers or session tokens were copied
  into the extracted files or this directory.

## Extracted resources

| HAR entry | Path | Response MIME | Decoded bytes | SHA-256 | Local file |
| --- | --- | --- | ---: | --- | --- |
| 0 | `/` (query omitted) | `text/html` | 8,566 | `a4fb654e65fd63fbac2950f47c6a7f7e841c30ae2cf47fc7048d895afa260b46` | `original/index.html` |
| 1 | `/app.js` | `text/javascript` | 26,039 | `1b27fb52b1fd472c45463c42ee5536b6a63e93cad410fc3238f8e80165708432` | `original/app.js` |

`original/index.html` and `original/app.js` are the source-of-truth extraction and
must remain unmodified. They contain only inline CSS/SVG and script code; the HTML
references only the relative `app.js` script and uses system fonts. No external
CSS, font, image, script or network URL is present.

## Missing or invalid resources

| HAR entry | Path | Response MIME | Finding |
| --- | --- | --- | --- |
| 2 | `/favicon.ico` | `text/html` | Same 8,566-byte HTML body and SHA-256 as entry 0: the server returned the SPA fallback document, not an icon. |

No valid favicon was available in the capture. None was extracted or invented. The
missing/invalid favicon is a prototype limitation, not an asset to recreate.

## Offline copy

`offline/index.html` and `offline/app.js` are byte-identical copies of the
corresponding `original/` files (verified with `cmp` and matching SHA-256 values).
They are kept separately so offline compatibility adjustments, if ever required,
never modify the original extraction. No adjustment was needed for local loopback
serving.
