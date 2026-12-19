# Runs the Radio Music mk2 MIDI parser in an emulator and feeds it what the app sends.
# usage: pip install unicorn; python3 scripts/emulate.py rm.bin
import struct, sys
from unicorn import *
from unicorn.arm_const import *

FW = open(sys.argv[1], 'rb').read()
FLASH, RAM, STACK = 0x10000000, 0x20000000, 0x20042000
PARSE, MOUNT, READ, WRITE = 0x10002a60, 0x10002a28, 0x1000d9c0, 0x1000d7d4
RET = 0x103f0000
S = 0x20009298  # parser state struct

mu = Uc(UC_ARCH_ARM, UC_MODE_THUMB | UC_MODE_MCLASS)
mu.mem_map(FLASH, 0x400000); mu.mem_write(FLASH, FW)
mu.mem_map(RAM, 0x100000)
for base in (0x40000000, 0x50000000, 0xd0000000, 0xe0000000):
    mu.mem_map(base, 0x10000000)

feed, sent = [], []
def hook(uc, addr, size, _):
    if addr == READ:  # tuh_midi_stream_read(dev, &cable, buf, bufsize)
        buf, n = uc.reg_read(UC_ARM_REG_R2), uc.reg_read(UC_ARM_REG_R3)
        chunk = feed.pop(0) if feed else b''
        assert len(chunk) <= n
        uc.mem_write(buf, chunk); uc.reg_write(UC_ARM_REG_R0, len(chunk))
        uc.reg_write(UC_ARM_REG_PC, uc.reg_read(UC_ARM_REG_LR))
    elif addr == WRITE:  # tuh_midi_stream_write(dev, cable, buf, len)
        sent.append(bytes(uc.mem_read(uc.reg_read(UC_ARM_REG_R2), uc.reg_read(UC_ARM_REG_R3))))
mu.hook_add(UC_HOOK_CODE, hook, begin=READ, end=READ)
mu.hook_add(UC_HOOK_CODE, hook, begin=WRITE, end=WRITE)

def call(fn, *args):
    for r, v in zip((UC_ARM_REG_R0, UC_ARM_REG_R1), args): mu.reg_write(r, v)
    mu.reg_write(UC_ARM_REG_SP, STACK); mu.reg_write(UC_ARM_REG_LR, RET | 1)
    mu.emu_start(fn | 1, RET, count=2_000_000)

mu.reg_write(UC_ARM_REG_SP, STACK)
mu.emu_start(0x10000202 | 1, 0x1000021e)  # crt0: copy .data, zero .bss
for p in (0x2000d47c, 0x2000d478):  # heap pointers main() would set
    mu.mem_write(p, struct.pack('<I', 0x20080000))
call(MOUNT, 1)

names = {S + 0x10 + 4*i: f'fader{i+1}' for i in range(8)}
names.update({S + 4*i: f'motion{i}' for i in range(4)})
names[S + 0x90] = 'hb_timeout'
flags = {S + 0x94 + i: f'lift{i}' for i in range(4)}
flags.update({S + 0x84: 'pulse(72)', S + 0x86: 'pause(36)', S + 0x87: 'gyro_held(60)', S + 0x89: 'play(48)'})

def ram(): return bytes(mu.mem_read(RAM, 0x40000))
def step(label, *msgs):
    a = ram(); feed[:] = msgs; sent.clear(); call(PARSE, 1, 1); b = ram()
    ch = {}
    for i in (i for i in range(len(a)) if a[i] != b[i]):
        k = RAM + i
        if k in flags: ch[flags[k]] = b[i]; continue
        base = next((x for x in names if x <= k < x + 4), None)
        if base is None: ch[hex(k)] = b[i]; continue
        ch[names[base]] = struct.unpack('<i', b[base-RAM:base-RAM+4])[0]
    s = ', '.join(f'{k}={v}' for k, v in ch.items()) or 'no change'
    print(f'{label:30} {s}' + (f'  | module sends {" / ".join(x.hex(" ") for x in sent)}' if sent else ''))

def cc(n, v): return bytes([0xB0, n, v])
def on(n): return bytes([0x90, n, 64])
def off(n): return bytes([0x80, n, 0])
HB = bytes.fromhex('F07D00002006010502 20F7'.replace(' ', ''))
FADERS = bytes([0xF0, 0x7D, 0, 0, 0x12, 0, 10, 20, 64, 90, 100, 120, 127, 0xF7])

step('heartbeat reply (first)', HB)
mu.mem_write(S + 0x90, struct.pack('<i', 7))
step('heartbeat reply (timeout 7)', HB)
step('fader position reply', FADERS)
for i in range(8): step(f'fader {i+1} -> 77', cc(34 + i, 77))
step('5 faders in one read', b''.join(cc(34 + i, 5 + i) for i in range(5)))
for i in range(4): step(f'lift {i} = 99, gyro not held', cc(42 + i, 99))
for n in (36, 48, 60, 72): step(f'note {n} on', on(n)); step(f'note {n} off', off(n))
step('note 72 on again', on(72))
step('note 60 on', on(60))
step('lift front 120, gyro held', cc(42, 120))
step('lift right 30, gyro held', cc(44, 30))
step('note 60 off', off(60))
mu.mem_write(S + 0x90, struct.pack('<i', 0))
step('fader 1 -> 50, no heartbeat', cc(34, 50))
step('CC 46', cc(46, 99))
step('note 37', on(37))
step('fader 1 on channel 5', bytes([0xB4, 34, 33]))
step('note 48 on', on(48))
step('note 48 on, velocity 0', bytes([0x90, 48, 0]))
step('wrong heartbeat cmd', HB.replace(b'\x20\x06', b'\x21\x06'))
