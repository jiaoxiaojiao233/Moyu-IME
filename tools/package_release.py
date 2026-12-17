"""Package a signed beta01 from committed assistant sources.

The unrelated, pre-existing probe workspace is deliberately never archived.
"""
from pathlib import Path
import argparse
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
os.chdir(ROOT)
ALLOWED_DIRTY = {
    'settings.gradle',
    'docs/00-project/CURRENT_STATUS.md',
    'docs/05-delivery/KNOWN_ISSUES.md',
    'docs/04-testing/PROBE.md',
}


def sha(file):
    digest = hashlib.sha256()
    with Path(file).open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def run(*args):
    return subprocess.run([str(a) for a in args], check=True, capture_output=True,
                          text=True, encoding='utf-8', errors='replace').stdout


def excluded(name):
    return name == 'probe' or name.startswith('probe/') or name == 'docs/04-testing/PROBE.md'


def require_committed_business():
    # -z avoids quoted or locale-dependent file names, including Windows Chinese paths.
    changed = set(run('git', 'diff', '--name-only', '-z', 'HEAD').split('\0'))
    changed.update(run('git', 'ls-files', '--others', '--exclude-standard', '-z').split('\0'))
    rejected = sorted(p for p in changed if p and p not in ALLOWED_DIRTY and not p.startswith('probe/'))
    if rejected:
        sys.exit('Commit business changes before packaging: ' + ', '.join(rejected))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', default='release/assistant-beta01')
    args = parser.parse_args()
    release = (ROOT / args.output).resolve()
    release_root = (ROOT / 'release').resolve()
    if not release.is_relative_to(release_root) or release == release_root:
        sys.exit('Output must be a version directory under release/')
    if release.parts[len(release_root.parts)] in ('alpha01', 'alpha02', 'alpha03', 'beta01'):
        sys.exit('Historical release directories must remain unchanged')
    require_committed_business()
    head = run('git', 'rev-parse', 'HEAD').strip()
    committed_build = run('git', 'show', 'HEAD:app/build.gradle')
    version = re.search(r"versionName\s+['\"]([^'\"]+)", committed_build).group(1)
    code = re.search(r'versionCode\s+(\d+)', committed_build).group(1)
    base = json.loads((release / 'SBOM.json').read_text(encoding='utf8'))
    if base['metadata']['component']['version'] != version:
        sys.exit('SBOM/source version mismatch; regenerate :app:inventory')
    out = Path((release / 'artifacts.txt').read_text(encoding='utf8').strip())
    original = out / 'outputs/apk/release/app-release.apk'
    tag = 'MojiaoAssistant-v' + version
    apk = release / (tag + '-arm64-release.apk')
    source = release / (tag + '-source.zip')
    sdk = Path(os.environ['ANDROID_HOME']) / 'build-tools/36.0.0'
    badging = run(sdk / 'aapt2.exe', 'dump', 'badging', original)
    if not re.search(r"package: name='dev.moyu.ime' versionCode='" + code + r"' versionName='" + re.escape(version) + "'", badging):
        sys.exit('APK/source version or package mismatch')
    proof = run(sys.executable, 'tools/verify.py', original)
    proof += run(sdk / 'apksigner.bat', 'verify', '--verbose', '--print-certs', original)
    run(sdk / 'zipalign.exe', '-c', '-P', '16', '4', original)
    proof += '\nzipalign -c -P 16 4 OK\nSource archive HEAD ' + head + '\n'
    with zipfile.ZipFile(original) as z:
        apk_revision = z.read('META-INF/version-control-info.textproto').decode('utf-8')
        proof += apk_revision
    revisions = re.findall(r'[0-9a-f]{40}', apk_revision)
    if not revisions:
        sys.exit('APK has no source revision metadata')
    run('git', 'merge-base', '--is-ancestor', revisions[0], head)
    # Later documentation commits are allowed; executable source must match the APK commit.
    diff_paths = run('git', 'diff', '--name-only', '-z', revisions[0], head).split('\0')
    if any(p.startswith(('app/', 'core/', 'ai/', 'capture/', 'overlay/')) or p in
           ('build.gradle', 'gradle.properties', 'settings.gradle') for p in diff_paths if p):
        sys.exit('Business sources changed since APK build; rebuild release')
    hashes = json.loads(run('git', 'show', 'HEAD:third_party/locks.json'))
    archive = subprocess.run(['git', 'archive', '--format=zip', 'HEAD'], check=True,
                             capture_output=True).stdout
    # Repack committed archive, explicitly excluding the independent probe even if later tracked.
    with zipfile.ZipFile(io.BytesIO(archive)) as committed, zipfile.ZipFile(source, 'w') as z:
        for item in committed.infolist():
            if not excluded(item.filename):
                z.writestr(item, committed.read(item.filename))
        if "include ':probe'" in z.read('settings.gradle').decode('utf8'):
            sys.exit('Committed settings.gradle includes probe; source archive rejected')
        for name, digest in hashes.items():
            if sha(name) != digest:
                raise RuntimeError('Native/resource source mismatch ' + name)
            if name.startswith('.work/') or name.startswith('boost-'):
                z.write(name, arcname=name)
        assert not any(n.endswith(('.p12', '.jks', '.keystore', 'signing.properties', 'local.properties')) for n in z.namelist())
    with zipfile.ZipFile(source) as z:
        assert z.testzip() is None
        # Documentation comes from the same committed source, never the dirty probe documents.
        for name in z.namelist():
            if excluded(name) or name.endswith('/'):
                continue
            if name in ('LICENSE', 'NOTICE', 'THIRD_PARTY_NOTICES.md', 'CHANGELOG.md', 'README.md'):
                (release / name).write_bytes(z.read(name))
            if name.startswith('docs/'):
                destination = release / name
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_bytes(z.read(name))
                if name.startswith(('docs/05-delivery/', 'docs/04-testing/')) and name.endswith('.md'):
                    (release / Path(name).name).write_bytes(z.read(name))
    base['components'] = [c for c in base['components'] if not c.get('group', '').startswith('local.moyu')]
    for name, digest in hashes.items():
        if name.endswith('.zip') and name.startswith('.work/'):
            continue
        base['components'].append(dict(type='file', group='local.moyu', name=name,
                                      hashes=[{'alg': 'SHA-256', 'content': digest}]))
    base['metadata']['properties'] = [
        {'name': 'moyu:sourceArchiveCommit', 'value': head},
        {'name': 'moyu:apkSourceCommit', 'value': revisions[0]},
        {'name': 'moyu:versionCode', 'value': code},
    ]
    (release / 'SBOM.json').write_text(json.dumps(base, indent=2, ensure_ascii=False), encoding='utf8')
    (release / 'VERIFY.txt').write_text(proof, encoding='utf8')
    shutil.copyfile(original, apk)
    (release / 'artifacts.txt').unlink()
    files = sorted(p for p in release.rglob('*') if p.is_file() and p.name != 'SHA256SUMS.txt')
    (release / 'SHA256SUMS.txt').write_text(''.join(sha(p) + '  ' + p.relative_to(release).as_posix() + '\n'
                                                for p in files), encoding='utf8')
    print(proof)
    for p in (apk, source):
        print(p.relative_to(ROOT).as_posix(), p.stat().st_size, sha(p))


if __name__ == '__main__':
    main()
