"""Static release checks. Pass the signed APK as argument."""
import zipfile,sys,struct,hashlib
from pathlib import Path
apk=Path(sys.argv[1])
def verify(apk):
    with zipfile.ZipFile(apk) as z,open(apk,'rb') as f:
        assert z.testzip() is None
        libs=[n for n in z.namelist() if n.endswith('.so')]
        assert {Path(n).name for n in libs}>={'librime_jni.so','libtesseract.so','libleptonica.so'}
        for n in libs:
            assert n.startswith("lib/arm64-v8a/")
            b=z.read(n)
            assert b[:6]==b'\x7fELF\x02\x01' and struct.unpack_from('<H',b,18)[0]==183
            off=struct.unpack_from('<Q',b,32)[0]
            size,num=struct.unpack_from('<HH',b,54)
            segments=[struct.unpack_from('<IIQQQQQQ',b,off+i*size) for i in range(num)]
            align=[s[-1] for s in segments if s[0]==1]
            assert align and min(align)>=16384,(n,align)
            item=z.getinfo(n)
            f.seek(item.header_offset+26)
            start=item.header_offset+30+sum(struct.unpack('<HH',f.read(4)))
            assert item.compress_type!=zipfile.ZIP_STORED or start%16384==0
            print(n,align,hashlib.sha256(b).hexdigest())
        assert b'enable_user_dict: false' in z.read("assets/rime/weike_pinyin.schema.yaml")
        for lang in ("eng","chi_sim"):
            assert len(z.read(f"assets/tessdata/{lang}.traineddata"))>1000000
        assert z.read('assets/notices.txt')
    print(apk.name,apk.stat().st_size,hashlib.sha256(apk.read_bytes()).hexdigest())
if __name__=='__main__':verify(apk)
