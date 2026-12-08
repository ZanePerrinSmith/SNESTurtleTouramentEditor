"""Makes an IPS patch that adds the 13th fighter (ID 12) to TMNT: Tournament Fighters (see ../thirteenth-fighter.md).
The ROM is only read; apply the patch to a copy with any IPS patcher (Flips, Lunar IPS, or ips.py here).

usage: python slot_patch.py rom.sfc out.ips [base] [--hook-only]
  rom.sfc      the ROM the patch is made for: the original, or a copy the editor has already expanded
               (the patch then goes after the editor's data and only applies to that exact file)
  base         $12 value (fighter ID+1, 1..12) whose moves, AI and engine data ID 12 uses. Default 1 (Leonardo).
  --hook-only  install the code but leave ID 12 mapped to 13 (for timing-identical regression runs).

Design: at fight start $12 (object +$12) is set from a slot map, so ID 12 gets the base fighter's $12 and runs
the base's code and data unchanged. The few readers that must see the real identity (graphics load lists,
palette set, voice) are sent to helpers that use the player's ID at $1AB0 / $1B00 instead of $12.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ips import write_patch  # noqa: E402


def fo(a):
    return ((a >> 16) & 0x7F) * 0x8000 + (a & 0xFFFF) - 0x8000


def snes(off):
    return 0xC00000 | ((off - 0x200000) // 0x8000) << 16 | ((off - 0x200000) % 0x8000 + 0x8000)


def long(a):
    return [a & 0xFF, (a >> 8) & 0xFF, a >> 16]


def fix_checksum(d):
    d[0x7FDC:0x7FE0] = b'\xFF\xFF\x00\x00'
    s = sum(d) & 0xFFFF
    d[0x7FDE], d[0x7FDF] = s & 0xFF, s >> 8
    d[0x7FDC], d[0x7FDD] = (s ^ 0xFFFF) & 0xFF, (s ^ 0xFFFF) >> 8


def build(rom, base=1, hook_only=False, log=print):
    """Returns a patched copy of rom (bytes); rom itself is not changed."""
    if not 1 <= base <= 12:
        raise SystemExit('base must be 1..12 (fighter ID + 1)')
    d = bytearray(rom)

    def put(a, bs):
        o = fo(a)
        d[o:o + len(bs)] = bytes(bs)

    def expect(a, bs):
        o = fo(a)
        if d[o:o + len(bs)] != bytes(bs):
            raise SystemExit('$%06X is %s, not the original code; is this ROM already patched?'
                             % (a, d[o:o + len(bs)].hex(' ').upper()))

    def w16(a, v):
        put(a, [v & 0xFF, v >> 8])

    def r16(a):
        o = fo(a)
        return d[o] | d[o + 1] << 8

    # --- expand to 4 MiB the way the editor does (Expansion.java) ---------------------------------------------------
    if len(d) == 0x200000:
        d += b'\xFF' * 0x200000
        d[0x7FD7] = 0x0C
        d[0x200000:0x200008] = b'TMNTTFED'
        nxt = 0x200010
    elif len(d) == 0x400000 and d[0x200000:0x200008] == b'TMNTTFED':
        nxt = d[0x200008] | d[0x200009] << 8 | d[0x20000A] << 16
    else:
        raise SystemExit('expected the 2 MiB original or a 4 MiB ROM expanded by the editor')

    # original bytes at every patched site (refuse to patch anything else)
    expect(0x86A04D, [0xAD, 0xB0, 0x1A, 0x1A, 0x8D, 0x92, 0x0E])
    expect(0x80A48D, [0xAD, 0x92, 0x0E, 0xF0, 0x1B, 0x0A])
    expect(0x80A4AD, [0xAD, 0x72, 0x0F, 0xF0, 0x14, 0x0A])
    expect(0x86A1F3, [0xB5, 0x12, 0x0A, 0xA8, 0xB9, 0xDF, 0xB3])
    expect(0x86A220, [0xB5, 0x12, 0x0A, 0xA8, 0xB9, 0xDF, 0xB3])
    expect(0x86C74E, [0xB5, 0x12, 0x0A, 0xA8, 0xB9, 0xBB, 0xF8])

    start = nxt
    if (start & 0x7FFF) + 0x67 > 0x8000:          # allocations never cross a 32 KiB bank
        start = (start | 0x7FFF) + 1
    SLOTMAP = snes(start)                         # 16 bytes, index = ID+1
    table = list(range(13)) + [13 if hook_only else base, 1, 1]
    d[start:start + 16] = bytes(table)
    pc = start + 16

    # FightStart: replaces $86:A04D.  $12 = slotmap[ID+1] for both fighters.
    FIGHT = snes(pc)
    fight = [0xDA,                                   # PHX
             0xAD, 0xB0, 0x1A, 0x1A, 0xAA,           # LDA $1AB0 / INC A / TAX
             0xBF] + long(SLOTMAP) + [               # LDA.l slotmap,X
             0x29, 0xFF, 0x00, 0x8D, 0x92, 0x0E,     # AND #$00FF / STA $0E92
             0xAD, 0x00, 0x1B, 0x1A, 0xAA,           # LDA $1B00 / INC A / TAX
             0xBF] + long(SLOTMAP) + [               # LDA.l slotmap,X
             0x29, 0xFF, 0x00, 0x8D, 0x72, 0x0F,     # AND #$00FF / STA $0F72
             0xFA, 0x6B]                             # PLX / RTL
    d[pc:pc + len(fight)] = bytes(fight)
    pc += len(fight)

    def gfx_helper(obj12, player_id):
        # A = 2*(real ID+1), or 0 (Z set) when the object has no fighter
        return [0xAF] + long(0x7E0000 | obj12) + [   # LDA.l $7E:obj+$12
                0xF0, 0x05,                          # BEQ +5 (to ASL)
                0xAF] + long(0x7E0000 | player_id) + [  # LDA.l $7E:player ID
                0x1A,                                # INC A
                0x0A,                                # ASL A
                0x6B]                                # RTL

    GFX1 = snes(pc)
    h = gfx_helper(0x0E92, 0x1AB0)
    d[pc:pc + len(h)] = bytes(h)
    pc += len(h)
    GFX2 = snes(pc)
    h = gfx_helper(0x0F72, 0x1B00)
    d[pc:pc + len(h)] = bytes(h)
    pc += len(h)

    # IdentityY: X = object.  Y = 2*(real ID+1) for the two fighter objects, else 2*$12 as before.
    IDY = snes(pc)
    idy = [0xE0, 0x80, 0x0E,                         # CPX #$0E80
           0xF0, 0x09,                               # BEQ p1
           0xE0, 0x60, 0x0F,                         # CPX #$0F60
           0xF0, 0x0A,                               # BEQ p2
           0xB5, 0x12,                               # LDA $12,X     (anything else: unchanged)
           0x80, 0x0B,                               # BRA j
           0xAF] + long(0x7E1AB0) + [                # p1: LDA.l $7E1AB0
           0x80, 0x04,                               # BRA k
           0xAF] + long(0x7E1B00) + [                # p2: LDA.l $7E1B00
           0x1A,                                     # k: INC A
           0x0A,                                     # j: ASL A
           0xA8,                                     # TAY
           0x6B]                                     # RTL
    assert len(idy) == 28
    d[pc:pc + len(idy)] = bytes(idy)
    pc += len(idy)
    assert pc - start == 0x67

    d[0x200008:0x20000B] = bytes([pc & 0xFF, (pc >> 8) & 0xFF, pc >> 16])

    put(0x86A04D, [0x5C] + long(FIGHT))                      # JML FightStart
    put(0x80A48D, [0x22] + long(GFX1) + [0xF0, 0x1A])         # JSL Gfx1 / BEQ $A4AD
    put(0x80A4AD, [0x22] + long(GFX2) + [0xF0, 0x13])         # JSL Gfx2 / BEQ $A4C6
    put(0x86A1F3, [0x22] + long(IDY))                         # JSL IdentityY (palette set)
    put(0x86A220, [0x22] + long(IDY))                         # JSL IdentityY (palette set)
    put(0x86C74E, [0x22] + long(IDY))                         # JSL IdentityY (voice)

    # --- ID 12's identity tables (by ID+1 = 13): point them at the base fighter's, to be replaced with new art ------
    if not hook_only and base != 1:
        for t in (0x81886D, 0x8188A1, 0x818887, 0x8188BB, 0x81B3DF, 0x81F8BB):
            w16(t + 2 * 13, r16(t + 2 * base))
    # layout bank by ID ($83:A32C -> player struct +$28): must match the base's frames, whatever the art
    if not hook_only:
        put(0x81AE79 + 12, [d[fo(0x81AE79 + base - 1)]])

    fix_checksum(d)
    log('slot map $%06X, FightStart $%06X, Gfx1 $%06X, Gfx2 $%06X, IdentityY $%06X, next free file $%06X, base %d%s'
        % (SLOTMAP, FIGHT, GFX1, GFX2, IDY, pc, base, ' (hook only)' if hook_only else ''))
    return d


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    if len(args) < 2:
        raise SystemExit(__doc__)
    src, dst = args[0], args[1]
    base = int(args[2]) if len(args) > 2 else 1
    rom = open(src, 'rb').read()
    new = build(rom, base, '--hook-only' in sys.argv)
    size = write_patch(rom, new, dst)
    print('wrote %s (%d bytes); %s was not changed' % (dst, size, src))


if __name__ == '__main__':
    main()
