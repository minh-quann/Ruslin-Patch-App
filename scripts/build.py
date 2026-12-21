#!/usr/bin/env python3
"""Build the four-app Morphe bundle locally, without contacting GitHub or modifying app sources.

Uses a locally installed Morphe Desktop API and cached Kotlin compiler. Patch namespaces and
extension resource paths are isolated in generated sources; each app keeps its own runtime ABI.
"""
import argparse, hashlib, json, os, re, shutil, subprocess, sys
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
ROOT = Path(__file__).resolve().parents[1]
CACHE = Path.home()/'.gradle/caches/modules-2/files-2.1'
APPS = ('tiktok','facebook','instagram','messenger')

def artifact(group, name, version=None):
    root=CACHE/group/name
    versions=[root/version] if version else sorted(root.iterdir(),key=lambda p:tuple(map(int,re.findall(r'\d+',p.name))),reverse=True)
    for directory in versions:
        files=[p for p in directory.glob('*/*.jar') if not p.name.endswith(('-sources.jar','-javadoc.jar'))]
        if files:return files[0]
    raise RuntimeError(f'Missing cached dependency {group}:{name}:{version}')

def run(args, cwd=None):
    subprocess.run(list(map(str,args)),cwd=cwd,check=True)

def jar_tree(source, dest):
    with ZipFile(dest,'w',ZIP_DEFLATED) as z:
        for p in sorted(source.rglob('*')):
            if p.is_file():z.write(p,p.relative_to(source).as_posix())

def patch_sources(app, output):
    source=ROOT/'apps'/app/'patches/src/main/kotlin'
    generated=output/'sources'/app
    generated.mkdir(parents=True,exist_ok=True)
    result=[]
    for p in sorted(source.rglob('*.kt')):
        if p.name == 'PatchListGenerator.kt': continue  # Upstream release tooling, not runtime patches.
        text=p.read_text()
        if app == 'tiktok':
            if p.name == 'BytecodeUtils.kt':
                text=re.sub(r'context\(patchContext: BytecodePatchContext\)\s+internal fun Method.findMethodFromToString\(fieldName: String\) : MutableMethod \{.*?\n\}', '', text, flags=re.S)
            if p.name == 'CheckedInstructions.kt':
                text=text.replace('patcherAddInstructions(smali)', 'patcherAddInstructions(0, smali)')
        for old,new in [('app.morphe.patches',f'app.buwin.bundle.{app}.patches'),('app.morphe.util',f'app.buwin.bundle.{app}.util')]:
            text=text.replace(old,new).replace(old.replace('.','/'),new.replace('.','/'))
        # Every app's shared.mpe is a separate ZIP entry. Runtime class names remain original:
        # Facebook and TikTok never inject each other's shared runtime into the same target.
        text=text.replace('"extensions/',f'"extensions/{app}/')
        target=generated/p.relative_to(source);target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text);result.append(target)
    return result

def select_features(classes, out, desktop, sdk):
    """Shrink the curated catalogs. D8 and desktop use the same result."""
    roots = [classes / 'app/buwin/bundle' / app for app in ('tiktok', 'facebook', 'instagram')]
    roots.append(classes / 'app/hushmessenger/patches')
    programs = [root for root in roots if root.is_dir()]
    if not programs:
        return
    source = out / 'feature-input.jar'
    selected = out / 'feature-classes.jar'
    with ZipFile(source, 'w', ZIP_DEFLATED) as archive:
        for root in programs:
            for file in sorted(root.rglob('*.class')):
                archive.write(file, file.relative_to(classes).as_posix())
    run(['java', '-Xmx3g', '-cp', sdk / 'build-tools/37.0.0/lib/d8.jar',
         'com.android.tools.r8.R8', '--classfile', '--release', '--lib', desktop,
         '--pg-conf', ROOT / 'scripts/selected-patches.pro', '--output', selected, source])
    with ZipFile(selected) as archive:
        for root in programs:
            if not any(name.startswith(root.relative_to(classes).as_posix() + '/') for name in archive.namelist()):
                raise RuntimeError('No selected patches for ' + root.name)
            shutil.rmtree(root)
        for name in archive.namelist():
            if name.endswith('.class'):
                archive.extract(name, classes)

