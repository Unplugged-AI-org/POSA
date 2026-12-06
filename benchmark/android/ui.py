"""Measure the installed debug preview's UI on an unlocked, ADB-authorized Android device."""

import argparse
import hashlib
import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

from run import APK_SHA256, BENCH, HERE, android_tools, stdout
from device import digest
from suite import OFFICIAL_MANIFEST, load_manifest

APP = 'ai.unplugged.posa.debug'
PROCEDURE = ('Cold: after force-stopping POSA, on-device clock before am start through first observed '
             'empty-state text, including automated query entry and tap. Warm: before injecting a stationary '
             'touch down/up on Search through first observed empty-state text. UI Automator checks visible '
             'POSA accessibility nodes at 5 ms polling intervals plus accessibility IPC; display scanout is '
             'not measured. Published scored queries q01 and n01 alternate.')


def collect(run, data, args, work):
    javac, jar, d8, adb = android_tools()
    conn = [adb, '-s', args.serial] if args.serial else [adb, '-d']
    def shell(*parts):
        return stdout([*conn, 'shell', *parts])
    policy = shell('dumpsys', 'window', 'policy')
    if not re.search(r'^\s*showing=false\s*$', policy, re.MULTILINE) or 'mWakefulness=Awake' not in shell('dumpsys', 'power'):
        raise ValueError('Wake and unlock the device manually, then rerun.')
    package = shell('pm', 'path', '--user', 'current', APP).splitlines()
    if len(package) != 1 or not package[0].startswith('package:') or not package[0].endswith('/base.apk'):
        raise ValueError('Expected an installed, single-APK debug preview.')
    identity = shell('sha256sum', package[0].removeprefix('package:')).split()[0]
    capture = run['device_capture']
    if identity != APK_SHA256 or identity != capture['artifact_sha256'] or run['method'] != 'keyword':
        raise ValueError('Native run and installed APK must both identify the released keyword preview.')
    model = shell('getprop', 'ro.product.manufacturer') + ' ' + shell('getprop', 'ro.product.model')
    release = shell('getprop', 'ro.build.version.release')
    sdk = shell('getprop', 'ro.build.version.sdk')
    if model != capture['device'] or capture['os'] != f'Android {release} (API {sdk})':
        raise ValueError('Native run and UI device details differ.')
    predictions = {r['id']: r['ranked_card_ids'] for r in run['predictions']}
    cases = []
    for key in ('q01', 'n01'):
        if predictions[key]:
            raise ValueError('Expected the released keyword engine to produce an empty state for this case.')
        cases.append({'id': key, 'query': data.cases[key]['query']})
    demo = next(x for x in run['examples'] if x['query'] == 'shelter')
    if demo['total_matches'] != 129 or demo['ranked_card_ids'][0] != '0821':
        raise ValueError('Native run did not reproduce the reference shelter walkthrough.')
    title = next(c['title'] for c in data.cards if c['id'] == '0821')
    plan = {'cases': cases, 'colds': args.cold, 'warms': args.warm,
            'warmWalkthroughs': args.warm, 'walkthrough': {'id': 'walkthrough-shelter', 'query': 'shelter', 'title': title}}
    (work / 'plan.json').write_text(json.dumps(plan), encoding='utf-8')
    libraries = [jar, jar.parent / 'uiautomator.jar', jar.parent / 'optional/android.test.base.jar']
    subprocess.run([javac, '--release', '11', '-cp', os.pathsep.join(str(p) for p in libraries),
                    '-d', work, HERE / 'KeywordUiProbe.java'], check=True)
    probe = work / 'ui.jar'
    subprocess.run([d8, *(arg for lib in libraries for arg in ('--lib', lib)), '--min-api', '31',
                    '--output', probe, *sorted(work.rglob('*.class'))], check=True)
    remote = shell('mktemp', '-d', '/data/local/tmp/posa-ui-XXXXXXXX')
    if not re.fullmatch(r'/data/local/tmp/posa-ui-[a-zA-Z0-9]{8}', remote):
        raise ValueError('Unexpected device temporary directory.')
    try:
        for file in [probe, work / 'plan.json']:
            subprocess.run([*conn, 'push', file, remote + '/' + file.name], check=True, stdout=subprocess.DEVNULL)
        shell('chmod', '0444', remote + '/ui.jar')
        result = subprocess.run([*conn, 'shell', 'uiautomator', 'runtest', remote + '/ui.jar', '-s',
                                '-c', 'posa.benchmark.KeywordUiProbe', '-e', 'input', remote + '/plan.json',
                                '-e', 'evidencePath', remote + '/evidence.json'], capture_output=True, text=True,
                                timeout=60 + 10 * (2 * args.warm + args.cold))
        if result.returncode or 'OK (1 test)' not in result.stdout + result.stderr:
            # Report only the UI test failure, keeping unrelated Android output private.
            reason = next((line for line in (result.stdout + result.stderr).splitlines()
                           if 'AssertionError:' in line or 'Exception:' in line or 'Error:' in line), 'UI test failed.')
            raise RuntimeError(reason[:400])
        if shell('ls', remote).splitlines().count('evidence.json') != 1:
            raise RuntimeError('UI test completed without writing measurement evidence.')
        evidence = json.loads(shell('cat', remote + '/evidence.json'))
        pid = shell('pidof', APP)
        rss = subprocess.run([*conn, 'shell', 'run-as', APP, 'cat', '/proc/' + pid + '/status'],
                             capture_output=True, text=True) if pid.isdecimal() else None
        mem = re.search(r'^VmHWM:\s+(\d+) kB', rss.stdout, re.MULTILINE) if rss and not rss.returncode else None
        if mem:
            evidence['app_process_high_water_rss_bytes'] = 1024 * int(mem.group(1))
        evidence['memory_scope'] = 'VmHWM of final POSA Activity process from launch through warm samples and shelter.'
    finally:
        subprocess.run([*conn, 'shell', 'rm', '-rf', remote], check=True, stdout=subprocess.DEVNULL)
    evidence['walkthrough'] = {'query': 'shelter', 'result_count': 129, 'first_card_id': '0821',
                               'first_visible_title': title, 'samples': evidence['walkthrough']}
    return evidence


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run', type=Path, required=True, help='raw full native keyword run from this device')
    parser.add_argument('--output', type=Path, required=True, help='new supplemental UI timing series')
    parser.add_argument('--serial', help='select a particular ADB device; defaults to the connected USB device')
    parser.add_argument('--cold', type=int, default=5)
    parser.add_argument('--warm', type=int, default=20)
    args = parser.parse_args()
    if args.cold < 1 or args.warm < 1 or args.output.exists():
        parser.error('Provide a new output path and positive cold/warm counts.')
    run = json.loads(args.run.read_bytes())
    data = load_manifest(OFFICIAL_MANIFEST)
    if run['inputs'] != data.hashes or run['dataset_edition'] != data.edition:
        parser.error('Expected a raw run on the official frozen suite.')
    try:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = collect(run, data, args, Path(tmp))
        evidence.update(scope='native_ui', run_sha256=digest(run), procedure=PROCEDURE,
                        source_sha256={p: hashlib.sha256((HERE / p).read_bytes()).hexdigest()
                                       for p in ('KeywordUiProbe.java', 'ui.py')})
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open('x', encoding='utf-8') as out:
            out.write(json.dumps(evidence, indent=2, allow_nan=False) + '\n')
        print(f'Wrote {len(evidence["samples"])} scored UI timings and {args.warm} positive walkthroughs.')
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
        parser.exit(1, f'UI benchmark failed: {exc}\n')


if __name__ == '__main__':
    main()
