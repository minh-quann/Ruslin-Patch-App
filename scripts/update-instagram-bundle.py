#!/usr/bin/env python3
"""Replace compiled Instagram payloads in a five-app MPP, preserving other app payloads.

Run apps/instagram/scripts/build-local-extension.py first. This incremental path
requires the base bundle's source commit to match the parent of the current commit
(or the current commit during development). Full builds use scripts/build.py.
"""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from identity import canonical_inputs, manifest_bytes

ROOT = Path(__file__).resolve().parents[1]

def manifest(data):
    unfolded = data.decode('utf-8').replace('\r\n ', '').replace('\n ', '')
    return dict(line.split(': ', 1) for line in unfolded.splitlines() if ': ' in line)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if args.base.resolve() == args.output.resolve():
        parser.error('Write to a separate output before installing the bundle')
    commit = subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', 'HEAD'], text=True).strip()
    parent = subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', 'HEAD^'], text=True).strip()
    extension = ROOT/'apps/instagram/extensions/instagram/build/local-extension'
    replacements = {}
    for entry, filename in [('instagram.mpe', 'classes.dex'), ('shared.mpe', 'shared.dex')]:
        data = (extension/filename).read_bytes()
        if not data.startswith(b'dex\n'):
            raise ValueError('Not DEX: '+filename)
        replacements['extensions/instagram/'+entry] = data
    identity = canonical_inputs()
    replacements['buwin/canonical-inputs.json'] = (json.dumps(identity, sort_keys=True, indent=2)+'\n').encode()
    replacements['buwin/licenses/instagram/NOTICE'] = (ROOT/'apps/instagram/NOTICE').read_bytes()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.base) as original:
        headers = manifest(original.read('META-INF/MANIFEST.MF'))
        if headers.get('Ruslin-Source-Commit') not in (commit, parent):
            raise ValueError('Base source commit does not match this incremental source revision')
        if len(original.namelist()) != len(set(original.namelist())) or original.testzip():
            raise ValueError('Invalid base ZIP')
        headers.update({'Ruslin-Source-Commit': commit, 'HushGram-Build-Identity': identity['id'],
                        'Ruslin-Instagram-Renderer': 'facebook-liquid-glass',
                        'Ruslin-Instagram-Scroll-Default': 'SHRINK'})
        replacements['META-INF/MANIFEST.MF'] = manifest_bytes(headers)
        for entry in ('LICENSE', 'README.md', 'sources.sha256.json', 'mebieco.sha256.json'):
            path = ROOT/'apps/instagram/third-party/kyant0-backdrop'/entry
            if path.is_file():
                replacements['buwin/licenses/instagram/kyant0-backdrop/'+entry] = path.read_bytes()
        with ZipFile(args.output, 'w', ZIP_DEFLATED) as result:
            for name in original.namelist():
                result.writestr(name, replacements.pop(name, original.read(name)))
            for name, data in replacements.items():
                result.writestr(name, data)
    with ZipFile(args.base) as original, ZipFile(args.output) as result:
        if result.testzip() or len(result.namelist()) != len(set(result.namelist())):
            raise ValueError('Invalid output ZIP')
        unchanged = 0
        for name in original.namelist():
            if name == 'classes.dex' or name.endswith('.class') or any(name.startswith('extensions/'+app+'/')
                    for app in ('facebook', 'tiktok', 'messenger', 'telegram')):
                if original.read(name) != result.read(name):
                    raise ValueError('Unexpected change outside Instagram: '+name)
                unchanged += 1
    print('Verified unchanged patch classes/other app payloads:', unchanged)
    print('Bundle:', args.output)
    print('SHA256:', hashlib.sha256(args.output.read_bytes()).hexdigest())

if __name__ == '__main__':
    main()