def compile_patches(apps, out, desktop, android):
    compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.10')
    annotations=artifact('org.jetbrains','annotations','26.1.0')
    gson=artifact('com.google.code.gson','gson')
    kxml=artifact('net.sf.kxml','kxml2','2.3.0')
    classes=out/'classes';classes.mkdir(parents=True,exist_ok=True)
    stub=out/'stubs';stub.mkdir(exist_ok=True)
    sources={}
    for app in apps:
        for p in (ROOT/'apps'/app/'patches/stub/src/main/java').rglob('*.java'):
            rel=p.relative_to(ROOT/'apps'/app/'patches/stub/src/main/java')
            content=p.read_bytes()
            # Stubs are compiler-only. One app may provide a narrower definition of the same Android type.
            sources.setdefault(rel,content)
    if sources:
        for rel,data in sources.items():
            p=stub/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
        run(['javac','-encoding','UTF-8','-source','17','-target','17','-cp',os.pathsep.join(map(str,[android,desktop])),'-d',stub,*stub.rglob('*.java')])
    for app in apps:
        src=patch_sources(app,out)
        args=out/(app+'-sources.txt');args.write_text('\n'.join('"'+str(p)+'"' for p in src))
        print(f'Compile {app}: {len(src)} Kotlin files',flush=True)
        run(['java','-Xmx4g','-cp',os.pathsep.join(map(str,[compiler,desktop,annotations])),
             'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
             '-module-name','buwin_'+app,'-classpath',os.pathsep.join(map(str,[android,kxml,desktop,gson,stub])),
             '-d',classes,'@'+str(args)])
    select_features(classes, out, desktop, android.parents[2])
    with ZipFile(gson) as z:
        for name in z.namelist():
            if name.endswith('.class') and name.startswith('com/google/gson/'):
                p=classes/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(z.read(name))
    return classes

def patch_fingerprint(apps):
    digest=hashlib.sha256(Path(__file__).read_bytes())
    digest.update((ROOT/'scripts/selected-patches.pro').read_bytes())
    for app in apps:
        digest.update(app.encode()+b'\0')
        for p in sorted((ROOT/'apps'/app/'patches/src/main/kotlin').rglob('*.kt')):
            digest.update(p.relative_to(ROOT).as_posix().encode()+b'\0'+p.read_bytes())
    return digest.hexdigest()

