"""Production-built App in WebKitGTK/Xvfb, with in-memory synthetic IPC only.

Run from the repo: xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' \
    dbus-run-session -- /usr/bin/python3 -B tests/webview/habits_insights.py
"""
import json
import os
from pathlib import Path
import signal
import subprocess
import tempfile
import time

import workspace_polish as h


BUILD = """
import { build, preview } from 'vite';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
const root = process.argv[1];
const outDir = join(root, 'dist');
await build({
  plugins: [{ name:'habits-insights-fixture-entry', transformIndexHtml: { order:'pre', handler(html) {
    return html.replace('/src/main.ts', '/tests/webview/habits_insights.mjs');
  } } }],
  build: { outDir, emptyOutDir:false },
});
const server = await preview({ build:{outDir}, preview:{host:'127.0.0.1',port:0,strictPort:true} });
await writeFile(join(root, 'port'), String(server.httpServer.address().port) + '\\n');
"""
DESKTOP_SHOTS = (
    '01-fixed-english-light',
    '02-after-completion-and-negative-lapses',
    '03-custom-gregorian',
    '04-second-page',
    '05-incomplete',
    '06-read-error',
    '07-exact-empty-graph',
)
NARROW_SHOTS = ('08-custom-persian-rtl-dark-narrow',)


def capture(window, web, name, out):
    h.wait(web, 'document.fonts.status === "loaded"')
    h.pump(.25)  # Allow WebKit to paint after layout and scroll have settled.
    geometry = h.evaluate(web, '''
      const fit = el => el.scrollWidth <= el.clientWidth + 1;
      return {viewport:[innerWidth,innerHeight], overflow:
        ![document.documentElement, document.body, ...document.querySelectorAll(
          '.content, .habits, #habit-insights, .insight-row, .insight-custom'
        )].every(fit), theme:document.documentElement.dataset.theme,
        direction:document.documentElement.dir, language:document.documentElement.lang};
    ''')
    if geometry['overflow'] or geometry['viewport'] != list(window.get_size()):
        raise RuntimeError(f'Unexpected capture geometry for {name}: {geometry}')
    image = h.Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, *window.get_size())
    if image is None:
        raise RuntimeError('Screenshot capture failed: ' + name)
    file = out / (name + '.png')
    image.savev(str(file), 'png', [], [])
    return {'file': file.name, 'path': str(file.relative_to(h.ROOT)), 'synthetic_ipc': True, **geometry}


def run_view(url, width, height, shots, out, captures):
    window = h.Gtk.Window()
    window.set_default_size(width, height)
    web = h.WebKit2.WebView.new_with_context(h.WebKit2.WebContext.new_ephemeral())
    web.get_settings().set_enable_write_console_messages_to_stdout(True)
    window.add(web)
    window.show_all()
    window.move(0, 0)
    window.get_window().focus(h.Gdk.CURRENT_TIME)
    web.grab_focus()
    web.load_uri(url)
    shot_index = 0
    try:
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            status = h.evaluate(web, 'return { result:window.__result, capture:window.__capture };')
            if result := status.get('result'):
                if not result.get('ok'):
                    print(json.dumps(result, ensure_ascii=False, indent=2))
                    print(h.evaluate(web, 'return document.body.innerText;'))
                    raise RuntimeError('Full-App Habits Insights fixture failed')
                if shot_index != len(shots):
                    raise RuntimeError('Incomplete screenshot set')
                return result
            if name := status.get('capture'):
                if shot_index >= len(shots) or name != shots[shot_index]:
                    raise RuntimeError('Unexpected capture: ' + name)
                captures.append(capture(window, web, name, out))
                shot_index += 1
                h.evaluate(web, 'window.__capture = null; return true;')
            h.pump(.04)
        raise RuntimeError('Fixture timeout at ' + str(h.evaluate(web, 'return window.__stage;')))
    finally:
        window.destroy()
        h.pump()


def main():
    artifacts = h.ROOT / 'test-artifacts'
    artifacts.mkdir(exist_ok=True)
    out = artifacts / ('habits-insights-' + time.strftime('%Y%m%d-%H%M%S'))
    out.mkdir()
    tmp = Path('/tmp/opencode')
    captures = []
    with tempfile.TemporaryFile(mode='w+') as log, tempfile.TemporaryDirectory(
        prefix='graphdesk-habits-insights-', dir=tmp if tmp.is_dir() else None,
    ) as temp:
        server = subprocess.Popen(
            ['node', '--input-type=module', '-e', BUILD, temp], cwd=h.ROOT,
            stdout=log, stderr=subprocess.STDOUT, start_new_session=True,
        )
        try:
            portfile = Path(temp) / 'port'
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                if server.poll() is not None:
                    raise RuntimeError('Vite production build/preview exited')
                if portfile.exists() and (port := portfile.read_text()).endswith('\n'):
                    break
                time.sleep(.05)
            else:
                raise RuntimeError('Vite production build/preview startup timeout')
            url = f'http://127.0.0.1:{int(port)}/'
            desktop = run_view(url, 1300, 1000, DESKTOP_SHOTS, out, captures)
            narrow = run_view(url + '?narrow=1', 420, 950, NARROW_SHOTS, out, captures)
            manifest = {
                'ok': True,
                'suite': 'Habits Insights',
                'frontend': 'Vite production build of App.svelte and its real components, with a synthetic fixture entry',
                'evidence': 'Ubuntu WebKitGTK/Xvfb, synthetic IPC; not native Fedora/Wayland acceptance',
                'webkitgtk': '.'.join(str(version()) for version in (
                    h.WebKit2.get_major_version, h.WebKit2.get_minor_version, h.WebKit2.get_micro_version,
                )),
                'checks': desktop['checks'] + narrow['checks'],
                'captures': captures,
            }
            (out / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
            print(json.dumps(manifest, ensure_ascii=False, indent=2))
            print(f"PASS: {len(manifest['checks'])} check groups, {len(captures)} captures in {out.relative_to(h.ROOT)}")
        finally:
            if server.poll() is None:
                os.killpg(server.pid, signal.SIGTERM)
            server.wait(timeout=10)
            log.seek(0)
            print(log.read())


if __name__ == '__main__':
    main()
