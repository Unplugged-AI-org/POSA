"""Run the released Android keyword engine on one ADB-connected device."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from urllib.request import urlopen
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
BENCH = HERE.parent
sys.path.insert(0, str(BENCH))
from score import score_run
from suite import OFFICIAL_MANIFEST, load_manifest

APK = 'posa-0.1.0-preview.2-debug.apk'
DOWNLOAD = 'https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.2/' + APK
APK_SHA256 = '7c3191479d9b5f6b01a6e0564b59c67b59db367f0e8f77ad0f781e61fe010052'
REVISION = 'ddf1378abf346fc5404f0661b2de69fae46619a3'
DEMOS = ('shelter', 'Where should I pitch camp tonight?', 'xylophonicquasar')


def stdout(command, **options):
    return subprocess.run(command, check=True, stdout=subprocess.PIPE, text=True, **options).stdout.strip()


def android_tools():
    if not (sdk := os.getenv('ANDROID_HOME') or os.getenv('ANDROID_SDK_ROOT')):
        raise ValueError('Set ANDROID_HOME to your Android SDK directory.')
    sdk = Path(sdk)
    windows = os.name == 'nt'
    jar = sdk / 'platforms/android-36/android.jar'
    d8 = sdk / 'build-tools/35.0.0' / ('d8.bat' if windows else 'd8')
    adb = sdk / 'platform-tools' / ('adb.exe' if windows else 'adb')
    java_home = os.getenv('JAVA_HOME')
    javac = Path(java_home) / 'bin' / ('javac.exe' if windows else 'javac') if java_home else shutil.which('javac')
    if not javac or not all(Path(x).is_file() for x in (javac, jar, d8, adb)):
        raise ValueError('Install JDK 17/21, SDK Platform 36, Build Tools 35.0.0 and Platform Tools. See benchmark/android/README.md.')
    return javac, jar, d8, adb


def run_art(apk, data, selected, requested_kind, work):
    javac, jar, d8, adb = android_tools()
    serial = selected or os.getenv('ANDROID_SERIAL') or stdout([adb, 'get-serialno'])
    conn = [adb, '-s', serial]
    if stdout([*conn, 'get-state']) != 'device':
        raise ValueError('Enable USB debugging and authorize this computer on the Android device.')
    api = int(stdout([*conn, 'shell', 'getprop', 'ro.build.version.sdk']))
    if api < 31:
        raise ValueError(f'The preview requires API 31 or later; this device reports API {api}.')
    emulator = (serial.startswith('emulator-') or
                any(stdout([*conn, 'shell', 'getprop', prop]) == '1' for prop in ('ro.kernel.qemu', 'ro.boot.qemu')))
    if emulator and requested_kind not in (None, 'emulator'):
        raise ValueError('ADB identifies this device as an emulator; check --kind and --serial.')
    kind = 'emulator' if emulator else (requested_kind or 'unknown')
    dex = work / 'probe.jar'
    subprocess.run([javac, '--release', '11', '-cp', jar, '-d', work, HERE / 'KeywordProbe.java'], check=True)
    subprocess.run([d8, '--lib', jar, '--min-api', '31', '--output', dex, work / 'KeywordProbe.class'], check=True)

    inputs = [{'id': case['id'], 'query': case['query']} for case in data.cases.values()]
    # Demo rows are consumed by position; they remain independent even when a custom suite uses the same ID.
    inputs.extend({'id': f'walkthrough-{i}', 'query': text} for i, text in enumerate(DEMOS))
    queries = work / 'queries.json'
    queries.write_text(json.dumps(inputs, ensure_ascii=False), encoding='utf-8')
    remote = stdout([*conn, 'shell', 'mktemp', '-d', '/data/local/tmp/posa-retrieval-XXXXXXXX'])
    if not re.fullmatch('/data/local/tmp/posa-retrieval-[a-zA-Z0-9]{8}', remote):
        raise ValueError('Android returned an unexpected temporary directory path.')
    try:
        for src, name in ((apk, 'preview.apk'), (dex, 'probe.jar'), (queries, 'queries.json')):
            subprocess.run([*conn, 'push', src, f'{remote}/{name}'], check=True, stdout=subprocess.DEVNULL)
        # Newer Android releases require dynamically loaded code to be read-only.
        stdout([*conn, 'shell', 'chmod', '0444', f'{remote}/preview.apk', f'{remote}/probe.jar'])
        captured = stdout([*conn, 'shell', f'CLASSPATH={remote}/probe.jar:{remote}/preview.apk',
                           'app_process', '/system/bin', 'KeywordProbe', f'{remote}/preview.apk', f'{remote}/queries.json'])
        output = json.loads(captured)
    finally:
        subprocess.run([*conn, 'shell', 'rm', '-rf', remote], check=True)
    return output, kind


def make_run(data, captured, kind, conditions):
    count = len(data.cases)
    rows = captured['rows']
    if len(rows) != count + len(DEMOS) or [r['id'] for r in rows[:count]] != list(data.cases):
        raise ValueError('Device output does not match the input queries.')
    predictions = [{'id': r['id'], 'ranked_card_ids': r['ranked_card_ids'], 'native_search_ms': r['elapsed_ms']}
                   for r in rows[:count]]
    examples = [{'query': query, 'total_matches': row['total_matches'], 'ranked_card_ids': row['ranked_card_ids']}
                for query, row in zip(DEMOS, rows[count:])]
    os_name = f"Android {captured['android_release']} (API {captured['api_level']})"
    metadata = {'device': f"{captured['manufacturer']} {captured['model']}",
                'kind': kind, 'os': os_name,
                'artifact': 'POSA 0.1.0-preview.2-debug (8) APK, loaded by ART app_process',
                'artifact_sha256': APK_SHA256, 'source_revision': REVISION,
                'conditions': 'Android shell process. Timed FieldGuide.search after catalog setup, including reflection dispatch. '
                              + (conditions or 'Network and power state were not recorded.')}
    native = {}
    if 'process_high_water_bytes' in captured:
        native = {'process_high_water_rss_bytes': captured['process_high_water_bytes'],
                  'rss_method': 'Linux /proc/self/status VmHWM for the entire ART process, including setup and all queries.'}
    result = {'schema_version': 1, 'method': 'keyword', 'dataset_edition': data.edition, 'inputs': data.hashes,
              'settings': {'id': 'FieldGuide.kt', 'revision': REVISION, 'runtime': 'Android Runtime (ART app_process)',
                           'no_match_rule': 'empty unless every non-stopword matches'},
              'environment': {'platform': os_name, 'processor': captured.get('processor') or captured['arch'],
                              'architecture': captured['arch']},
              'device_capture': metadata, 'measurements': {'native': native}, 'predictions': predictions,
              'examples': examples,
              'source_sha256': {f'android/{name}': hashlib.sha256((HERE / name).read_bytes()).hexdigest()
                                for name in ('run.py', 'KeywordProbe.java')}}
    if data.suite:
        result['suite'] = data.suite
    result['scores'] = score_run(result, data.cards, data.cases, data.hashes)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', help='ADB serial when more than one device is connected')
    parser.add_argument('--kind', choices=('physical', 'emulator', 'virtual', 'unknown'),
                        help='identify known physical or virtual hardware; Android emulators are detected automatically')
    parser.add_argument('--apk', type=Path, help='previously downloaded, checksum-verified official APK')
    parser.add_argument('--suite', type=Path, help='frozen custom suite using the same released catalog')
    parser.add_argument('--conditions', help='observed test conditions for this device')
    parser.add_argument('--output', type=Path, required=True, help='new raw ranked run JSON path')
    args = parser.parse_args()
    report = args.output.with_name(f'{args.output.stem}.device.json')
    try:
        if args.output.exists() or report.exists():
            raise ValueError('Choose a new output name for the ranked run and its .device.json report.')
        data = load_manifest(args.suite or OFFICIAL_MANIFEST)
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            apk = args.apk
            if apk is None:
                apk = work / APK
                with urlopen(DOWNLOAD, timeout=60) as source, apk.open('wb') as dest:
                    shutil.copyfileobj(source, dest)
            if hashlib.sha256(apk.read_bytes()).hexdigest() != APK_SHA256:
                raise ValueError('APK SHA-256 differs from the official v0.1.0-preview.2 release.')
            with ZipFile(apk) as package:
                asset = package.read('assets/cards/field-guide.json')
            if hashlib.sha256(asset).hexdigest() != data.hashes['corpus_sha256']:
                raise ValueError('This APK searches its embedded 808-card catalog; use a suite with the same corpus.')
            captured, kind = run_art(apk, data, args.serial, args.kind, work)
        result = make_run(data, captured, kind, args.conditions)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open('x', encoding='utf-8') as out:
            out.write(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + '\n')
        command = [sys.executable, BENCH / 'device.py', 'report', '--run', args.output, '--output', report]
        if args.suite:
            command.extend(['--suite', args.suite])
        subprocess.run(command, check=True)
        print(f'Ranked run: {args.output}\nDevice report: {report}')
    except (ValueError, OSError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f'Android benchmark failed: {exc}\n')


if __name__ == '__main__':
    main()