def class_fingerprint(classes):
    digest=hashlib.sha256()
    for p in sorted(classes.rglob('*')):
        if p.is_file():digest.update(p.relative_to(classes).as_posix().encode()+b'\0'+p.read_bytes())
    return digest.hexdigest()

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--apps',nargs='+',choices=APPS,default=list(APPS))
    p.add_argument('--desktop-jar',type=Path,default=Path.home()/'.local/share/morphe-desktop/morphe-desktop.jar')
    p.add_argument('--patches-only',action='store_true')
    p.add_argument('--skip-patches',action='store_true')
    p.add_argument('--reuse-extensions',nargs='+',choices=APPS,default=[],
                   help='Carry unchanged runtime DEX from the installed local bundle')
    p.add_argument('--output',type=Path,default=ROOT/'build')
    args=p.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=True)
    sdk=Path(os.environ.get('ANDROID_HOME',str(Path.home()/'Android/Sdk')))
    android=sdk/'platforms/android-37.0/android.jar'
    classes=out/'classes'
    receipt=out/'patch-compile.json'
    if not args.skip_patches:
        receipt.unlink(missing_ok=True)
        if classes.exists():shutil.rmtree(classes)
        classes=compile_patches(args.apps,out,args.desktop_jar,android)
        receipt.write_text(json.dumps({'inputs':patch_fingerprint(args.apps),'classes':class_fingerprint(classes)}))
    else:
        recorded=json.loads(receipt.read_text())
        if recorded!={'inputs':patch_fingerprint(args.apps),'classes':class_fingerprint(classes)}:
            raise SystemExit('Patch sources/classes changed: rerun without --skip-patches')
    if args.patches_only:
        jar_tree(classes,out/'patches-program.jar');return
    payloads={}
    for app in args.apps:
        project=ROOT/'apps'/app
        if app in args.reuse_extensions:
            base = ROOT / 'dist/Buwin-Patch-App.mpp'
            expected = base.with_suffix('.mpp.sha256').read_text().split()[0]
            if hashlib.sha256(base.read_bytes()).hexdigest() != expected:
                raise RuntimeError('Existing bundle checksum failed')
            with ZipFile(base) as previous:
                for part in ([app] if app == 'messenger' else [app, 'shared']):
                    key = f'extensions/{app}/{part}.mpe'
                    payloads[key] = previous.read(key)
                    if not payloads[key].startswith(b'dex\n'):
                        raise RuntimeError('Invalid extension: ' + key)
            continue
        run([sys.executable,project/'scripts/build-local-extension.py','--android-platform','android-37.0'],cwd=project)
        target=project/f'extensions/{app}/build/local-extension'
        payloads[f'extensions/{app}/{app}.mpe']=(target/'classes.dex').read_bytes()
        if app in ('facebook','instagram'):payloads[f'extensions/{app}/shared.mpe']=(target/'shared.dex').read_bytes()
        if app=='tiktok':
            # The TikTok local builder emits a self-contained runtime (including shared classes).
            # Its shared extension dependency must still exist, so compile that same source alone.
            shared=out/'tiktok-shared';shared.mkdir(exist_ok=True)
            android=sdk/'platforms/android-37.0/android.jar'
            sources=list((project/'extensions/shared/library/src/main/java').rglob('*.java'))
            run(['javac','-encoding','UTF-8','-source','17','-target','17','-cp',os.pathsep.join(map(str,[android,artifact('androidx.annotation','annotation-jvm')])),'-d',shared,*sources])
            jar_tree(shared,out/'tiktok-shared.jar')
            dex=out/'tiktok-shared-dex';dex.mkdir(exist_ok=True)
            run([sdk/'build-tools/37.0.0/d8','--release','--min-api','23','--lib',android,'--output',dex,out/'tiktok-shared.jar'])
            payloads['extensions/tiktok/shared.mpe']=(dex/'classes.dex').read_bytes()
    # Extension resources carry distinct upstream names; conflicting resources are an error.
    for app in args.apps:
        for resource in (ROOT/'apps'/app).rglob('src/main/resources'):
            if '/build/' in str(resource):continue
            for source in resource.rglob('*'):
                if not source.is_file():continue
                name=source.relative_to(resource).as_posix();data=source.read_bytes()
                if name in payloads and payloads[name]!=data:raise RuntimeError('Resource collision: '+name)
                payloads[name]=data
                for old, new in [('app/morphe/patches', f'app/buwin/bundle/{app}/patches'),
                                 ('app/morphe/util', f'app/buwin/bundle/{app}/util')]:
                    if old in name:
                        payloads[name.replace(old, new)] = data
    program=out/'patches-program.jar';jar_tree(classes,program)
    dex=out/'patch-dex';dex.mkdir(exist_ok=True)
    for stale in dex.glob('*.dex'):stale.unlink()
    run([sdk/'build-tools/37.0.0/d8','--release','--min-api','26','--lib',android,
         '--classpath',args.desktop_jar,'--output',dex,program])
    dexes=list(dex.glob('*.dex'))
    if len(dexes)!=1:raise RuntimeError('The bundle needs exactly one classes.dex')
    payloads['classes.dex']=dexes[0].read_bytes()
    payloads['buwin/upstreams.lock.json']=(ROOT/'upstreams.lock.json').read_bytes()
    for app in args.apps:
        for notice in ('LICENSE','NOTICE'):
            source=ROOT/'apps'/app/notice
            if source.is_file():payloads[f'buwin/licenses/{app}/{notice}']=source.read_bytes()
    commit=subprocess.check_output(['git','-C',str(ROOT),'rev-parse','HEAD'],text=True).strip()
    from identity import canonical_inputs, manifest_bytes
    identity=canonical_inputs(args.desktop_jar,sdk)
    payloads['buwin/canonical-inputs.json']=(json.dumps(identity,sort_keys=True,indent=2)+'\n').encode()
    payloads['META-INF/MANIFEST.MF']=manifest_bytes({
        'Manifest-Version':'1.0','Name':'Ruslin','Version':'0.1.1-local','Timestamp':'0',
        'Description':'Ruslin patches for ' + ', '.join(app.capitalize() for app in args.apps),
        'Author':'Ruslin and upstream contributors','License':'GPL-3.0; see bundled notices',
        'Patcher-Version':'2.0.1','Ruslin-Source-Commit':commit,
        'HushGram-Build-Identity':identity['id'],'Ruslin-Build-Kind':'local-monorepo'})
    dist=ROOT/'dist'
    dist.mkdir(exist_ok=True)
    published=dist/'Buwin-Patch-App.mpp'
    bundle=dist/'.Buwin-Patch-App.building'
    with ZipFile(bundle,'w',ZIP_DEFLATED) as z:
        for source in sorted(classes.rglob('*')):
            if source.is_file():z.write(source,source.relative_to(classes).as_posix())
        for name,data in sorted(payloads.items()):z.writestr(name,data)
    with ZipFile(bundle) as z:
        if z.testzip() is not None:raise RuntimeError('ZIP verification failed')
        if len(z.namelist())!=len(set(z.namelist())):raise RuntimeError('Duplicate ZIP entry')
    digest=hashlib.sha256(bundle.read_bytes()).hexdigest()
    bundle.replace(published)
    checksum=dist/'.Buwin-Patch-App.sha256.building'
    checksum.write_text(f'{digest}  {published.name}\n')
    checksum.replace(dist/'Buwin-Patch-App.mpp.sha256')
    print('Bundle:',published)
    print('SHA256:',digest)
if __name__=='__main__':main()
