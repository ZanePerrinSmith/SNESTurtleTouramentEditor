# New moves for a new fighter: the move code and how to add to it

This document is option 4: a fighter whose moves don't exist in the game yet. A move in Tournament Fighters isn't data. Each one is 65816 code in its fighter family's bank, and that code calls a small set of engine routines with data tables in banks `$81` and `$82`. So a new move means new assembly. This document covers:

1. how the existing move code is built, with the turtles' jab traced end to end;
2. the engine routines a move calls, with their inputs and outputs;
3. how to add code for the 13th fighter (ID 12) without disturbing the other twelve;
4. a complete worked example, **Power Jab**, that was assembled, run in Mesen and seen to hit;
5. the route to a fighter whose whole move set is new, and the parts of it that are still untraced.

It assumes the 13th-fighter patch from [thirteenth-fighter.md](thirteenth-fighter.md), which you should read first. The notation and free-space table there apply here too.

Scripts:

- [`tools/slot_patch.py`](tools/slot_patch.py) writes an IPS patch that makes ID 12.
- [`tools/demo_move.py`](tools/demo_move.py) writes one IPS patch with ID 12 (Leonardo base) *and* the example move:

  ```
  python docs/tools/demo_move.py tf.sfc powerjab.ips
  ```

  Apply it to a copy of the original ROM with any IPS patcher. Neither script writes a ROM.

Contents:

