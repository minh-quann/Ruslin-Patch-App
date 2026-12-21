#!/usr/bin/env python3
"""Add the keyboard to an existing Ruslin MPP without recompiling the other apps."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED

from identity import manifest_bytes

ROOT = Path(__file__).resolve().parents[1]
KEYBOARD = ROOT / 'apps/keyboard/viettype-patches'
TOOLS = KEYBOARD.parent / 'tools'
sys.path.insert(0, str(KEYBOARD / 'scripts'))
from add_glass_tile import add_glass_tile


def run(*args):
    subprocess.run(list(map(str, args)), check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=ROOT / 'build/Buwin-Patch-App-base-0.1.1-local.mpp')
    parser.add_argument('--output', type=Path, default=ROOT / 'dist/Buwin-Patch-App.mpp')
    parser.add_argument('--version', default='0.1.23-local')
    args = parser.parse_args()
    if args.base.resolve() == args.output.resolve():
        parser.error('The base and output must be different files')
    sdk = Path(os.environ.get('ANDROID_HOME', Path.home() / 'Android/Sdk'))
    android = sdk / 'platforms/android-34/android.jar'
    cli = TOOLS / 'morphe-cli.jar'
    core = ROOT / 'shared/glass-core/src/main/java'
    with TemporaryDirectory(prefix='buwin-keyboard-') as temporary, ZipFile(args.base) as base:
        work = Path(temporary)
        ext, patch, ext_dex, bundle_dex = (work / name for name in ('ext', 'patch', 'ext-dex', 'bundle-dex'))
        for directory in (ext, patch, ext_dex, bundle_dex):
            directory.mkdir()
        if any(name.startswith('vn/honor/patches/') for name in base.namelist()):
            parser.error('Use a base bundle that does not already contain the keyboard')
        run('javac', '-J-Xmx512m', '--release', '8', '-encoding', 'UTF-8', '-cp', android, '-d', ext,
            *sorted((KEYBOARD / 'src/extension').rglob('*.java')), *sorted(core.rglob('*.java')))
        run('javac', '-J-Xmx512m', '--release', '11', '-encoding', 'UTF-8', '-cp',
            os.pathsep.join(map(str, (cli, TOOLS / 'gson.jar'))), '-d', patch,
            *sorted((KEYBOARD / 'src/patch').rglob('*.java')))
        ext_jar, patch_jar = work / 'ext.jar', work / 'patch.jar'
        run('jar', 'cf', ext_jar, '-C', ext, '.')
        run('jar', 'cf', patch_jar, '-C', patch, '.')
        d8 = ('java', '-Xmx1024m', '-cp', TOOLS / 'r8.jar', 'com.android.tools.r8.D8', '--release')
        run(*d8, '--min-api', '24', '--lib', android, '--output', ext_dex, ext_jar)
        base_dex = work / 'base.dex'
        base_dex.write_bytes(base.read('classes.dex'))
        run(*d8, '--min-api', '26', '--lib', android, '--classpath', cli, '--output', bundle_dex,
            base_dex, patch_jar)
        if sorted(path.name for path in bundle_dex.glob('*.dex')) != ['classes.dex']:
            raise RuntimeError('The merged patch program must fit in one DEX')

        manifest = base.read('META-INF/MANIFEST.MF').decode()
        headers = dict(line.split(': ', 1) for line in manifest.replace('\r\n ', '').splitlines() if line)
        headers['Version'] = args.version
        headers['Description'] = headers['Description'] + ' and Ruslin Keyboard'
        paths = {p.relative_to(patch).as_posix(): p for p in patch.rglob('*.class')}
        for path in (KEYBOARD / 'resources').rglob('*'):
            if path.is_file():
                name = path.relative_to(KEYBOARD / 'resources').as_posix()
                if name in paths:
                    raise RuntimeError('Keyboard resource collision: ' + name)
                paths[name] = path
        setup_bundle = work / 'setup.hbc'
        setup_bundle.write_bytes(add_glass_tile(paths['hermes/setup.hbc'].read_bytes()))
        paths['hermes/setup.hbc'] = setup_bundle
        paths['extensions/viettype.dex'] = ext_dex / 'classes.dex'
        paths['buwin/licenses/keyboard/LICENSE'] = KEYBOARD / 'LICENSE'
        paths['buwin/licenses/keyboard/LICENSE-Kyant0'] = ROOT / 'shared/glass-core/LICENSE-Kyant0'
        replacements = {'META-INF/MANIFEST.MF', 'classes.dex'}
        if collisions := set(paths).intersection(base.namelist()):
            raise RuntimeError('Resource collision: ' + ', '.join(sorted(collisions)))
        args.output.parent.mkdir(parents=True, exist_ok=True)
        output = args.output.with_suffix('.tmp')
        try:
            with ZipFile(output, 'w', ZIP_DEFLATED) as merged:
                for name in base.namelist():
                    if name not in replacements:
                        merged.writestr(name, base.read(name))
                for name, path in sorted(paths.items()):
                    merged.write(path, name)
                merged.writestr('classes.dex', (bundle_dex / 'classes.dex').read_bytes())
                merged.writestr('META-INF/MANIFEST.MF', manifest_bytes(headers))
            with ZipFile(output) as merged:
                if merged.testzip() is not None:
                    raise RuntimeError('Invalid MPP ZIP')
            output.replace(args.output)
        finally:
            output.unlink(missing_ok=True)
    digest = hashlib.sha256(args.output.read_bytes()).hexdigest()
    args.output.with_suffix('.mpp.sha256').write_text(f'{digest}  {args.output.name}\n')
    print(args.output, digest)


if __name__ == '__main__':
    main()
