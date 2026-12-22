#!/usr/bin/env python3
"""Build the Facebook Java/Kotlin extension with javac, Compose and R8, optionally update a local MPP.
"""
import argparse
import copy
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import struct
import re
import tempfile
import importlib.util
from datetime import datetime, timezone
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]


def verify_host_callbacks(dex):
    if dex.read_bytes()[:4] != b'dex\n': raise ValueError('Missing compiled Messenger DEX')


def run(args):
    proc = subprocess.run([str(arg) for arg in args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        print("COMMAND FAILED:\n" + proc.stdout)
        raise subprocess.CalledProcessError(proc.returncode, " ".join(str(a) for a in args[:3]))


def jar_classes(directory, output):
    with ZipFile(output, 'w', ZIP_DEFLATED) as jar:
        for source in sorted(directory.rglob('*.class')):
            jar.write(source, source.relative_to(directory).as_posix())


def private_glass_function(data):
    """Separate Compose's Function1 before R8 from Facebook's public callback ABI.

    Facebook's Function1 extends an obfuscated marker, not our kotlin.Function.
    Sharing that interface breaks Kotlin's arity checks in the glass runtime.
    Only compiled Kotlin and bundled libraries pass through this transformation;
    Java callbacks continue implementing the host's original interface.
    """
    old = b'kotlin/jvm/functions/Function1'
    new = b'app/hushmessenger/extension/glass/abi/GlassFunction1'
    result = bytearray(data[:10])
    count = struct.unpack_from('>H', data, 8)[0]
    offset, index = 10, 1
    sizes = {3:4, 4:4, 5:8, 6:8, 7:2, 8:2, 9:4, 10:4, 11:4,
             12:4, 15:3, 16:2, 17:4, 18:4, 19:2, 20:2}
    while index < count:
        tag = data[offset]
        result.append(tag)
        offset += 1
        if tag == 1:
            length = struct.unpack_from('>H', data, offset)[0]
            value = data[offset+2:offset+2+length]
            # Do not rename Function10 ... Function19 or other prefix matches.
            value = re.sub(re.escape(old) + rb'(?![0-9])', new, value)
            result.extend(struct.pack('>H', len(value)))
            result.extend(value)
            offset += 2 + length
        else:
            size = sizes[tag]
            result.extend(data[offset:offset+size])
            offset += size
            if tag in (5, 6): index += 1
        index += 1
    result.extend(data[offset:])
    return bytes(result)


def glass_program_jar(source, destination, kotlin_classes=None):
    with ZipFile(source) as original, ZipFile(destination, 'w', ZIP_DEFLATED) as result:
        for name in original.namelist():
            value = original.read(name)
            if name.endswith('.class') and (kotlin_classes is None or name in kotlin_classes):
                value = private_glass_function(value)
                if name == 'kotlin/jvm/functions/Function1.class':
                    name = 'app/hushmessenger/extension/glass/abi/GlassFunction1.class'
            result.writestr(name, value)


def compile_kotlin(android, destination):
    """Compile native Compose before javac with the privately bundled Kotlin/runtime libraries."""
    sources = sorted((ROOT / 'extensions/messenger/src/main/kotlin').rglob('*.kt'))
    if not sources:
        return []
    artifacts = Path.home() / '.gradle/caches/modules-2/files-2.1'
    def cached(group, name, version=None):
        candidates = list((artifacts / group / name).glob((version or '*') + '/*/*.jar'))
        candidates = sorted(p for p in candidates if not p.name.endswith(('-sources.jar', '-javadoc.jar')))
        if not candidates:
            raise RuntimeError('Need cached Kotlin build dependency: ' + group + ':' + name)
        return candidates[-1]

    reviewed = artifacts / 'org.jetbrains.kotlin/kotlin-compiler-embeddable/2.4.21'
    version = '2.4.21' if reviewed.is_dir() else '2.4.10'
    compiler = cached('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', version)
    stdlib = cached('org.jetbrains.kotlin', 'kotlin-stdlib', version)
    annotations = cached('org.jetbrains', 'annotations', '26.1.0')
    android_annotations = cached('androidx.annotation', 'annotation-jvm')
    runtime = [compiler, stdlib, annotations]
    for group, name in [('org.jetbrains.kotlin', 'kotlin-script-runtime'),
                        ('org.jetbrains.kotlin', 'kotlin-reflect'),
                        ('org.jetbrains.intellij.deps', 'trove4j'),
                        ('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm')]:
        runtime.append(cached(group, name))
    spec = importlib.util.spec_from_file_location('glass_runtime', ROOT / 'scripts/glass-runtime.py')
    glass = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(glass)
    runtime_work = destination.parent / 'glass-runtime'
    if runtime_work.exists(): shutil.rmtree(runtime_work)
    runtime_work.mkdir()
    libraries = glass.inputs(runtime_work, android, run)
    sources += sorted((ROOT / 'extensions/messenger/src/glass/kotlin').rglob('*.kt'))
    core = ROOT.parents[1] / 'shared/glass-core/src/main/kotlin'
    if not core.is_dir(): raise RuntimeError('Missing monorepo shared/glass-core sources')
    sources += sorted(core.rglob('*.kt'))
    plugin = cached('org.jetbrains.kotlin', 'kotlin-compose-compiler-plugin-embeddable', version)
    run(['java', '-cp', os.pathsep.join(map(str, runtime)),
         'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
         '-jvm-target', '17', '-module-name', 'buwin_messenger_glass',
         '-Xjava-source-roots=' + ','.join(str(ROOT / path) for path in (
             'extensions/messenger/src/main/java', 'extensions/shared/library/src/main/java')),
         '-Xplugin=' + str(plugin),
         '-classpath', os.pathsep.join(map(str, [android, stdlib, annotations, android_annotations, *libraries])),
         '-d', destination, *sources])
    print('Compiled', len(sources), 'native Kotlin sources')
    return [stdlib, annotations, android_annotations, *libraries]


def update_cache(cache, dex):
    raise ValueError('Use the monorepo scripts/build.py to package Messenger with its patch classes')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, default=Path(os.environ.get(
        'ANDROID_HOME', str(Path.home() / 'Android/Sdk'))))
    parser.add_argument('--android-platform', default='android-36')
    parser.add_argument('--build-tools', default='37.0.0')
    parser.add_argument('--output', type=Path, default=ROOT / 'extensions/messenger/build/local-extension')
    parser.add_argument('--cache', type=Path, help='Local MPP to back up and update after compilation')
    args = parser.parse_args()
    android = args.sdk / 'platforms' / args.android_platform / 'android.jar'
    d8 = args.sdk / 'build-tools' / args.build_tools / 'd8'
    annotations = list((Path.home() / '.gradle/caches/modules-2/files-2.1/androidx.annotation/annotation-jvm').glob('*/*/*.jar'))
    annotations = sorted(p for p in annotations if not p.name.endswith(('-sources.jar', '-javadoc.jar')))
    if not android.is_file() or not d8.is_file() or not annotations:
        raise SystemExit('Need Android SDK platform/build-tools and cached androidx annotation-jvm')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='compile-', dir=output) as temporary:
        work = Path(temporary)
        classes = work / 'classes'
        classes.mkdir()
        generated = work / 'generated'
        notice_file = ROOT / 'NOTICE'
        notice_text = notice_file.read_text(encoding='utf-8') if notice_file.is_file() else ''
        escaped = []
        for ch in notice_text:
            if ch == '\\': escaped.append('\\\\')
            elif ch == '"': escaped.append('\\"')
            elif ch == '\n': escaped.append('\\n')
            elif ord(ch) < 0x20 or ord(ch) > 0x7e: escaped.append(f'\\u{ord(ch):04x}')
            else: escaped.append(ch)
        literal = ''.join(escaped)
        notice_dir = generated / 'app/hushmessenger/extension/settings'
        notice_dir.mkdir(parents=True, exist_ok=True)
        (notice_dir / 'LicenseNotice.java').write_text(
            f"package app.hushmessenger.extension.settings;\n\n"
            f"public final class LicenseNotice {{\n"
            f"    public static final String TEXT = \"{literal}\";\n"
            f"    private LicenseNotice() {{}}\n"
            f"}}\n", encoding='utf-8'
        )
        config = generated / 'app/hushmessenger/extension/BuildConfig.java'
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text('package app.hushmessenger.extension; public final class BuildConfig { public static final String VERSION_NAME = "0.1.0-local"; public static final boolean DEBUG = false; }')
        def compile_java(directories, destination, classpath):
            sources = sorted(p for directory in directories for p in (ROOT / directory if isinstance(directory, str) else directory).rglob('*.java'))
            if destination == classes:
                sources.append(ROOT / 'extensions/messenger/src/main/java/app/hushmessenger/extension/MessengerGlass.java')
                sources.append(ROOT / "extensions/messenger/src/main/java/app/hushmessenger/extension/FamilyLinks.java")
            source_list = work / (destination.name + '.txt')
            source_list.write_text('\n'.join('"' + str(p) + '"' for p in sources))
            run(['javac', '-encoding', 'UTF-8', '-source', '17', '-target', '17',
                 '-cp', os.pathsep.join(map(str, classpath)), '-d', destination, '@' + str(source_list)])
            print('Compiled', len(sources), 'Java sources into', destination.name)
        stubs_dir = work / 'stubs'
        stubs_dir.mkdir(exist_ok=True)
        stubs_sources = list((ROOT / 'extensions/messenger/src/stubs/java').rglob('*.java'))
        if stubs_sources:
            compile_java(['extensions/messenger/src/stubs/java'], stubs_dir, [android])
        kotlin_dependencies = compile_kotlin(android, classes)
        kotlin_classes = {p.relative_to(classes).as_posix() for p in classes.rglob('*.class')}
        compile_java(['extensions/messenger/src/main/java/app/hushmessenger/extension/navigation', 'extensions/messenger/src/ruslin/java'],
                     classes, [android, classes, annotations[-1], stubs_dir, *kotlin_dependencies])
        jar_classes(classes, work / 'extension.jar')
        # Match the two-payload patcher layout. Shared classes are library
        # dependencies of Facebook, not a second set of program definitions.
        # Otherwise independently desugared synthetic classes can collide when
        # the patcher merges shared.mpe first.
        messenger_input = work / 'messenger-extension.jar'
        with ZipFile(work / 'extension.jar') as original, ZipFile(messenger_input, 'w', ZIP_DEFLATED) as jar:
            for name in original.namelist():
                if not name.startswith('app/morphe/extension/shared/'):
                    jar.writestr(name, original.read(name))
        stubs_jar = work / 'messenger-stubs.jar'
        jar_classes(stubs_dir, stubs_jar)
        dex_directory = work / 'dex'
        dex_directory.mkdir()
        rules = work / 'glass-r8.pro'
        rules.write_text('''-keep class app.hushmessenger.extension.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-repackageclasses app.hushmessenger.extension.glass.runtime
-dontwarn org.jetbrains.annotations.**
-dontwarn org.intellij.lang.annotations.**
-dontwarn android.view.DisplayListCanvas
-dontwarn android.view.RenderNode
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
-dontwarn com.facebook.**

''')
        program = [p for p in kotlin_dependencies if p.parent.name == 'glass-runtime']
        isolated = work / 'isolated'
        isolated.mkdir()
        inputs = []
        for source in [messenger_input, *program]:
            destination = isolated / source.name
            glass_program_jar(source, destination,
                              kotlin_classes if source == messenger_input else None)
            inputs.append(destination)
        # Model only Facebook's stable public API. Its marker superclass has an
        # app-specific name, so no Kotlin marker dependency belongs in this stub.
        abi_source = work / 'host-abi-src/kotlin/jvm/functions/Function1.java'
        abi_source.parent.mkdir(parents=True)
        abi_source.write_text('package kotlin.jvm.functions; public interface Function1<P,R> { R invoke(P value); }')
        abi_classes = work / 'host-abi-classes'
        abi_classes.mkdir()
        run(['javac', '-source', '17', '-target', '17', '-d', abi_classes, abi_source])
        abi_jar = work / 'host-abi.jar'
        jar_classes(abi_classes, abi_jar)
        r8 = args.sdk / 'build-tools' / args.build_tools / 'lib/d8.jar'
        run(['java', '-Xmx5g', '-cp', r8, 'com.android.tools.r8.R8', '--release',
             '--min-api', '23', '--lib', android, '--lib', abi_jar, '--lib', stubs_jar,
             '--pg-conf', rules, '--output', dex_directory, *inputs])
        dexes = list(dex_directory.glob('*.dex'))
        if len(dexes) != 1:
            raise ValueError('Expected a single extension DEX')
        dex = output / 'classes.dex'
        shutil.copy2(dexes[0], dex)
        # Keep the exact pre-R8 classes for offline JVM regression tests.
        shutil.copy2(work / 'extension.jar', output / 'extension.jar')
        shutil.copy2(stubs_jar, output / 'messenger-stubs.jar')
        assert dex.read_bytes().startswith(b'dex\n')
        verify_host_callbacks(dex)
    print('DEX:', dex)
    print('SHA256:', hashlib.sha256(dex.read_bytes()).hexdigest())
    if args.cache:
        update_cache(args.cache.resolve(), dex)


if __name__ == '__main__':
    main()