1. [Two ways to give a fighter new moves](#1-two-ways-to-give-a-fighter-new-moves)
2. [What runs every frame](#2-what-runs-every-frame)
3. [Anatomy of a move: the turtles' far jab](#3-anatomy-of-a-move-the-turtles-far-jab)
4. [The fighter object](#4-the-fighter-object)
5. [Engine routines a move calls](#5-engine-routines-a-move-calls)
6. [Move data: records, frames, scripts, hurt boxes](#6-move-data-records-frames-scripts-hurt-boxes)
7. [Rules for new code](#7-rules-for-new-code)
8. [Hooking ID 12's frame](#8-hooking-id-12s-frame)
9. [Worked example: Power Jab](#9-worked-example-power-jab)
10. [More moves: patterns](#10-more-moves-patterns)
11. [A fighter with an entirely new move set](#11-a-fighter-with-an-entirely-new-move-set)
12. [The CPU opponent](#12-the-cpu-opponent)
13. [Testing in Mesen](#13-testing-in-mesen)
14. [What was tested](#14-what-was-tested)

---

## 1. Two ways to give a fighter new moves

| | **A. Extend a base** (tested) | **B. A new family** (outline only) |
|---|---|---|
| `$12` of ID 12 | The base's (slot map → e.g. 1) | 13 (slot map → 13) |
| Existing moves | The base's, unchanged | None; you write all of them |
| New moves | Added in front of the base's frame code | All of them |
| Getting hit, knockdown, throws, rounds | The base's code does it | You write it, or borrow pieces (11) |
| CPU opponent | The base's AI (12) | You write the AI |
| Size of the job | Small: one hook, then one routine per move | A whole fighter: thousands of bytes of code |

**Option A** is what the example does. ID 12 plays as the base, for example Leonardo, but its frame first goes through new code. That code can start new moves, replace a base move, or change a base move's data. Because `$12` stays the base's, everything the base needs keeps working.

**Option B** is a real new character. [Section 11](#11-a-fighter-with-an-entirely-new-move-set) maps out what it takes and which parts of the game it touches. It hasn't been built.

---

## 2. What runs every frame

```
$83:94F4   for each player object X ($0E80, $0F60):
   human:  $83:946B   LDA $12,X / AND #$0F / table $83:947D -> JMP (entry)
   CPU:    $83:9510   LDA $12,X / table $83:951F -> JMP (entry)
              entry = AI routine (writes the pad variables) + family entry without pad read
   family entry (turtles: $84:8F65 Leo, 8F7B Mike, 8F91 Don, 8FA7 Raph; CPU: $84:8F5F)
      JSL $83B759        pad: $92 = held, $94 = pressed this frame (raw SNES bits, below)
      JSL $85E8C9        common per-frame work
      JSL detector x3    special-move motion detectors; on success they start the move
      JSL $8481B2        input buffer
      $84:8FBF           timers ($68, $6A, $D2), the "got hit" check (see 4), then
      $84:9015           LDA $14,X -> state table $84:9024 -> JMP handler
         handler: the move's per-frame code; ends with RTL
```

**Pad bits in `$92`/`$94`** are the SNES joypad register layout. These were seen in Mesen:

| Bit | Button | Bit | Button |
|---|---|---|---|
| `$8000` | B | `$0080` | A |
| `$4000` | Y | `$0040` | X |
| `$0800` | Up | `$0020` | L |
| `$0400` | Down | `$0010` | R |
| `$0200` | Left | | |
| `$0100` | Right | | |

- **Observed values:** L gave `$0020`, and L+R together `$0030`. The other bits are the standard SNES layout and weren't checked one by one.
- **Select** never reached `$94` in the test fight.
- The game also has a button configuration (`$1FE6`/`$1FF2`) that `$83:B759` applies. With the default configuration the raw bits came through.
- `$92`/`$94` are direct-page globals, not per object. They hold whichever player's pad was read last, so read them right after `$83:B759` for your object.

**Turtle states** (`$14`): `$84:9024` has `$30` handlers. The table is in [thirteenth-fighter.md section 12](thirteenth-fighter.md#12-reference-tables). The ones the example needs:

| `$14` | Handler | Meaning |
|---|---|---|
| 1 | `$9143` | Seen at the start of a round, before control is given. |
| 2 | `$925B` | **Standing, in control.** Checked in Mesen: `$14` stays 2 while the turtle stands idle in a fight. |
| `$16` | `$9CA2` | Jab, active: counts down to the box, steps the animation, returns to standing. |

---

## 3. Anatomy of a move: the turtles' far jab

This is how a normal move is built. The listing is from the ROM, and the comments come from following each call.

### 3.1 Start: `$84:9B34` (reached from the standing state when the jab button is pressed)

```
84:9B34  B5 3C        LDA $3C,X
84:9B36  89 00 04     BIT #$0400
84:9B39  F0 03        BEQ $9B3E
84:9B3B  4C FD 9C     JMP $9CFD          ; (another case, not followed)
84:9B3E  86 58        STX $58            ; dp $58 = the object being worked on
84:9B40  74 80        STZ $80,X
84:9B42  74 D0        STZ $D0,X
84:9B44  74 62        STZ $62,X          ; clear move flags
84:9B46  A9 16 00     LDA #$0016
84:9B49  95 14        STA $14,X          ; next frame: state $16 (jab active)
84:9B4B  B5 3A        LDA $3A,X
84:9B4D  89 80 00     BIT #$0080
84:9B50  F0 03        BEQ $9B55
84:9B52  4C CB 9B     JMP $9BCB          ; (another case, not followed)
84:9B55  A9 32 00     LDA #$0032
84:9B58  22 AB 86 80  JSL $8086AB        ; queue sound $32 (the swing)
84:9B5C  22 9E E7 85  JSL $85E79E        ; set $62 move flags (far version)
84:9B60  22 6D E7 85  JSL $85E76D        ; A = distance to the opponent
84:9B64  C9 2A 00     CMP #$002A
84:9B67  90 2F        BCC $9B98          ; closer than $2A: the close jab (same shape, other tables)
84:9B69  A0 A3 C1     LDY #$C1A3
84:9B6C  20 20 9B     JSR $9B20          ; A = word at $81:C1A3 + 2*$12
84:9B6F  95 3A        STA $3A,X          ; attack record ($81:BD4E for Leonardo)
84:9B71  A0 BC C1     LDY #$C1BC
84:9B74  20 28 9B     JSR $9B28          ; byte at $81:C1BC + $12 -> $D4,X ($51 for Leonardo)
84:9B77  A9 04 00     LDA #$0004
84:9B7A  22 B1 E5 85  JSL $85E5B1        ; A = $81:EC77[4*4 + game speed]: frames to the box
84:9B7E  95 38        STA $38,X          ; box timer
84:9B80  1A           INC A
84:9B81  95 3C        STA $3C,X          ; (one more, used by the chain check below)
84:9B83  A0 4B C1     LDY #$C14B
84:9B86  A9 26 A2     LDA #$A226         ; timing header (bank $82)
84:9B89  22 E2 9A 84  JSL $849AE2        ; Y = word at $81:C14B + 2*$12 = script ($82:A220)
                                          ;   -> JML $86CABD: start one-shot script
84:9B8D  A0 C7 C1     LDY #$C1C7
84:9B90  20 20 9B     JSR $9B20          ; A = word at $81:C1C7 + 2*$12 ($82:A5A9 for Leonardo)
84:9B93  A8           TAY
84:9B94  5C 34 80 86  JML $868034        ; start the per-step hurt-box sequence, then RTL
```

The order of the last two calls matters. `$86:CABD` (start script) clears `$78`, which turns off the hurt sequence. So the sequence has to be started after the script.

### 3.2 Every frame while it's out: state `$16` → `$84:9CA2`

```
84:9CA2  56 36        LSR $36,X          ; bit 0 of $36: something happened to us (hit)
84:9CA4  90 03        BCC $9CA9
84:9CA6  4C 52 96     JMP $9652          ;   -> the family's "got hit" handling
84:9CA9  D6 3C        DEC $3C,X
84:9CAB  10 10        BPL $9CBD
84:9CAD  A5 94        LDA $94            ; past the startup: a new press of B or Y ...
84:9CAF  89 00 C0     BIT #$C000
84:9CB2  D0 AD        BNE $9C61          ;   ... cancels into the next attack (chain)
84:9CB4  80 07        BRA $9CBD
...
84:9CBD  D6 38        DEC $38,X          ; box timer
84:9CBF  D0 06        BNE $9CC7
84:9CC1  B4 3A        LDY $3A,X          ; reached 0: make the attack box
84:9CC3  22 33 E5 85  JSL $85E533        ;   from record Y (bank $81)
84:9CC7  22 EE CA 86  JSL $86CAEE        ; step the one-shot script; carry = finished
84:9CCB  90 03        BCC $9CD0
84:9CCD  4C 7F 91     JMP $917F          ; finished: back to standing
84:9CD0  6B           RTL
```

**Where the parts of a move live:**

| Part | Where it lives |
|---|---|
| The **trigger** | The state it starts from: standing, or a special detector for motion moves. |
| The **start routine** | Sets the state, sound, flags, attack record and timers, then starts the script and hurt sequence. |
| A **state handler** | Runs every frame: watches for hits, counts down to the box, steps the animation, returns to standing at the end. |
| **Data** | Record (`$81`), script and its timing (`$82`), frames (`$82`), hurt lists (`$82`). |

Many moves share a handler and differ only in what the start routine loads. That is why the worked example can reuse state `$16`.

---

## 4. The fighter object

The fighter object is `$E0` bytes, at `$0E80` (P1) and `$0F60` (P2). The table lists the fields used above. Meanings come from the code shown in this document and the README, and anything not confirmed is marked.

| Field | Use |
|---|---|
| `$10` | Tested for sign at `$84:8FFA` to choose between two hit handlers (`$9652`/`$966C`). Meaning not traced. |
| `$12` | ID+1 (after the 13th-fighter patch: the base's). |
| `$14` | State, the index into the family's state table. |
| `$1A`/`$1C` | x velocity (fraction / pixels), set by `$86:C8E4`/`C8F1`. |
| `$22`–`$28` | Animation script counters (README: *How animation timing is stored*). |
| `$2A` | Layout bank for frame records. |
| `$2C` | Bit 0 = facing left. |
| `$30` | Damage to take, written by the attacker's box at a hit (`$84:86E3`). |
| `$36` | Bit 0 = event, "we were hit". Shifted out (`LSR`) by every handler. |
| `$38` | Frames until the attack box appears. |
| `$3A` | Attack record pointer (bank `$81`). Bit 7 is also tested at `$84:9B4B`. |
| `$3C` | Startup counter, also used for the chain window. |
| `$58` | Pointer to the opponent's object. Separately, *direct page* `$58` (`STX $58`) is the object being worked on. |
| `$62` | Move flags, set by `$85:E79E`/`E7A6`/`E7AE`/`E7B6`. |
| `$64` | Health (P1 `$0EE4`, P2 `$0FC4`). |
| `$68`, `$6A`, `$D2` | Timers counted down at `$84:8FD4`. |
| `$78`, `$7A`, `$7C` | Hurt-box sequence: on/off, next word, start (`$86:8034`). |
| `$80`, `$D0` | Cleared when a jab starts. Not traced. |
| `$82`–`$8F`, `$BA`–`$BF` | Used by the CPU AI as scratch (`$85:82A1` writes `$8A`). **Don't use these for your own state.** |
| `$D4` | Per-turtle byte from `$81:C1BC`, stored by the jab start. Not traced. |

**No field is free.** A scan of both objects across 24 matchups found every field written at round resets, so the object has no room for new state. Keep a new move's state in your own WRAM:

- Free space at the end of bank `$7E` or `$7F` that you have checked in Mesen is never written. The game uses `$7E:8000`–`FFFF` and `$7F:` for buffers, so check first.
- Or encode it in fields the move already owns, such as `$14` and `$38`/`$3C`.

The example needs no extra state.

---

## 5. Engine routines a move calls

**On entry, all of them expect:**

- 16-bit A and index registers (`REP #$30`);
- X = fighter object;
- D = 0;
- DB = `$81`.

All of them return with `RTL`. A and Y are not preserved unless stated. X is preserved by the routines the jab uses.

| Routine | In | Does | Seen in |
|---|---|---|---|
| `$80:86AB` | A = sound number | Queue a sound effect. | jab (`$32`) |
| `$80:9F67` | A | Voice or sound by number. Not traced further. | |
| `$85:E76D` | | A = horizontal distance to the opponent. | jab |
| `$85:E77C` | | Carry = which side the opponent is on. | AI |
| `$85:E79E`, `E7A6`, `E7AE`, `E7B6` | | Set `$62` move flags, one variant each. | jab far / close |
| `$85:E5B1` | A = index | A = `$81:EC77`[index·4 + game speed]: frames at the chosen game speed. Uses Y. | jab startup |
| `$86:C96A` | Y = frame record (bank `$82`) | Show one frame now. `$86:C969` is a variant. | turtle helper `$84:9ABE` |
| `$86:C923` | Y = script, A = speed index | Start a looping script, every entry the same length (via `$85:E5B1`). | |
| `$86:C929` | Y = script, A = frames per entry | Start a looping script. Step it with `$86:C931`. | idle, walk |
| `$86:CABD` | Y = script, A = timing header (both bank `$82`) | Start a one-shot script. **Clears `$78`** (hurt sequence). | jab |
| `$86:CAEE` | | Step the one-shot script. Carry set = it has ended. | jab state |
| `$86:C8E4` / `C8F1` | Y = speed table (4 words by game speed) | Set x velocity forward or back. | walking |
| `$85:E533` | Y = attack record (bank `$81`) | Make the attack box object (P1 `$0980`, P2 `$0C00`) and place it (`$85:E2EA`). | jab state |
| `$85:E293` | Y = hurt list (bank `$82`) | Load the three hurt boxes. | standing |
| `$85:E284` | Y = pointer to a word naming a hurt list | Load that list. | sequences |
| `$86:8034` | Y = hurt sequence (bank `$82`) | `$78`=1, `$7C`=Y, `$7A`=Y+2, load the first list. The script steps it from then on. Ends `JML $85E284`. | jab |
| `$85:E7FE` | X = victim | Apply the damage in `$30`. | engine |
| `$84:86BA` | X = attack box, Y = hurt box | Overlap test. | engine |

**Back to standing:** turtles `JMP $917F` (bank `$84`, so only from bank-`$84` code; from elsewhere, `JML $84917F`). Other families have their own. Find them the same way: the state handler's carry-set branch after `$86:CAEE`.

---

## 6. Move data: records, frames, scripts, hurt boxes

The formats are in the README. They are summarised here with the bank each must be in.

| Data | Bank | Format | README section |
|---|---|---|---|
| Attack record | `$81` (read through DB) | 10 bytes: half w, half h, x fwd, y up, ?, active-time index, damage, reaction, ?, ? | *Attack boxes (damage)* |
| Hurt list | `$82` | Up to 3 entries: `00` = no box, or 4 bytes (half w, half h, x fwd, y up) | *Hurt boxes* |
| Hurt sequence | `$82` | One word per animation step, each naming a hurt list | *Hurt boxes* |
| Animation script | `$82` | Words naming frame records; bit 15 set on all but the last | *Animation scripts* |
| Timing header | `$82` | 4 bytes (one per game speed): offset to a duration list, 1 byte per script entry | *How animation timing is stored* |
| Frame record | `$82` | Layout pointer + VRAM uploads | *Frame records* |
| Piece layout | Layout bank (`$9B`, `$A6`, …, from `$2A`) | Count, then 4 bytes per piece | *Piece layouts* |

**Space:**

- **Bank `$81`** has only **87 free bytes**, at `$81:FFA9`–`FFFF`. That's room for 8 attack records.
  - For more, reuse unused record slots. The README lists 62 records that were never seen in use, but "not seen" isn't "unused".
  - Alternatively, `PHB`/`PLB` around `$85:E533` to read records from another bank. Not tried: `$85:E533` may read other bank-`$81` tables.
- **Bank `$82`** has 968 free bytes at `$82:FC38`–`FFFF`. That's room for scripts, headers, hurt lists and a few frame records.
- **Frame records** usually upload tiles from the fighter's WRAM buffer, which the load lists fill. New *poses* therefore need new tiles in the fighter's graphics streams, which the editor's Graphics streams tab can grow, plus new frame records and layouts.
- **Code** can go anywhere you can `JML`/`JSL` to. The expansion (`$C0:8000`+) is the natural place. Keep the editor's NEXT_FREE pointer (file `$200008`) up to date.

---

## 7. Rules for new code

1. **Register sizes.** The engine runs with A and X/Y 16-bit. Any `SEP #$20` must be undone with `REP #$20` before calling the engine or returning.
2. **DB = `$81`** inside fighter code. Code in `$C0` keeps the caller's DB, which is what you want. Read your own tables with long addressing (`LDA.l`, `LDA [dp],Y`) rather than changing DB. If you must change it, `PHB`/`PLB` around the part that needs it.
3. **`JSR`/`RTS` and `JMP (abs)` stay in the current bank.** From `$C0` you reach engine code only through `JSL`, or `JML` when it ends the frame for you. Bank-`$84` addresses that are `JSR`/`JMP` targets, like `$917F` or `$9B20`, can't be called from `$C0`, because they end in `RTS`. Either copy what they do, or reach them through a small trampoline in bank `$84`'s 58 free bytes (`$84:FFC6`).
4. **End the frame with `RTL`.** The dispatch reached you through a chain that started with `JSL`. Ending with `JML` to a routine that ends in `RTL` (such as `$86:8034`) also works.
5. **Keep X** = your object until you return.
6. **Write order:** start the script (`$86:CABD`) before the hurt sequence (`$86:8034`).
7. **Every state handler must check `$36` bit 0 first** (`LSR $36,X / BCC +`). Otherwise the fighter ignores being hit until the move ends. For a base family, hand over to its hit handling (turtles: `JML $849652`).
8. **Timing changes the CPU's choices.** Extra cycles anywhere in the frame change what the CPU opponent does later, through the random numbers. It isn't a bug, but it means recorded fights stop matching after a patch (14).
9. **Don't use** object fields `$82`–`$8F` or `$BA`–`$BF` for your own state (4).

---

## 8. Hooking ID 12's frame

With the 13th-fighter patch, ID 12 has the base's `$12`, so the dispatch table sends it to the base's entry. To run new code only for ID 12, take over the first instruction of the human dispatch and test the real ID:

```
83:946B  B5 12        LDA $12,X        ; original
83:946D  29 0F 00     AND #$000F
83:9470  DA           PHX              ; <- the hook returns here for everyone else
```

becomes

```
83:946B  5C xx xx xx  JML HumanDispatch
83:946F  00                            ; (left over, never executed)
```

`HumanDispatch` works out the real ID from X:

- P1 → `$1AB0`;
- P2 → `$1B00`;
- any other object → the original path.

ID 12 goes to the new code. Everyone else gets `LDA $12,X / AND #$000F` and `JML $839470`, exactly the instructions the hook replaced.

The CPU path (`$83:9510`, `B5 12 DA 0A`) can be hooked the same way for a CPU-controlled ID 12. That wasn't done (see [section 12](#12-the-cpu-opponent)).

The new frame code then:

1. reads the pad itself (`JSL $83B759`), so it sees this frame's presses;
2. decides whether one of *its* moves starts;
3. if not, continues into the base's entry **after its pad read**. For Leonardo that's `JML $848F69`: the base gets the same `$92`/`$94` and plays exactly as it would have.

The base entries after their pad reads are:

| Base | Continue at |
|---|---|
| Leonardo | `$84:8F69` |
| Michelangelo | `$84:8F7F` |
| Donatello | `$84:8F95` |
| Raphael | `$84:8FAB` |

For the other families, disassemble their entry (`$83:947D` table) and continue after the `JSL $83B759`.

---

## 9. Worked example: Power Jab

**The move:** ID 12 (Leonardo-based) presses **L and R together** while standing. It plays Leonardo's far-kick animation with a new attack box: a larger box, further forward, that does **40 damage**. It also has new hurt boxes for the move. All the data is new; the animation and the active-state handler are reused.

### 9.1 asar

```asar
; Apply after the 13th-fighter patch (base 1, Leonardo).  Assumes NEXT_FREE
; points at !Code.  tools/demo_move.py makes the same changes (with the
; 13th-fighter patch) as one IPS file.
lorom

!Code    = $C08077              ; NEXT_FREE after slot_patch.py, as a SNES address
!P1      = $0E80
!P2      = $0F60

; ---------------------------------------------------------------- hook
org $83946B
    jml HumanDispatch           ; was LDA $12,X / AND #$000F (4 of 5 bytes)

; ---------------------------------------------------------------- data
org $81FFB0                     ; bank $81 free space: attack records
PowerRec:
    db $28, $18                 ; half width 40, half height 24
    db $40, $28                 ; 64 px forward, 40 px up
    db $02, $02                 ; byte 4 (not decoded); active-time index
    db 40                       ; damage
    db $06, $00, $04            ; as Leonardo's jab $81:BD4E

org $82FC40                     ; bank $82 free space
PowerHurtSeq:                   ; one word per animation step of the script
    dw PowerHurt, PowerHurt, PowerHurt
PowerHurt:                      ; three hurt boxes max; 00 ends early
    db $0C, $18, $04, $30       ; 24x48 box, 4 fwd, 48 up
    db $0F, $18, $00, $18       ; 30x48 box, centred, 24 up
    db $00

; ---------------------------------------------------------------- code
org !Code
HumanDispatch:                  ; X = object; m=0 x=0
    cpx.w #!P1 : bne .notP1
    lda.l $7E1AB0 : bra .test
.notP1
    cpx.w #!P2 : bne .orig
    lda.l $7E1B00
.test
    cmp.w #12 : bne .orig
    jml NiseFrame
.orig
    lda $12,x                   ; the two instructions the hook replaced
    and.w #$000F
    jml $839470

NiseFrame:
    jsl $83B759                 ; pad -> $92 held, $94 new (for this player)
    lda $14,x
    cmp.w #$0002 : bne .base    ; only from standing
    lda $94
    and.w #$0030
    cmp.w #$0030 : beq PowerJab ; L and R both pressed this frame
.base
    jml $848F69                 ; Leonardo's frame, after his pad read

PowerJab:                       ; mirrors $84:9B3E..9B94 with new data
    stx $58
    stz $80,x
    stz $D0,x
    stz $62,x
    lda.w #$0016 : sta $14,x    ; jab active state: $84:9CA2 does the rest
    lda.w #$0032
    jsl $8086AB                 ; swing sound
    jsl $85E79E                 ; far-jab move flags
    lda.w #PowerRec : sta $3A,x ; record (bank $81, 16-bit pointer)
    lda.w #$0051 : sta $D4,x    ; Leonardo's $81:C1BC byte
    lda.w #$0004
    jsl $85E5B1                 ; startup frames at this game speed
    sta $38,x
    inc a
    sta $3C,x
    ldy.w #$A220                ; Leonardo's far-jab script ($82:A220)
    lda.w #$A226                ;   and its timing header
    jsl $86CABD                 ; start it (clears $78)
    ldy.w #PowerHurtSeq
    jml $868034                 ; start the hurt sequence; its RTL ends our frame
End:

org $C08008 : dl snestopc(End)  ; NEXT_FREE
```

### 9.2 Bytes (what `demo_move.py` puts in its patch)

```
83:946B  5C 77 80 C0                       JML HumanDispatch

81:FFB0  28 18 40 28 02 02 28 06 00 04     PowerRec
82:FC40  48 FC 48 FC 48 FC                 PowerHurtSeq
82:FC48  0C 18 04 30 0F 18 00 18 00        PowerHurt

C0:8077  E0 80 0E     CPX #$0E80           HumanDispatch
C0:807A  D0 06        BNE $8082
C0:807C  AF B0 1A 7E  LDA $7E1AB0
C0:8080  80 09        BRA $808B
C0:8082  E0 60 0F     CPX #$0F60
C0:8085  D0 0D        BNE $8094
C0:8087  AF 00 1B 7E  LDA $7E1B00
C0:808B  C9 0C 00     CMP #$000C
C0:808E  D0 04        BNE $8094
C0:8090  5C 9D 80 C0  JML $C0809D
C0:8094  B5 12        LDA $12,X
C0:8096  29 0F 00     AND #$000F
C0:8099  5C 70 94 83  JML $839470

C0:809D  22 59 B7 83  JSL $83B759          NiseFrame
C0:80A1  B5 14        LDA $14,X
C0:80A3  C9 02 00     CMP #$0002
C0:80A6  D0 0A        BNE $80B2
C0:80A8  A5 94        LDA $94
C0:80AA  29 30 00     AND #$0030
C0:80AD  C9 30 00     CMP #$0030
C0:80B0  F0 04        BEQ $80B6
C0:80B2  5C 69 8F 84  JML $848F69

C0:80B6  86 58        STX $58              PowerJab
C0:80B8  74 80        STZ $80,X
C0:80BA  74 D0        STZ $D0,X
C0:80BC  74 62        STZ $62,X
C0:80BE  A9 16 00     LDA #$0016
C0:80C1  95 14        STA $14,X
C0:80C3  A9 32 00     LDA #$0032
C0:80C6  22 AB 86 80  JSL $8086AB
C0:80CA  22 9E E7 85  JSL $85E79E
C0:80CE  A9 B0 FF     LDA #$FFB0
C0:80D1  95 3A        STA $3A,X
C0:80D3  A9 51 00     LDA #$0051
C0:80D6  95 D4        STA $D4,X
C0:80D8  A9 04 00     LDA #$0004
C0:80DB  22 B1 E5 85  JSL $85E5B1
C0:80DF  95 38        STA $38,X
C0:80E1  1A           INC A
C0:80E2  95 3C        STA $3C,X
C0:80E4  A0 20 A2     LDY #$A220
C0:80E7  A9 26 A2     LDA #$A226
C0:80EA  22 BD CA 86  JSL $86CABD
C0:80EE  A0 40 FC     LDY #$FC40
C0:80F1  5C 34 80 86  JML $868034
file $200008 = F5 00 20                    NEXT_FREE
```

### 9.3 What happened in Mesen

Built from the original ROM with the 13th-fighter patch (base 1) and then the Power Jab changes. That ROM is byte for byte what `demo_move.py`'s IPS produces when applied to the original. ID 12 was forced as player 1 in the scripted story fight against the CPU's Chrome Dome.

- **First run:** L+R every 60 frames from frame 3200.
  - `PowerJab` ran on every press made while standing: 28 times by frame 6000.
  - Each time, `$85:E533` built the attack box from `$81:FFB0` four frames later.
  - P1's hurt sequence stepped through `$82:FC40`, `FC42`, `FC44` (logged at `$85:E284`).
  - At frame 3745 the box hit: P2's health went from 96 to 56, exactly the record's 40.
- **Second run:** the same, plus Y every 60 frames, offset by 30.
  - Leonardo's own attack record `$81:BDE4` was used 11 times and Power Jab's 10 times. So ID 12 still plays its normal moves through the hook.
  - Power Jab hit for 40 (96 → 56), then for 36: a box that stays out loses 1 damage per frame (README). P2 went down, and round 2 started normally.
  - Screenshots at frames 3258–3272 show the far kick and the hit spark on Chrome Dome.

---

## 10. More moves: patterns

**Several moves.** Test more triggers in `NiseFrame` before falling through to the base. Use different buttons, or check `$92` (held) for a direction plus `$94` for the button.

**Moves in the air or while crouching.** Compare `$14` with the base's jump or crouch states instead of 2. Find them by logging `$14` in Mesen while the fighter jumps or crouches.

**Your own active state.** The example reuses state `$16`. A move that needs different per-frame behaviour (moving, several boxes, a projectile) needs its own handler. The turtle state table is in bank `$84` and its `$30` entries are all used, so:

- Keep your own "in my move" flag in WRAM you have checked is free (4), and set `$14` to a value the base treats harmlessly.
- In `NiseFrame`, before everything else: if the flag is set, `JML` to your handler and skip the base.
- Your handler, every frame:
  1. `LSR $36,X` → if carry, clear your flag and `JML` to the base's hit handling (turtles `$849652`).
  2. Do the move: velocity (`$86:C8E4`), box timer → `$85:E533`.
  3. `JSL $86CAEE`. If carry, clear your flag and return to standing (turtles: `JML $84917F`).
  4. `RTL`.

This pattern is not tested.

**A second attack box in one move.** Set `$38` again after the first box and give `$3A` another record. The turtles' multi-hit specials do this (not traced in detail).

**Projectiles.** Effects are separate objects (`$84:8ACD`/`8B37` spawn them using `$81:BFF5`, `BF2F`, `BF49`). Not traced.

**New animation.** Write a new script in `$82` free space that lists existing frame records, with a timing header and durations. That is cheap, for example a slower punch. New *poses* need tiles and frame records (6).

**Special-move motions.** The detectors (`$84:8013` etc.) read the input buffer that `$84:81B2` fills. To recognise a new motion, either write a detector in the same style or read `$92` history yourself in WRAM. Not traced.

---

## 11. A fighter with an entirely new move set

This route was never built. What it involves:

1. **Keep `$12` = 13.** Set the slot map entry for ID 12 to 13. Then the identity tables *and* the dispatch use slot 13, and every engine table uses its slot-13 entry.
2. **Dispatch.** Point `$83:947D` + 26 (human), `$83:951F` + 26 (CPU) and `$83:95E6` + 26 (no AI) at entries in bank `$83` (free space `$83:FEC6`). Each entry is a `JML` to your family code in `$C0`. `JMP ($0000)` in the dispatch stays in bank `$83`, so the table can't point into `$C0` directly. Each entry does what the originals do:
   - human: pad read, then your frame;
   - CPU: your AI, then your frame without the pad read.
3. **Your family code.** A state machine of your own, with a state table in your bank. It needs:
   - standing, walking (`$86:C8E4`/`C8F1` with your speed tables), crouching, jumping;
   - blocking;
   - every attack;
   - throws;
   - **getting hit** (`$36` bit 0 in every handler);
   - knockdown, getting up, win and lose poses, the round intro.
   The turtle family's states (`$84:9024`) are the model. Each one is a start routine plus a handler, like the jab in [section 3](#3-anatomy-of-a-move-the-turtles-far-jab).
4. **Engine tables.** The shared reaction code in bank `$85` reads `$12`-indexed tables (`$81:D3A0`, `D3D4`, `D40A`, `D422`, `D456`, `D48A`, `D4F4`, `D50E`, `D528`, `D542`, `D55C`, `D576`). Their slot 13 holds Leonardo's values: frames, scripts and hurt sequences for being hit, knocked down and so on. With `$12` = 13, those are what your fighter shows when hit, so they must be replaced with your fighter's own frames and scripts. What each table holds isn't decoded. The readers are listed in [thirteenth-fighter.md section 4](thirteenth-fighter.md#4-why-id-12-crashes-move-data-is-packed).
5. **Tables with no slot 13:**
   - The hit-reaction rows `$81:C44E` (read at `$84:A9EC`): row 13 is other data. Move the table to free space with a real row 13 and repoint the read.
   - The throw-victim tables (`$84:A925`…, indexed by ID through a pointer in `$1690`): add entries for ID 12, or don't let opponents throw it.
6. **Graphics.** Your own compressed streams, load lists (slot 13 of the four load-list tables), palette set, frame records, piece layouts in a bank of your own (set `$81:AE79` + 12 to it), and scripts.
7. **AI.** A routine that writes `$92`/`$94` for the CPU-controlled fighter. The turtle AI (`$85:8000`) is a state machine keyed by the fighter's own `$14` (`$85:802F`, table `$85:803E`), so it knows about turtle states only.

That is effectively writing a new fighter for the engine. Expect thousands of bytes of code, and a lot of tracing of the reaction tables first.

---

## 12. The CPU opponent

With option A, a CPU-controlled ID 12 runs the base's AI and code. The tested hook only changes the *human* path, so the CPU never uses the new move. To let it:

1. Hook `$83:9510` the same way as the human dispatch. `B5 12 DA 0A` becomes `JML CpuDispatch`. For everyone else, `CpuDispatch` does the three replaced instructions (`LDA $12,X / PHX / ASL A`) and returns to `$83:9514`.
2. For ID 12:
   - call the base's AI routine (Leonardo `JSL $858000`, with DB = `$82` as `$83:953B` does: `PHB / LDA #$82 / PHA / PLB / … / PLB`);
   - then decide whether to use the new move. For example, when standing and `$85:E76D` reports the opponent in range, sometimes write `$0030` to `$94`;
   - then run the same `NiseFrame` *without* its pad read, continuing at the base's CPU entry `$84:8F5F` instead of `$848F69`.

None of this is tested.

---

## 13. Testing in Mesen

The workflow used for everything here: Mesen 2's `--testrunner` with Lua.

- **Force the fighter:** `emu.write(0x1AB0, 12, emu.memType.snesWorkRam)` on every frame of the story lead-in (frames 1322–2950 with the scripted Start/A inputs). Player 2 is `0x1B00`.
- **See your code run:** `emu.addMemoryCallback(fn, emu.callbackType.exec, addr, addr, emu.cpuType.snes, emu.memType.snesMemory)`.
- **See boxes made:** exec on `$85:E54F` with X = `$0980` (P1's box). Y = the record.
- **See hurt sequences step:** exec on `$85:E284` with X = the object. Y = the sequence word.
- **See damage:** a write callback on `$0FC4` (P2 health), `memType.snesWorkRam`.
- **Watch WRAM by WRAM address** (`snesWorkRam`). A watch on a CPU address misses long writes to `$7E:`.
- **Read callbacks report the PC of the next instruction.** Step back over the instruction to find the reader.
- **Keep `getState()` out of hot callbacks.** Calling it thousands of times a frame makes a run stop early.
- **Generated scripts.** If you generate a driver script per run, never give a run's output the same name as a script it includes. An overwritten include runs twice, and the frame counter then advances twice per frame. This happened once while testing this example; the results above come from runs without it.
- **Compare against a ROM with the same timing.** The CPU's random choices change with any extra cycles. Use `slot_patch.py --hook-only` for a no-change baseline, or compare logged values at specific instructions rather than whole fights.

---

## 14. What was tested

**Tested in Mesen** (scripted story fight, ID 12 forced as player 1, base Leonardo, CPU opponent Chrome Dome):

- The human-dispatch hook sends ID 12 to the new code. ID 12 still played Leonardo's normal attacks through it: record `$81:BDE4`, 11 times.
- Power Jab starts only on L+R while standing, uses the new record `$81:FFB0` and the new hurt sequence `$82:FC40`, and hit for exactly the record's damage (40).
- The fight went on normally: round won, round 2 started.
- The pad bits: L = `$0020` and L+R = `$0030` in `$94`.

**Only checked against the code, not run:**

- The other fighters with the hook in place. The hook's "not ID 12" path executes exactly the two instructions it replaced, then the original code. Player 2 (Chrome Dome) went through it every frame of the tests above and played normally, but no other fighters were run.
- The patterns in [section 10](#10-more-moves-patterns), the CPU hook in [section 12](#12-the-cpu-opponent), and everything in [section 11](#11-a-fighter-with-an-entirely-new-move-set).
- The meanings marked "not traced" in sections [4](#4-the-fighter-object) and [5](#5-engine-routines-a-move-calls).
