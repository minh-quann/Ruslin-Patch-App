#!/usr/bin/env python3
"""Package the Facebook/Instagram SSO fix into an existing five-app bundle.

Build both extensions and scripts/build.py --apps facebook instagram --patches-only
into --patch-classes first. Unmodified app payloads and patch class bytes are verified.
"""
import argparse, hashlib, json, subprocess
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from build import run, jar_tree
from identity import canonical_inputs, manifest_bytes

ROOT = Path(__file__).resolve().parents[1]
SCOPES = ('app/buwin/bundle/facebook/', 'app/buwin/bundle/instagram/')

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--base', type=Path, required=True)
    p.add_argument('--patch-classes', type=Path, required=True)
    p.add_argument('--output', type=Path, required=True)
    p.add_argument('--work', type=Path, required=True)
    args = p.parse_args()
    if args.base.resolve() == args.output.resolve():
        p.error('Base and output must be different files')
    commit = subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', 'HEAD'], text=True).strip()
    parent = subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', 'HEAD^'], text=True).strip()
    args.work.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.base) as base:
        headers = dict(line.split(': ', 1) for line in base.read('META-INF/MANIFEST.MF')
            .decode().replace('\r\n ', '').splitlines() if ': ' in line)
        base_commit = headers.get('Ruslin-Source-Commit', '')
        if not base_commit or subprocess.run(['git', '-C', str(ROOT), 'merge-base', '--is-ancestor', base_commit, commit],
                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode != 0:
            raise ValueError('Base source revision is not an ancestor of this build')
        payloads = {name: base.read(name) for name in base.namelist()}
        for name in list(payloads):
            if name.endswith('.class') and name.startswith(SCOPES): del payloads[name]
        for source in args.patch_classes.rglob('*'):
            if not source.is_file(): continue
            name = source.relative_to(args.patch_classes).as_posix()
            if name.endswith('.class') and not (name.startswith(SCOPES) or name.startswith('com/google/gson/')):
                raise ValueError('Unexpected compiled class: '+name)
            payloads[name] = source.read_bytes()
        program = args.work/'patches.jar'
        with ZipFile(program, 'w', ZIP_DEFLATED) as z:
            for name, data in payloads.items():
                if name.endswith('.class') or name.startswith('META-INF/') and name.endswith('.kotlin_module'):
                    z.writestr(name, data)
        sdk = Path.home()/'Android/Sdk'
        dex = args.work/'patch-dex'
        dex.mkdir(exist_ok=True)
        for stale in dex.glob('*.dex'): stale.unlink()
        run([sdk/'build-tools/37.0.0/d8', '--release', '--min-api', '26',
             '--lib', sdk/'platforms/android-37.0/android.jar',
             '--classpath', Path.home()/'.local/share/morphe-desktop/morphe-desktop.jar',
             '--output', dex, program])
        if len(list(dex.glob('*.dex'))) != 1: raise ValueError('Expected single patch DEX')
        payloads['classes.dex'] = (dex/'classes.dex').read_bytes()
        for app in ('facebook', 'instagram'):
            extension = ROOT/f'apps/{app}/extensions/{app}/build/local-extension'
            for name, file in [(app+'.mpe','classes.dex'), ('shared.mpe','shared.dex')]:
                data = (extension/file).read_bytes()
                if not data.startswith(b'dex\n'): raise ValueError('Invalid DEX: '+file)
                payloads[f'extensions/{app}/{name}'] = data
        identity = canonical_inputs()
        payloads['buwin/canonical-inputs.json'] = (json.dumps(identity, sort_keys=True, indent=2)+'\n').encode()
        headers.update({'Ruslin-Source-Commit':commit, 'HushGram-Build-Identity':identity['id'],
                        'Ruslin-SSO-Fix':'same-key-facebook-instagram-first-party'})
        payloads['META-INF/MANIFEST.MF'] = manifest_bytes(headers)
        verified = 0
        for name in base.namelist():
            unchanged = any(name.startswith('extensions/'+app+'/') for app in ('tiktok','messenger','telegram'))
            unchanged |= name.endswith('.class') and not name.startswith(SCOPES)
            if unchanged:
                if payloads[name] != base.read(name): raise ValueError('Unexpected changed payload: '+name)
                verified += 1
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, 'w', ZIP_DEFLATED) as out:
        for name, data in sorted(payloads.items()): out.writestr(name, data)
    with ZipFile(args.output) as out:
        if out.testzip() or len(out.namelist()) != len(set(out.namelist())): raise ValueError('Invalid output ZIP')
    print('Unchanged other-app payloads and patch classes:', verified)
    print('Bundle:', args.output)
    print('SHA256:', hashlib.sha256(args.output.read_bytes()).hexdigest())

if __name__ == '__main__': main()
