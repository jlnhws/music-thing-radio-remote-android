# usage: disasm.py rm.bin 0x10002a60 0x10002be0
import sys
from capstone import *
d=open(sys.argv[1],'rb').read();B=0x10000000
md=Cs(CS_ARCH_ARM,CS_MODE_THUMB|CS_MODE_MCLASS)
start=int(sys.argv[2],16);end=int(sys.argv[3],16)
for ins in md.disasm(d[start-B:end-B],start):
    print(f"{ins.address:08x}: {ins.mnemonic}\t{ins.op_str}")
