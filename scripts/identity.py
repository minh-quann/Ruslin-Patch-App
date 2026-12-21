"""Record real monorepo inputs using the identity schema expected by Instagram's runtime.

This is a Ruslin local build record, not an upstream HushGram release attestation.
"""
import hashlib,json,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]

def digest_files(paths):
    digest=hashlib.sha256()
    for name,path in sorted(paths,key=lambda pair:pair[0]):
        digest.update(name.encode()+b'\0');digest.update(hashlib.sha256(path.read_bytes()).digest())
    return digest.hexdigest()

def canonical_inputs(desktop=None, sdk=None):
    source=[];catalog=[]
    sdk=Path(sdk) if sdk else Path.home()/'Android/Sdk'
    desktop=Path(desktop) if desktop else Path.home()/'.local/share/morphe-desktop/morphe-desktop.jar'
    for app in ('tiktok','facebook','instagram','messenger','telegram'):
        project=ROOT/'apps'/app
        for prefix in ('patches/src/main','extensions'):
            for p in (project/prefix).rglob('*'):
                if not p.is_file() or '/build/' in str(p) or '/src/test/' in str(p) or '/src/androidTest/' in str(p):continue
                source.append((p.relative_to(ROOT).as_posix(),p))
        catalog.append((app,project/'patches-list.json'))
        for name in ('build-local-extension.py','glass-runtime.py'):
            p=project/'scripts'/name
            if p.is_file():source.append((p.relative_to(ROOT).as_posix(),p))
    for p in (ROOT/'scripts').glob('*'):
        if p.is_file():source.append((p.relative_to(ROOT).as_posix(),p))
    for p in sorted((ROOT/'shared').rglob('*')):
        if p.is_file(): source.append((p.relative_to(ROOT).as_posix(),p))
    # The custom Messenger patch is part of the catalog inputs as well as production source.
    catalog.append(('buwin-messenger-liquid-glass',ROOT/'apps/messenger/patches/src/main/kotlin/app/hushmessenger/patches/controls/LiquidGlassPatch.kt'))
    from build import artifact
    toolchain=[('desktop',desktop),
        ('android-api-37',sdk/'platforms/android-37.0/android.jar'),
        ('d8-r8',sdk/'build-tools/37.0.0/lib/d8.jar'),
        ('kotlin-compiler',artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.10')),
        ('compose-compiler',artifact('org.jetbrains.kotlin','kotlin-compose-compiler-plugin-embeddable','2.4.10'))]
    record={'schemaVersion':1,'sourceSha256':digest_files(source),'catalogSha256':digest_files(catalog),'toolchainSha256':digest_files(toolchain)}
    text='hushgram-production-inputs-v1\n'+''.join(k+':'+record[k+'Sha256']+'\n' for k in ('source','catalog','toolchain'))
    record['id']='hg1:'+hashlib.sha256(text.encode()).hexdigest()
    return record

def manifest_bytes(headers):
    lines=[]
    for key,value in headers.items():
        line=(key+': '+str(value)).encode('utf8')
        while len(line)>70:
            at=70
            while line[at]&0xc0==0x80:at-=1
            lines.append(line[:at]);line=b' '+line[at:]
        lines.append(line)
    return b'\r\n'.join(lines)+b'\r\n\r\n'
