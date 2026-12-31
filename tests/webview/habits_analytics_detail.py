"""Full production-built App with synthetic IPC, not native acceptance.

Run: xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' \
    dbus-run-session -- /usr/bin/python3 -B tests/webview/habits_analytics_detail.py
"""
import json
import os
from pathlib import Path
import signal
import subprocess
import tempfile
import time

from habits_insights import BUILD, h, run_view


DESKTOP = (
    '01-fixed-activity',
    '02-mixed-modes-activity',
    '03-recorded-lapses',
    '04-no-lapse-recorded',
    '05-incomplete-detail',
    '06-detail-read-error',
    '07-completion-timeliness-prompt',
    '08-history-timeliness-unconfirmed',
)
NARROW = ('09-persian-rtl-dark-narrow',)


def main():
    artifacts = h.ROOT / 'test-artifacts'
    artifacts.mkdir(exist_ok=True)
    out = artifacts / ('habits-analytics-detail-' + time.strftime('%Y%m%d-%H%M%S'))
    out.mkdir()
    tmp = Path('/tmp/opencode')
    build = BUILD.replace('habits-insights-fixture-entry', 'habits-analytics-detail-fixture-entry').replace(
        '/tests/webview/habits_insights.mjs', '/tests/webview/habits_analytics_detail.mjs',
    )
    captures = []
    with tempfile.TemporaryFile(mode='w+') as log, tempfile.TemporaryDirectory(
        prefix='graphdesk-habits-analytics-detail-', dir=tmp if tmp.is_dir() else None,
    ) as temp:
        server = subprocess.Popen(
            ['node', '--input-type=module', '-e', build, temp], cwd=h.ROOT,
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
            desktop = run_view(url, 1300, 1000, DESKTOP, out, captures)
            narrow = run_view(url + '?narrow=1', 420, 950, NARROW, out, captures)
            manifest = {
                'ok': True,
                'suite': 'Habits individual analytics and completion timeliness',
                'frontend': 'Vite production build of App.svelte with a synthetic fixture entry',
                'evidence': 'Ubuntu WebKitGTK/Xvfb, synthetic IPC; not recurrence, persistence or native Fedora/Wayland acceptance',
                'webkitgtk': '.'.join(str(version()) for version in (
                    h.WebKit2.get_major_version, h.WebKit2.get_minor_version, h.WebKit2.get_micro_version,
                )),
                'checks': desktop['checks'] + narrow['checks'],
                'captures': captures,
            }
            (out / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
            print(f"PASS: {len(manifest['checks'])} check groups, {len(captures)} captures in {out.relative_to(h.ROOT)}/manifest.json")
        finally:
            if server.poll() is None:
                os.killpg(server.pid, signal.SIGTERM)
            server.wait(timeout=10)
            log.seek(0)
            print(log.read())


if __name__ == '__main__':
    main()
