# usage: uf2bin.py in.uf2 out.bin
import struct,sys
data=open(sys.argv[1],'rb').read()
blocks={}
for off in range(0,len(data),512):
    b=data[off:off+512]
    m0,m1,flags,addr,size,bno,nblk,fam=struct.unpack('<8I',b[:32])
    assert m0==0x0A324655 and m1==0x9E5D5157
    blocks[addr]=b[32:32+size]
lo=min(blocks);hi=max(a+len(v) for a,v in blocks.items())
out=bytearray(b'\xff'*(hi-lo))
for a,v in blocks.items(): out[a-lo:a-lo+len(v)]=v
open(sys.argv[2],'wb').write(out)
print(hex(lo),hex(hi),len(out),hex(fam))
