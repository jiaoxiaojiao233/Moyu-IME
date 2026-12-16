"""Build a local, signed pre-release bundle with source. Run from a clean checkout."""
from pathlib import Path
import hashlib,json,subprocess,zipfile,os,shutil,sys
os.chdir(Path(__file__).resolve().parents[1])
release=Path("release")
out=Path((release/"artifacts.txt").read_text(encoding="utf8").strip())
def sha(file):return hashlib.sha256(file.read_bytes()).hexdigest()
def run(*args):
    return subprocess.run([str(a) for a in args],check=True,capture_output=True,text=True,encoding='utf-8',errors='replace').stdout
def addfile(p):shutil.copyfile(p,release/Path(p).name)
if run("git","status","--porcelain").strip():sys.exit("Commit changes before packaging")
base=json.loads((release/'SBOM.json').read_text(encoding='utf8'))
tag="Moyu-v"+base["metadata"]["component"]["version"]
apk=release/(tag+"-arm64-release.apk")
source=release/(tag+"-source.zip")
original=out/'outputs/apk/release/app-release.apk'
sdk=Path(os.environ['ANDROID_HOME'])/'build-tools/36.0.0'
proof=run(sys.executable,'tools/verify.py',original)
proof+=run(sdk/'apksigner.bat','verify','--verbose','--print-certs',original)
run(sdk/'zipalign.exe','-c','-P','16','4',original)
proof+="\nzipalign -c -P 16 4 OK\nSource archive HEAD "+run("git","rev-parse","HEAD")
with zipfile.ZipFile(original) as z:
    proof+=z.read("META-INF/version-control-info.textproto").decode("utf-8")
(release/'VERIFY.txt').write_text(proof,encoding='utf8')
shutil.copyfile(original,apk)
run('git','archive','--format=zip','-o',source,'HEAD')
hashes=json.loads(Path('third_party/locks.json').read_text(encoding='utf8'))
with zipfile.ZipFile(source,'a') as z:
    for name,digest in hashes.items():
        path=Path(name)
        if sha(path)!=digest:raise RuntimeError("Source mismatch "+name)
        if name.startswith('.work/') or name.startswith('boost-'):
            z.write(path,arcname=name)
    assert not any(n.endswith(('.p12','.jks','.keystore','signing.properties','local.properties')) for n in z.namelist())
with zipfile.ZipFile(source) as z:assert z.testzip() is None
base["components"]=[c for c in base["components"] if not c.get('group','').startswith('local.moyu')]
for name,digest in hashes.items():
    if name.endswith('.zip') and name.startswith('.work/'):continue
    base["components"].append(dict(type="file",group="local.moyu",name=name,hashes=[{'alg':'SHA-256','content':digest}]))
for name in ['LICENSE','NOTICE','THIRD_PARTY_NOTICES.md','CHANGELOG.md','README.md']:
    addfile(name)
for path in Path('docs/05-delivery').glob('*.md'):addfile(path)
for path in Path('docs/04-testing').glob('*.md'):addfile(path)
(release/'SBOM.json').write_text(json.dumps(base,indent=2,ensure_ascii=False),encoding='utf8')
(release/'artifacts.txt').unlink()
shutil.copytree("docs",release/"docs",dirs_exist_ok=True)
files=sorted(p for p in release.rglob("*") if p.is_file() and p.name!='SHA256SUMS.txt')
(release/'SHA256SUMS.txt').write_text(''.join(sha(p)+'  '+p.relative_to(release).as_posix()+'\n' for p in files),encoding='utf8')
print(proof)
for p in (apk,source):print(p.name,p.stat().st_size,sha(p))
