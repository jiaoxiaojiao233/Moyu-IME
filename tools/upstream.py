"""Materialize pinned sources without running any upstream build script."""
from pathlib import Path
import json,sys,zipfile,hashlib,re,concurrent.futures,requests,os
root=Path(__file__).resolve().parents[1]
os.chdir(root)
locked=json.loads(Path('third_party/locks.json').read_text(encoding="utf8"))
cache=Path('.work')
cache.mkdir(exist_ok=True)
def download(file,url,sha=None):
    if not file.exists():
        r=requests.get(url,timeout=180)
        r.raise_for_status()
        file.write_bytes(r.content)
    sha=sha or locked[file.as_posix()]
    if sha and hashlib.sha256(file.read_bytes()).hexdigest()!=sha:
        raise ValueError(file)
    return file
rev='83fa884584e207f734a781209932c73da0206914'
z=zipfile.ZipFile(download(cache/'v.zip',f'https://codeload.github.com/BurgerK1ng16/Vertick-IME/zip/{rev}','d1ad6363b79295d3ee7a1d8887d9b2e0acb1428ff758b1f941dd811182425753'))
assert z.comment.decode()==rev
prefix='Vertick-IME-'+rev+'/'
def write(path,data):
    f=Path(path)
    f.parent.mkdir(exist_ok=True,parents=True)
    f.write_bytes(data)
def extract(z,prefix,path):
    base=Path(path).resolve()
    for n in z.namelist():
        if n.startswith(prefix) and not n.endswith('/'):
            file=(base/n[len(prefix):]).resolve()
            assert base in file.parents
            write(file,z.read(n))
lock=z.read(prefix+'third_party/librime/SOURCE_LOCK.md')
if '--import' in sys.argv:
    for n in ['LICENSE','NOTICE','THIRD_PARTY_NOTICES.md','dictionaries/SOURCE_LOCK.md','third_party/librime/SOURCE_LOCK.md']:
        write(n if n in ['LICENSE','NOTICE'] else 'third_party/vertick/'+n,z.read(prefix+n))
    p='app/src/main/'
    for n in ['java/com/osfans/trime/core/RimeNative.kt','assets/english/en.dict.yaml']:
        write('keyboard/src/main/'+n,z.read(prefix+p+n))
    for n in ['default.yaml','weike_pinyin.schema.yaml','weike_pinyin.prism.bin','weike_pinyin.reverse.bin','weike_pinyin.table.bin.zip']:
        data=z.read(prefix+p+'assets/rime/prebuilt/'+n)
        if n.endswith('.yaml'):
            data=data.replace(b'enable_user_dict: true',b'enable_user_dict: false')
            data=b'\n'.join(line for line in data.splitlines() if b'weike_t9' not in line)+b'\n'
        write('keyboard/src/main/assets/rime/'+n,data)
    for n in ['RIME_ICE_LICENSE.txt','weike_pinyin.dict.yaml','weike_pinyin.schema.yaml','cn_dicts/8105.dict.yaml','cn_dicts/base.dict.yaml','cn_dicts/others.dict.yaml']:
        write('third_party/dictionaries/'+n,z.read(prefix+p+'assets/rime/'+n))
    s=z.read(prefix+p+'java/com/weike/ime/data/SecureSecretStore.kt').decode().replace('com.weike.ime.data','dev.moyu.core').replace('weike_','moyu_')
    s=s.replace('String(cipher.doFinal','cipher.updateAAD(name.toByteArray())\n        String(cipher.doFinal').replace('val payload =','cipher.updateAAD(name.toByteArray())\n        val payload =')
    write('core/src/main/java/dev/moyu/core/SecureSecretStore.kt',('// Derived from Vertick IME. Changed key namespace and authenticated profile ID.\n'+s).encode())
if '--native' in sys.argv:
    dst=Path(os.getenv('MOYU_NATIVE',str(Path.home()/'moyu-native-83fa8845')))
    dst.mkdir(exist_ok=True)
    extract(z,prefix+'third_party/librime/trime/app/src/main/jni/',dst/'jni')
    archive=download(cache/'rime.zip','https://codeload.github.com/rime/librime/zip/33e78140250125871856cdc5b42ddc6a5fcd3cd4','921010c5398817aadf9cc9181911a706c946bbd3afd2f73b7cfc2811bdb422b1')
    with zipfile.ZipFile(archive) as a:
        extract(a,a.namelist()[0],dst/'jni/librime')
    def dep(item):
        name,repo,sha=item
        if name not in ['glog','yaml-cpp','leveldb','marisa-trie','googletest']: return
        archive=download(cache/(name+'.zip'),f'https://codeload.github.com/{repo}/zip/{sha}')
        with zipfile.ZipFile(archive) as a:
            assert a.comment.decode()==sha
            extract(a,a.namelist()[0],dst/'jni/librime/deps'/name)
        print(name,hashlib.sha256(archive.read_bytes()).hexdigest(),flush=True)
    with concurrent.futures.ThreadPoolExecutor(5) as pool:
        list(pool.map(dep,re.findall(r'\| ([\w-]+) \| https://github.com/([^ ]+) \| .([a-f0-9]{40}). \|',lock.decode())))
    print(dst)
