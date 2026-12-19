# usage: scan.py rm.bin 'cmp\s+r\d, #0xb0$'
import re,sys
from capstone import *
d=open(sys.argv[1],'rb').read();B=0x10000000
md=Cs(CS_ARCH_ARM,CS_MODE_THUMB|CS_MODE_MCLASS);md.skipdata=True
pat=re.compile(sys.argv[2])
for i in md.disasm(d[:0x2d000],B):
    s=f"{i.mnemonic}\t{i.op_str}"
    if pat.search(s): print(f"{i.address:08x}: {s}")
