"""Makes an IPS patch with the 13th fighter (Leonardo base) plus a new move for it: "Power Jab", L+R together
while standing (see ../new-fighter-moves.md).  The ROM is only read; apply the patch to a copy.

usage: python demo_move.py rom.sfc out.ips
  rom.sfc   the original ROM (or a copy the editor has expanded); the patch contains slot_patch.py's changes too
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ips import write_patch  # noqa: E402
from slot_patch import build as build_slot, fix_checksum, fo, snes, long  # noqa: E402


def lo(v):
    return [v & 0xFF, (v >> 8) & 0xFF]


def build(rom, log=print):
    """Returns a patched copy of rom: the 13th fighter based on Leonardo, plus Power Jab."""
    d = build_slot(rom, 1, False, log)

    def put(a, bs):
        o = fo(a)
        d[o:o + len(bs)] = bytes(bs)

    def expect(a, bs):
        o = fo(a)
        if d[o:o + len(bs)] != bytes(bs):
            raise SystemExit('$%06X is %s, not what the patch expects' % (a, d[o:o + len(bs)].hex(' ').upper()))

    # --- data in the banks the engine reads it from ---------------------------------------------------------------
    NEWREC = 0xFFB0                       # attack record, bank $81 (10 bytes)
    expect(0x81FFB0, [0xFF] * 10)
    put(0x81FFB0, [0x28, 0x18,            # half width 40, half height 24
                   0x40, 0x28,            # 64 px forward, 40 px up
                   0x02, 0x02,            # (byte 4 not decoded), active-time index as Leonardo's jab
                   0x28,                  # damage 40
                   0x06, 0x00, 0x04])     # rest copied from Leonardo's jab record $81:BD4E
    NEWSEQ = 0xFC40                       # hurt sequence, bank $82: one list per animation step
    NEWLIST = 0xFC48                      # hurt list, bank $82
    expect(0x82FC40, [0xFF] * 17)
    put(0x82FC40, lo(NEWLIST) * 3)
    put(0x82FC48, [0x0C, 0x18, 0x04, 0x30,   # box 1: 12x24 half size, 4 fwd, 48 up
                   0x0F, 0x18, 0x00, 0x18,   # box 2: 15x24, 0 fwd, 24 up
                   0x00])                    # no third box

    # --- code in the expansion ------------------------------------------------------------------------------------
    pc = d[0x200008] | d[0x200009] << 8 | d[0x20000A] << 16
    if (pc & 0x7FFF) + 0x7E > 0x8000:     # allocations never cross a 32 KiB bank
        pc = (pc | 0x7FFF) + 1
    DISPATCH = snes(pc)
    FAMILY = DISPATCH + 38
    dispatch = [0xE0, 0x80, 0x0E,                     # CPX #$0E80
                0xD0, 0x06,                           # BNE +6
                0xAF] + long(0x7E1AB0) + [            # LDA.l $7E1AB0
                0x80, 0x09,                           # BRA t
                0xE0, 0x60, 0x0F,                     # CPX #$0F60
                0xD0, 0x0D,                           # BNE orig
                0xAF] + long(0x7E1B00) + [            # LDA.l $7E1B00
                0xC9, 0x0C, 0x00,                     # t: CMP #$000C
                0xD0, 0x04,                           # BNE orig
                0x5C] + long(FAMILY) + [              # JML NiseFrame
                0xB5, 0x12,                           # orig: LDA $12,X
                0x29, 0x0F, 0x00,                     # AND #$000F
                0x5C] + long(0x839470)                # JML $83:9470 (rest of the original dispatch)
    assert len(dispatch) == 38
    POWER = FAMILY + 25
    family = [0x22] + long(0x83B759) + [              # JSL $83B759   read the pad ($92 held, $94 new)
              0xB5, 0x14,                             # LDA $14,X
              0xC9, 0x02, 0x00,                       # CMP #$0002    standing?
              0xD0, 0x0A,                             # BNE go
              0xA5, 0x94,                             # LDA $94
              0x29, 0x30, 0x00,                       # AND #$0030    L and R
              0xC9, 0x30, 0x00,                       # CMP #$0030    both new this frame?
              0xF0, 0x04,                             # BEQ power
              0x5C] + long(0x848F69)                  # go: JML $84:8F69 (Leonardo's frame after the pad read)
    assert len(family) == 25
    power = [0x86, 0x58,                              # STX $58
             0x74, 0x80, 0x74, 0xD0, 0x74, 0x62,      # STZ $80,X / STZ $D0,X / STZ $62,X
             0xA9, 0x16, 0x00, 0x95, 0x14,            # LDA #$0016 / STA $14,X   -> jab's active state ($84:9CA2)
             0xA9, 0x32, 0x00,                        # LDA #$0032
             0x22, 0xAB, 0x86, 0x80,                  # JSL $8086AB   jab sound
             0x22, 0x9E, 0xE7, 0x85,                  # JSL $85E79E   $62 flags as the far jab
             0xA9] + lo(NEWREC) + [0x95, 0x3A,        # LDA #NEWREC / STA $3A,X  attack record
             0xA9, 0x51, 0x00, 0x95, 0xD4,            # LDA #$0051 / STA $D4,X   (Leonardo's $81:C1BC byte)
             0xA9, 0x04, 0x00,                        # LDA #$0004
             0x22, 0xB1, 0xE5, 0x85,                  # JSL $85E5B1   frames until the box, by game speed
             0x95, 0x38, 0x1A, 0x95, 0x3C,            # STA $38,X / INC A / STA $3C,X
             0xA0, 0x20, 0xA2,                        # LDY #$A220    Leonardo's far-jab script ($82)
             0xA9, 0x26, 0xA2,                        # LDA #$A226    its timing header
             0x22, 0xBD, 0xCA, 0x86,                  # JSL $86CABD   start the one-shot script
             0xA0] + lo(NEWSEQ) + [                   # LDY #NEWSEQ
             0x5C, 0x34, 0x80, 0x86]                  # JML $868034   start the hurt sequence, RTL to caller
    block = dispatch + family + power
    assert len(block) == 0x7E
    d[pc:pc + len(block)] = bytes(block)
    end = pc + len(block)
    d[0x200008:0x20000B] = bytes([end & 0xFF, (end >> 8) & 0xFF, end >> 16])

    expect(0x83946B, [0xB5, 0x12, 0x29, 0x0F])
    put(0x83946B, [0x5C] + long(DISPATCH))           # JML HumanDispatch

    fix_checksum(d)
    log('HumanDispatch $%06X, NiseFrame $%06X, PowerJab $%06X, next free file $%06X' % (DISPATCH, FAMILY, POWER, end))
    return d


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    src, dst = sys.argv[1], sys.argv[2]
    rom = open(src, 'rb').read()
    new = build(rom)
    size = write_patch(rom, new, dst)
    print('wrote %s (%d bytes); %s was not changed' % (dst, size, src))


if __name__ == '__main__':
    main()
