#!/usr/bin/env python3
"""Offline liquid-glass JVM regressions using the same classes as the local DEX build.

Requires cached Robolectric 4.17, Android test runtimes for API 30/35/37, and the
Compose inputs used by build-local-extension.py. No Morphe Gradle plugin is needed.
"""
import argparse
import importlib.util
import os
from pathlib import Path
import re
import subprocess
import signal
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path.home() / '.gradle/caches/modules-2/files-2.1'


def run(args):
    proc = subprocess.Popen([str(arg) for arg in args], cwd=ROOT)
    limit = 90 if 'org.junit.runner.JUnitCore' in args else 240
    try:
        code = proc.wait(timeout=limit)
    except subprocess.TimeoutExpired:
        if 'org.junit.runner.JUnitCore' in args:
            proc.send_signal(signal.SIGQUIT)
            try:
                proc.wait(timeout=2)
            except subprocess.TimeoutExpired:
                pass
        proc.kill()
        proc.wait()
        raise SystemExit(f'{args[0]} exceeded {limit}s; see JVM dump above') from None
    if code:
        raise SystemExit(f'{args[0]} failed with exit code {code}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, default=Path(os.environ.get('ANDROID_HOME', str(Path.home() / 'Android/Sdk'))))
    parser.add_argument('--android-platform', default='android-37.0')
    parser.add_argument('--skip-build', action='store_true', help='Reuse the previously compiled extension.jar')
    args = parser.parse_args()
    output = ROOT / 'extensions/facebook/build/local-extension'
    if not args.skip_build:
        run(['python3', ROOT / 'scripts/build-local-extension.py', '--sdk', args.sdk,
             '--android-platform', args.android_platform])
    extension = output / 'extension.jar'
    if not extension.is_file():
        raise SystemExit('Build the local extension first (missing extension.jar)')
    work = ROOT / 'extensions/facebook/build/local-glass-tests'
    work.mkdir(parents=True, exist_ok=True)
    android = args.sdk / 'platforms' / args.android_platform / 'android.jar'
    spec = importlib.util.spec_from_file_location('glass', ROOT / 'scripts/glass-runtime.py')
    glass = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(glass)
    runtime = work / 'runtime'
    import shutil
    if runtime.exists():
        shutil.rmtree(runtime)
    runtime.mkdir()
    libraries = glass.inputs(runtime, android, run)
    groups = ['org.robolectric', 'junit', 'org.hamcrest', 'org.ow2.asm', 'com.google.guava',
              'com.google.errorprone', 'com.google.j2objc', 'org.jspecify', 'javax.inject',
              'org.bouncycastle', 'org.conscrypt', 'com.almworks.sqlite4java', 'com.ibm.icu',
              'com.google.auto.value', 'org.checkerframework', 'javax.annotation',
              'com.google.code.findbugs', 'androidx.test', 'androidx.test.espresso']
    tests = []
    for group in groups:
        for artifact in sorted((CACHE / group).glob('*')):
            if artifact.name == 'android-all':
                continue
            versions = [p for p in artifact.iterdir() if p.is_dir() and not re.search(r'alpha|beta|rc|SNAPSHOT', p.name)]
            if not versions:
                continue
            version = max(versions, key=lambda p: tuple(map(int, re.findall(r'\d+', p.name))))
            files = sorted(p for p in version.glob('*/*') if p.suffix in ('.jar', '.aar')
                           and not any(s in p.name for s in ('-sources', '-javadoc')))
            if not files:
                continue
            source = files[0]
            if source.suffix == '.aar':
                target = work / (group + '-' + artifact.name + '.jar')
                with ZipFile(source) as archive:
                    target.write_bytes(archive.read('classes.jar'))
                source = target
            tests.append(source)
    android_all = sorted((CACHE / 'org.robolectric/android-all/9-robolectric-4913185-2').glob('*/*.jar'))
    if not android_all:
        raise SystemExit('Missing cached Robolectric android-all')
    sources_root = ROOT / 'extensions/facebook/src/test/java'
    sources = [sources_root / name for name in (
        'app/morphe/extension/shared/SettingsContextRule.java',
        'app/morphe/extension/shared/settings/PauseForTests.java',
        'com/facebook/common/util/TriState.java',
        'com/facebook/navigation/tabbar/state/model/TabTag.java',
        'com/facebook/navigation/tabbar/state/model/NavigationConfig.java',
        'com/facebook/navigation/tabbar/ui/TabBarContainerLayout.java',
        'com/facebook/katana/activity/FbMainTabActivity.java',
        'com/facebook/katana/activity/FbMainTabActivityDelegate.java',
        'com/facebook/feed/tab/FeedTab.java',
        'com/facebook/notifications/tab/NotificationsTab.java',
        'com/facebook/video/videohome/tab/WatchTab.java',
        'androidx/viewpager/widget/ViewPager.java',
        'androidx/recyclerview/widget/RecyclerView.java',
        'com/facebook/litho/ComponentHost.java',
        'X/MatrixShade.java',
        'app/morphe/extension/facebook/navigation/StartTabRouteForTests.java',
        'app/morphe/extension/facebook/navigation/NativeGlassViewportTest.java',
        'app/morphe/extension/facebook/navigation/NativeGlassBarTest.java',
        'app/morphe/extension/facebook/navigation/NativeTabArtworkTest.java',
        'app/morphe/extension/facebook/navigation/NativeGlassBackdropTest.java',
        'app/morphe/extension/facebook/settings/LiquidGlassPreferencesTest.java',
        'app/morphe/extension/facebook/navigation/NativeGlassHostTest.java',
        'app/morphe/extension/facebook/navigation/NativeGlassTouchDispatcherTest.java',
        'app/morphe/extension/facebook/navigation/BottomTabBarTest.java',
        'app/morphe/extension/facebook/navigation/TabBarScrollAwayTest.java',
        'app/morphe/extension/facebook/navigation/TranslucentBarsForTests.java',
        'app/morphe/extension/facebook/navigation/TranslucentBarsTest.java')]
    classes = work / 'classes'
    classes.mkdir(exist_ok=True)
    compile_cp = os.pathsep.join(map(str, [android, extension, *libraries, *tests]))
    run(['javac', '-encoding', 'UTF-8', '-source', '17', '-target', '17', '-cp', compile_cp,
         '-d', classes, *sources])
    # Match the native obfuscated wrapper name from the APK without adding any
    # test-only branch to production. Rewrite the UTF8 constant length as well.
    old, new = b'X/MatrixShade', b'X/1QZ'
    import struct
    for compiled in classes.rglob('*.class'):
        data = compiled.read_bytes()
        # Replace a complete CONSTANT_Utf8 payload, adjusting its u2 length.
        marker = struct.pack('>H', len(old)) + old
        data = data.replace(marker, struct.pack('>H', len(new)) + new)
        compiled.write_bytes(data)
    (classes / 'X/MatrixShade.class').rename(classes / 'X/1QZ.class')
    cp = os.pathsep.join(map(str, [classes, extension, *libraries, *tests, *android_all]))
    sdk_jars = work / 'sdk-jars'
    sdk_jars.mkdir(exist_ok=True)
    for jar in (Path.home() / '.m2/repository/org/robolectric/android-all-instrumented').glob('*/*.jar'):
        target = sdk_jars / jar.name
        if not target.exists(): target.symlink_to(jar)
    run(['java', '-Xmx2g', '--enable-native-access=ALL-UNNAMED',
         '--add-opens=java.base/java.lang=ALL-UNNAMED', '--add-opens=java.base/java.util=ALL-UNNAMED',
         '--add-opens=java.base/java.io=ALL-UNNAMED', '--add-opens=java.base/jdk.internal.access=ALL-UNNAMED',
         '-Drobolectric.offline=true', '-Drobolectric.dependency.dir=' + str(sdk_jars),
         '-cp', cp, 'org.junit.runner.JUnitCore',
         *['app.morphe.extension.facebook.navigation.' + name for name in (
             'NativeGlassBarTest', 'NativeTabArtworkTest', 'NativeGlassViewportTest', 'NativeGlassHostTest', 'NativeGlassBackdropTest', 'NativeGlassTouchDispatcherTest', 'BottomTabBarTest', 'TabBarScrollAwayTest', 'TranslucentBarsTest')],
         'app.morphe.extension.facebook.settings.LiquidGlassPreferencesTest'])


if __name__ == '__main__':
    main()
