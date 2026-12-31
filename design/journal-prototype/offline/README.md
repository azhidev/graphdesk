# Offline prototype copy

`index.html` and `app.js` are byte-identical copies of the files in `../original/`
(verified with `cmp` and matching SHA-256 hashes). They are kept as a separate
compatibility directory so that any future offline-only adjustment cannot alter the
source extraction. No adjustment was required: the prototype has no network
dependencies and loads only relative `app.js`.

The prototype uses:

- inline CSS and SVG icons/artwork;
- the system font stack (`system-ui, sans-serif`);
- browser `localStorage` under the key `graphdesk-journal-v1` for its sample data,
  undo snapshot state and display preferences.

## Serve locally

Use a loopback-only static server rather than exposing the files on the network:

```sh
cd design/journal-prototype/offline
/usr/bin/python3 -m http.server 8000 --bind 127.0.0.1
```

Open `http://127.0.0.1:8000/` in a local browser, then stop the server. The
prototype's sample journal is local browser data only; clearing the browser's site
data or using the prototype's **More → Reset sample journal** command resets it.
Do not commit browser profiles or generated data.

## Reproduce the screenshots

`../capture.py` serves this directory on an ephemeral loopback port and drives the
prototype's own DOM interactions in an ephemeral WebKitGTK context on Xvfb:

```sh
xvfb-run -a -s '-screen 0 1600x1200x24 -nolisten tcp' \
  /usr/bin/python3 design/journal-prototype/capture.py
```

Requirements on the Ubuntu guest: `/usr/bin/python3` with PyGObject, GTK 3,
WebKitGTK 4.1/2.52.6 and `xvfb-run`. The script writes `../screenshots/*.png` and
`../screenshots/manifest.json`. These captures are actual local renders of the
extracted prototype; they are not production Android or Fedora client evidence.
