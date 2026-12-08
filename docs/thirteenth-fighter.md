# A 13th fighter that reuses an existing move set

This is a guide to adding a playable 13th fighter to TMNT: Tournament Fighters (SNES). The fighter gets its own ID, name, graphics and colours, but borrows the moves, AI and engine data of one of the twelve existing fighters (the **base**). It covers:

- the game code that decides who is fighting;
- the patch, as an asar listing and as bytes;
- what was tested in the Mesen emulator, and what was only read from the code.

To give the new fighter moves of its own, see [new-fighter-moves.md](new-fighter-moves.md). It builds on this document.

**Addresses:**

- `$BB:AAAA` are SNES addresses (LoROM). File offset = `(bank & $7F) * $8000 + (addr - $8000)`.
- `$C0:8000` and up is the expanded half that the editor adds when the ROM outgrows 2 MiB: `$C0:8000` = file `$200000`.

**The patch:** [`tools/slot_patch.py`](tools/slot_patch.py) writes it as an **IPS patch file**. It only reads the ROM:

```
python docs/tools/slot_patch.py tf.sfc nise.ips 4     # base 4 = Raphael; default 1 = Leonardo
```

Apply `nise.ips` to a copy of the ROM with any IPS patcher (Flips, Lunar IPS), or with `ips.py` in the same folder. The patch includes the expansion to 4 MiB, so the patched ROM is 4 MiB. The script refuses an output name that doesn't end in `.ips`, and refuses a ROM whose patched sites aren't the original code. If you give it a ROM the editor has already expanded, the patch is made for that exact file and puts its code after the editor's data.

Contents:

1. [The short version](#1-the-short-version)
2. [How the game knows who is fighting](#2-how-the-game-knows-who-is-fighting)
3. [The hidden 13th slot ("NISE")](#3-the-hidden-13th-slot-nise)
4. [Why ID 12 crashes: move data is packed](#4-why-id-12-crashes-move-data-is-packed)
5. [The fix: `$12` holds the base, identity comes from the player ID](#5-the-fix-12-holds-the-base-identity-comes-from-the-player-id)
6. [The patch](#6-the-patch)
7. [Making it look like someone new](#7-making-it-look-like-someone-new)
8. [Getting it onto the select screen and into story mode](#8-getting-it-onto-the-select-screen-and-into-story-mode)
9. [Side effects and limits](#9-side-effects-and-limits)
10. [A 14th fighter and beyond](#10-a-14th-fighter-and-beyond)
11. [What was tested](#11-what-was-tested)
12. [Reference tables](#12-reference-tables)

---

## 1. The short version

- **The 13th slot already exists.** The game has a slot for **ID 12**:
  - The dispatch tables and most per-fighter tables have an entry for it, a copy of Leonardo's.
  - Its name in the name table is `NISE`.
  - It's never selectable. Forced on, the game crashes about ten frames into the fight, because the turtle move code reads per-turtle tables that have no room for it.
- **The fix in one line:** at fight start, give ID 12's fighter object the base's number in `$12`, the field almost every per-fighter lookup uses. Then send the few lookups that decide *what the fighter looks like* to the player's real ID instead.
  - The moves, AI, hit reactions, frame layouts and engine tables are the base's, so they work unchanged.
  - Graphics, palette, voice, name and HUD icon come from ID 12's own entries, which can then be repointed to new art.
- **Patch size:**
  - In the original banks: one `JML`, five `JSL`s, and seven table entries.
  - In the expanded area: 103 bytes of code and data.
  - The twelve original fighters are unaffected. For them the map is the identity, and the redirected readers return the same values. That was checked in Mesen for all twelve, see [section 11](#11-what-was-tested).
- **Tested in Mesen:** ID 12 based on Leonardo, Raphael, War and Chrome Dome, each as player 1 through a full scripted story fight, plus Raphael-based ID 12 as the CPU opponent. All ran clean: two rounds, hits both ways, the bonus screen.
- **Not done:** putting ID 12 on the select screen. The cursor and portrait code isn't traced. See [section 8](#8-getting-it-onto-the-select-screen-and-into-story-mode).

---

## 2. How the game knows who is fighting

### 2.1 IDs and where they live

| ID | Fighter | ID | Fighter |
|---:|---|---:|---|
| 0 | Leonardo | 6 | Wingnut |
| 1 | Michelangelo | 7 | Armaggon |
| 2 | Donatello | 8 | Chrome Dome |
| 3 | Raphael | 9 | Cyber Shredder |
| 4 | War | 10 | Rat King |
| 5 | Aska | 11 | Karai |
| **12** | *(unused, "NISE")* | | |

| What | Player 1 | Player 2 | Notes |
|---|---|---|---|
| Player struct | `$1AA0` | `$1AF0` | Lives across fights. |
| **Fighter ID** (struct +`$10`) | `$1AB0` | `$1B00` | Written by the select screen at `$80:AB4B`. In story mode the CPU opponent's ID comes from the story list (8.2). |
| Layout bank (struct +`$28`) | `$1AC8` | `$1B18` | `$83:A32C` sets it from `$81:AE79`[ID]. |
| Select-screen cursor (struct +`$2E`) | `$1ACE` | `$1B1E` | |
| **Fighter object** (X while its code runs) | `$0E80` | `$0F60` | One per fight, `$E0` bytes. Fields below are offsets from it. |
| Object `$12` = **ID+1** | `$0E92` | `$0F72` | Set at fight start (2.2). 0 = no fighter. |
| Object `$14` | | | Move state (index into the family's state table). |
| Object `$2A` | | | Layout bank for frame records. |
| Object `$58` | | | Pointer to the **opponent's** object. |

Almost every per-fighter lookup in the fight engine is indexed by object `$12`, which is ID+1. Slot 0 of each table belongs to "no fighter" and is never read. The game uses it as the previous table's 14th entry: `$81:886D` + 2·13 is `$81:8887`, slot 0 of the next table. That's why most tables have exactly one spare slot, slot 13, which is ID 12's.

### 2.2 Fight start: `$86:A04D`

The game copies each player's ID into its object once per fight:

```
86:A04D  AD B0 1A     LDA $1AB0        ; player 1 fighter ID
86:A050  1A           INC A
86:A051  8D 92 0E     STA $0E92        ; P1 object $12 = ID+1
86:A054  AD 00 1B     LDA $1B00        ; player 2 fighter ID
86:A057  1A           INC A
86:A058  8D 72 0F     STA $0F72        ; P2 object $12 = ID+1
86:A05B  6B           RTL
```

Registers are 16-bit (m=0, x=0). This is the hook for anything that must be set per fighter before the fight's first frame.

### 2.3 Per-frame dispatch: `$83:94F4`

Every frame the engine runs each fighter's family code through a jump table indexed by `$12`:

```
83:94F4  A9 01 00     LDA #$0001
83:94F7  8D BA 00     STA $00BA
83:94FA  A2 80 0E     LDX #$0E80       ; player 1 object
83:94FD  AD 96 00     LDA $0096        ; non-zero = player 1 is CPU-controlled
83:9500  22 0A 95 83  JSL $83950A
83:9504  A2 60 0F     LDX #$0F60       ; player 2 object
83:9507  AD 98 00     LDA $0098        ; non-zero = player 2 is CPU-controlled
83:950A  D0 04        BNE $9510
83:950C  5C 6B 94 83  JML $83946B      ; human
                                        ; CPU continues at $9510

; human: $83:946B
83:946B  B5 12        LDA $12,X
83:946D  29 0F 00     AND #$000F       ; 16 entries
83:9470  DA           PHX
83:9471  0A           ASL A
83:9472  AA           TAX
83:9473  BF 7D 94 83  LDA $83947D,X
83:9477  FA           PLX
83:9478  85 00        STA $00
83:947A  6C 00 00     JMP ($0000)      ; same bank ($83); X = object again

; CPU: $83:9510, the same without the AND (14 good entries)
83:9510  B5 12        LDA $12,X
83:9512  DA           PHX
83:9513  0A           ASL A
83:9514  AA           TAX
83:9515  BF 1F 95 83  LDA $83951F,X
83:9519  FA           PLX
83:951A  85 00        STA $00
83:951C  6C 00 00     JMP ($0000)
```

**Human table `$83:947D` (by `$12`):**

| `$12` | Entry | Code | Goes to |
|---:|---|---|---|
| 0 | `$94A1` | `RTL` | Nothing. |
| 1 Leonardo | `$949D` | `JSL $848F65 / RTL` | Turtle family, Leonardo's special detectors. |
| 2 Michelangelo | `$94A2` | `JML $848F7B` | Turtle family. |
| 3 Donatello | `$94A6` | `JSL $848F91 / RTL` | Turtle family. |
| 4 Raphael | `$94AB` | `JML $848FA7` | Turtle family. |
| 5 War | `$94AF` | `JML $83D646` | War's family. |
| 6 Aska | `$94B3` | `JML $85AC57` | |
| 7 Wingnut | `$94B7` | `JML $83C5EE` | |
| 8 Armaggon | `$94BB` | `JML $8599ED` | |
| 9 Chrome Dome | `$94BF` | `JML $84AA02` | |
| 10 Shredder | `$94CC` | `JSL $85EAE4 / RTL` | |
| 11 Rat King | `$94C3` | `JML $85CF48` | |
| 12 Karai | `$94D1` | `JSL $83E318 / RTL` | |
| **13 (ID 12)** | `$94C7` | `JSL $848F65 / RTL` | **Leonardo's entry.** |
| 14, 15 | `$949D` | | Leonardo, reachable only through the `AND #$0F`. |

**CPU table `$83:951F`:** each entry runs the CPU "brain" first, then the family code without its pad read. For example:

- Leonardo `$953B`: `PHB`, DB=`$82`, `JSL $858000`, `PLB`, `JML $848F5F`.
- Slot 13 `$95BE`: `JSL $858000 / JSL $848F5F / RTL`.

**No-AI table `$83:95E6`:** a third table, reached through `$83:95D7` from `$86:DEA4`, runs the family code without the AI.

The full tables are in [section 12](#12-reference-tables).

### 2.4 Inside a family: the turtle entry `$84:8F65`

The four turtles share one family. Their entries differ only in which special-move detectors they call:

```
84:8F65  22 59 B7 83  JSL $83B759      ; read the pad: $92 = held, $94 = new presses
84:8F69  22 C9 E8 85  JSL $85E8C9      ; common per-frame work
84:8F6D  22 13 80 84  JSL $848013      ; Leonardo special detector 1
84:8F71  22 89 80 84  JSL $848089      ; Leonardo special detector 2
84:8F75  22 54 81 84  JSL $848154      ; detector 3 (Donatello calls it too)
84:8F79  80 40        BRA $8FBB
...
84:8F5F  22 C9 E8 85  JSL $85E8C9      ; CPU entry: no pad read (the AI has set $92/$94)
84:8F63  80 5A        BRA $8FBF
...
84:8FBB  22 B2 81 84  JSL $8481B2      ; common input buffer
84:8FBF  ...                            ; timers, hit-stun check
84:9015  B5 14        LDA $14,X        ; move state
84:9017  DA           PHX
84:9018  0A           ASL A
84:9019  AA           TAX
84:901A  BF 24 90 84  LDA $849024,X    ; state handler table ($30 entries)
84:901E  FA           PLX
...                                     ; jump to the handler with X = object
```

Special detectors:

| Turtle | Detectors |
|---|---|
| Leonardo | `$848013`, `$848089`, `$848154` |
| Michelangelo | `$8481F1`, `$84835B`, `$8482D8` |
| Donatello | `$84840D`, `$848106`, `$848154` |
| Raphael | `$8481F1`, `$848254`, `$8482D8` |

The other families follow the same plan: pad read, common work, detectors, then a state machine with its own state table. War's entry is `$83:D646` and Aska's is `$85:AC57`.

---

## 3. The hidden 13th slot ("NISE")

In the original ROM, the following exist for ID 12 (`$12` = 13). They are by `$12` unless marked "by ID".

| What | Where | ID 12's entry |
|---|---|---|
| Human dispatch | `$83:947D` + 26 | `$94C7`, Leonardo's code. |
| CPU dispatch | `$83:951F` + 26 | `$95BE`, Leonardo's AI and code. |
| No-AI dispatch | `$83:95E6` + 26 | `$95C2`, Leonardo's code. |
| Graphics load lists, P1 | `$81:886D`, `$81:88A1` + 26 | Leonardo's (`$8EE2`, `$9050`). |
| Graphics load lists, P2 | `$81:8887`, `$81:88BB` + 26 | Leonardo's (`$8EF3`, `$9059`). |
| Palette set | `$81:B3DF` + 26 | Leonardo's (`$8F99`). |
| Voice | `$81:F8BB` + 26 | Leonardo's (`$0068`). |
| Layout bank (by ID) | `$81:AE79` + 12 | Leonardo's (`$9B`). |
| Name (by ID) | `$81:B0C9` → `$81:B119` | `1D 18 22 14` = **N I S E** (font `$10` = A). |
| HUD face icon (by ID) | `$81:B167`, 3 bytes per entry | Entry 12 exists. The game also uses it for a CPU player in some mode (9). |
| Engine tables, `×4` stride | `$81:D3A0`, `D3D4`, `D422`, `D456`, `D48A` | Leonardo's values. |
| Engine tables, `×2` stride | `$81:D40A`, `D4F4`, `D50E`, `D528`, `D542`, `D55C`, `D576` | Leonardo's values. |
| Effects | `$81:BF2E`, `BF48`, `BFF5` | Entries present. |
| Hit-reaction frame rows | `$81:C44E`, `$20` bytes per row | Row 13 (`$C5EA`) is **not** a real row; other data follows. |
| **Turtle move tables** | `$81:C08D`–`$81:C1E7` | **None.** 23 tables, 5 slots each (0–4). |

**Forcing ID 12:** write 12 to `$1AB0` during the story lead-in, for example with a Mesen Lua `emu.write` on every frame from 1322 to 2500.

- The fight loads, the HUD shows NISE, and Leonardo appears.
- About ten frames after his code starts, the screen fills with garbage.

Every engine table has a Leonardo copy in slot 13, and the dispatch entries are Leonardo's. So the developers set up a 13th fighter as a Leonardo clone and never finished it.

---

## 4. Why ID 12 crashes: move data is packed

The turtle family reads its per-turtle data through a few helpers in bank `$84`. All of them work the same way:

- `$00` = `$12`·2;
- then `LDA ($00),Y`, with Y = the table's address;
- the data bank is `$81`, so this reads the word at `$81:(table + 2·$12)`.

```
; $84:9ABE  frame for this turtle: Y = table -> set the frame record
84:9ABE  B5 12        LDA $12,X
84:9AC0  0A           ASL A
84:9AC1  85 00        STA $00
84:9AC3  B1 00        LDA ($00),Y      ; word at table + 2*$12, bank = DB ($81)
84:9AC5  A8           TAY
84:9AC6  5C 6A C9 86  JML $86C96A      ; set frame record Y

; $84:9ACA  looping animation script (A preserved)       -> JML $86C929
; $84:9AD8  one-shot script, table in A, script in Y     -> continues into $9AE2
; $84:9AE2  one-shot script (A preserved)                -> JML $86CABD
; $84:9AF0  speed by turtle and game speed:
84:9AF0  48           PHA
84:9AF1  B5 12        LDA $12,X
84:9AF3  0A           ASL A
84:9AF4  0A           ASL A
84:9AF5  6D 4A 19     ADC $194A        ; game speed (0-3)
84:9AF8  0A           ASL A
84:9AF9  85 00        STA $00
84:9AFB  B1 00        LDA ($00),Y
84:9AFD  A8           TAY
84:9AFE  68           PLA
84:9AFF  5C F1 C8 86  JML $86C8F1
; $84:9B20  word for this turtle:  LDA $12,X / ASL / STA $00 / LDA ($00),Y / RTS
; $84:9B28  byte for this turtle (the same, then AND #$00FF)
; $84:9B0C  layout bank: $9B, or $A6 when $12 = 3 (Donatello):
84:9B0C  A9 9B 00     LDA #$009B
84:9B0F  B4 12        LDY $12,X
84:9B11  C0 03 00     CPY #$0003
84:9B14  D0 03        BNE $9B19
84:9B16  A9 A6 00     LDA #$00A6
84:9B19  E2 20        SEP #$20
84:9B1B  95 2A        STA $2A,X
```

The 23 tables these helpers read are packed end to end from `$81:C08D` to `$81:C1E7`. Each has 5 entries (slots 0–4). With `$12` = 13, `table + 26` lands well inside later tables, so the turtle code gets data that isn't a frame record, script or speed at all.

The family also tests the turtle number directly:

- **`DEC` chains** that branch per turtle: `$84:923D`, `9447`, `95B0`, `974E`, `97C2`, `999C`.
- **Compares:**
  - `$84:9C20` `CMP #4` (Raphael).
  - `$84:9D0F` `CMP #2`, `$84:9D5C` `CMP #3`.
  - `$84:9F0D`.
  - `$84:E725`, `E787`, `E7B0` `CMP #2`.

**Code outside the family does the same.** These readers use per-fighter tables or compare `$12`:

| Reader | Uses |
|---|---|
| Hit, knockdown and recovery reactions in bank `$85`: `$85:8D8A`, `8E2C`, `8E8C`, `8EA5`, `8EB1`, `8ECD`, `8EED`, `8F1E`, `8F3E`, `90B4`, `90F9`, `914F`, `934A`, `9411` | The engine tables `$81:D3A0`–`D576`. |
| Throw-victim code `$84:A925`, `A938`, `A96C`, `A99A` | ID-indexed tables through a pointer in `$1690`. |
| `$84:A9EC` | Hit rows `$81:C44E`. |
| Effect spawner `$84:8ACD`, `8B37`, `8CF0`, `8D22` | `$81:BFF5`, `BF2F`, `BF49`. |
| `$85:DF74` | `CMP #7`: Wingnut's flight. |
| `$85:E9C0` | `CMP #9`: Chrome Dome's sounds. |
| CPU AI `$86:AC4D`, `AE24`, `A8FF`, `B029` | Compare the *opponent's* `$12` with 1 (Leonardo) or 5 (War). |

**What moving the tables would take.** The 23 turtle tables can't just be made longer, because other data follows them in bank `$81`. Moving them means repointing every `LDY #table` in the family. The non-turtle families have the same problem with their own tables, and the `DEC` chains and compares would each need a case for 13.

---

## 5. The fix: `$12` holds the base, identity comes from the player ID

### 5.1 Idea

Every reader in [section 4](#4-why-id-12-crashes-move-data-is-packed) wants data for *a fighter that exists*. So the simplest fix is to never let them see 13:

- **At fight start**, set `$12` from a 16-byte **slot map**: `$12 = slotmap[ID+1]`.
  - For IDs 0–11 the map is the identity, `0 1 2 … 12`, so nothing changes.
  - For ID 12 it holds the base's `$12`: 1 for Leonardo, 4 for Raphael, 5 for War, and so on.
- **Every move, AI, reaction, engine-table and dispatch read** then gets the base's data, exactly as when the base fights. This holds whatever family the base belongs to.
- **The readers that decide what the fighter looks like and sounds like** need the *real* identity. They are changed to compute `2·(ID+1)` from the player ID (`$1AB0`/`$1B00`) instead of `2·$12`. They then read slot 13 of their tables, ID 12's own entries.

The readers that need the real identity were found with a Mesen read callback on `$0E92` while ID 12 was forced. Five of them need changing:

| Site | Original | What it picks | Table |
|---|---|---|---|
| `$80:A48D` | `LDA $0E92 / BEQ / ASL` | P1 graphics load lists | `$81:886D`, `$81:88A1` |
| `$80:A4AD` | `LDA $0F72 / BEQ / ASL` | P2 graphics load lists | `$81:8887`, `$81:88BB` |
| `$86:A1F3` | `LDA $12,X / ASL / TAY` | Palette set | `$81:B3DF` |
| `$86:A220` | `LDA $12,X / ASL / TAY` | Palette set (a second path) | `$81:B3DF` |
| `$86:C74E` | `LDA $12,X / ASL / TAY` | Voice | `$81:F8BB` |

Some identity readers already use the ID and need no change:

- Name: `$83:AECF`, through `$81:B0C9`.
- HUD face icon: `$83:A7E2` and `$83:A828`, through `$81:B167`.
- Select-screen cursor: `$83:A4C9`.

The **layout bank** is the one ID-indexed value that must follow the *base*. Frame records name piece layouts in that bank, and the frames are the base's. `$83:A32C` sets it from `$81:AE79`[ID], so ID 12's byte there gets the base's value.

### 5.2 A design that was tried and dropped

The first version kept `$12` = 13 and stored the move-set slot in a second object field, `$8A`. It patched all 48 move-data reads in [section 4](#4-why-id-12-crashes-move-data-is-packed) to read `$8A` instead of `$12`. With ID 12 as player 1 it worked.

**Why it was dropped:** the turtle CPU AI uses `$8A` as scratch. `STZ $8A,X` at `$85:82A1` and `INC $8A,X` at `$85:82B2` run with X = the CPU fighter's object. Every CPU-controlled turtle had its move-set slot reset to 0 or 1 in its first seconds of fighting, as Mesen showed. A later scan of both fighter objects across 24 matchups found no object field that is safe to take: every field is written at round resets.

---

## 6. The patch

### 6.1 Code (asar)

```asar
; Build the 13th fighter on a COPY of the ROM that the editor has already
; expanded to 4 MiB (or use the IPS from tools/slot_patch.py instead).
; Assemble with asar: asar patch.asm copy.sfc

lorom

; ---- where the new code goes -------------------------------------------------
; The editor's expansion header is at file $200000: "TMNTTFED", then NEXT_FREE
; (3 bytes, a FILE offset) at $200008.  Put the code at NEXT_FREE and move
; NEXT_FREE past it, or the editor will hand the space to a graphics stream.
; On a freshly expanded ROM NEXT_FREE = $200010 = $C0:8010.
!Free = $C08010

!Base = 4                       ; $12 of the base fighter: 1 Leo, 2 Mike, 3 Don, 4 Raph,
                                ; 5 War, 6 Aska, 7 Wingnut, 8 Armaggon, 9 Chrome Dome,
                                ; 10 Shredder, 11 Rat King, 12 Karai

; ---- hooks in the original banks ---------------------------------------------
org $86A04D                     ; fight start (was LDA $1AB0 / INC / STA $0E92 ...)
    jml FightStart

org $80A48D                     ; P1 graphics: was LDA $0E92 / BEQ $A4AD / ASL
    jsl Gfx1                    ; returns A = 2*(ID+1), or 0 with Z set
    beq $80A4AD                 ; asar computes the new offset ($1A)

org $80A4AD                     ; P2 graphics: was LDA $0F72 / BEQ $A4C6 / ASL
    jsl Gfx2
    beq $80A4C6                 ; ($13)

org $86A1F3 : jsl IdentityY     ; palette set: was LDA $12,X / ASL / TAY
org $86A220 : jsl IdentityY     ; palette set (second path)
org $86C74E : jsl IdentityY     ; voice

; ---- ID 12's own entries (slot 13 = +26; layout bank by ID = +12) -------------
; Start them as copies of the base's; later point them at new art (section 7).
; These are Raphael's values (base 4).  slot_patch.py copies them for any base.
org $81886D+26 : dw $8F80       ; P1 load list 1   (= $81886D + 2*base)
org $8188A1+26 : dw $9092       ; P1 load list 2
org $818887+26 : dw $8F98       ; P2 load list 1
org $8188BB+26 : dw $90A1       ; P2 load list 2
org $81B3DF+26 : dw $9023       ; palette set
org $81F8BB+26 : dw $0068       ; voice
org $81AE79+12 : db $9B         ; layout bank (MUST equal the base's: $81AE79 + base-1)

; ---- new code ------------------------------------------------------------------
org !Free
SlotMap:                        ; index = ID+1, value = $12 to use
    db 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12
    db !Base                    ; ID 12
    db 1, 1                     ; 14, 15: unused, safe filler

FightStart:                     ; m=0 x=0, any DB in $80-$BF (low WRAM is mirrored there)
    phx
    lda $1AB0 : inc a : tax
    lda.l SlotMap,x : and.w #$00FF
    sta $0E92                   ; P1 $12
    lda $1B00 : inc a : tax
    lda.l SlotMap,x : and.w #$00FF
    sta $0F72                   ; P2 $12
    plx
    rtl                         ; returns to $86:A04D's caller (JML pushed nothing)

Gfx1:                           ; A = 2*(P1 ID+1), or 0 (Z set) if no P1 fighter
    lda.l $7E0E92 : beq +
    lda.l $7E1AB0 : inc a
+   asl a
    rtl

Gfx2:
    lda.l $7E0F72 : beq +
    lda.l $7E1B00 : inc a
+   asl a
    rtl

IdentityY:                      ; X = object.  Y = 2*(real ID+1) for a fighter object,
    cpx.w #$0E80 : beq .p1      ; otherwise 2*$12 exactly as before
    cpx.w #$0F60 : beq .p2
    lda $12,x : bra .j
.p1 lda.l $7E1AB0 : bra .k
.p2 lda.l $7E1B00
.k  inc a
.j  asl a
    tay
    rtl
End:

; ---- move NEXT_FREE past the code (file offset, 3 bytes) ------------------------
org $C08008 : dl snestopc(End)
```

### 6.2 The same, as bytes

These are the bytes in the patch from `tools/slot_patch.py tf.sfc nise.ips 4`, at the addresses they land on once it's applied to the original ROM:

```
C0:8010  00 01 02 03 04 05 06 07 08 09 0A 0B 0C 04 01 01     SlotMap (ID 12 -> 4)

C0:8020  DA           PHX                                       FightStart
C0:8021  AD B0 1A     LDA $1AB0
C0:8024  1A           INC A
C0:8025  AA           TAX
C0:8026  BF 10 80 C0  LDA $C08010,X
C0:802A  29 FF 00     AND #$00FF
C0:802D  8D 92 0E     STA $0E92
C0:8030  AD 00 1B     LDA $1B00
C0:8033  1A           INC A
C0:8034  AA           TAX
C0:8035  BF 10 80 C0  LDA $C08010,X
C0:8039  29 FF 00     AND #$00FF
C0:803C  8D 72 0F     STA $0F72
C0:803F  FA           PLX
C0:8040  6B           RTL

C0:8041  AF 92 0E 7E  LDA $7E0E92                               Gfx1
C0:8045  F0 05        BEQ $804C
C0:8047  AF B0 1A 7E  LDA $7E1AB0
C0:804B  1A           INC A
C0:804C  0A           ASL A
C0:804D  6B           RTL

C0:804E  AF 72 0F 7E  F0 05  AF 00 1B 7E  1A  0A  6B           Gfx2 (same with $0F72/$1B00)

C0:805B  E0 80 0E     CPX #$0E80                                IdentityY
C0:805E  F0 09        BEQ $8069
C0:8060  E0 60 0F     CPX #$0F60
C0:8063  F0 0A        BEQ $806F
C0:8065  B5 12        LDA $12,X
C0:8067  80 0B        BRA $8074
C0:8069  AF B0 1A 7E  LDA $7E1AB0
C0:806D  80 04        BRA $8073
C0:806F  AF 00 1B 7E  LDA $7E1B00
C0:8073  1A           INC A
C0:8074  0A           ASL A
C0:8075  A8           TAY
C0:8076  6B           RTL

86:A04D  5C 20 80 C0              JML FightStart
80:A48D  22 41 80 C0  F0 1A       JSL Gfx1 / BEQ $A4AD
80:A4AD  22 4E 80 C0  F0 13       JSL Gfx2 / BEQ $A4C6
86:A1F3  22 5B 80 C0              JSL IdentityY
86:A220  22 5B 80 C0              JSL IdentityY
86:C74E  22 5B 80 C0              JSL IdentityY
81:8887  80 8F    81:88A1  98 8F    81:88BB  92 90    81:88D5  A1 90   load lists, slot 13
81:B3F9  23 90    81:F8D5  68 00    81:AE85  9B                        palette, voice, layout bank
file $200008  77 00 20                                                 NEXT_FREE
```

### 6.3 Why each piece is written this way

- **`JML FightStart` / `RTL`.** `$86:A04D` is entered by `JSL`. `JML` pushes nothing, so `FightStart`'s `RTL` returns straight to that caller. The rest of the original routine is never reached.
- **Absolute stores in `FightStart`** (`STA $0E92`) use the caller's DB. Every bank this runs under (`$80`–`$BF`) mirrors low WRAM, which the original routine relies on too. The map is read with `LDA.l` so DB doesn't matter for it.
- **`Gfx1`/`Gfx2` keep the caller's flags right.**
  - The original did `LDA $0E92 / BEQ skip / ASL`.
  - The helper returns `2·(ID+1)` with Z clear, or 0 with Z set, so the caller's `BEQ` still skips when there's no fighter.
  - The `ASL` moved into the helper, which frees the byte for the moved `BEQ`: it now sits one byte later, with an offset one smaller.
- **`IdentityY`** replaces 4 bytes (`B5 12 0A A8`) with a 4-byte `JSL` and leaves Y as the original left it.
  - It returns the real identity only when X is one of the two fighter objects.
  - For any other X it does exactly what the original did, because the palette and voice routines may also be called for other objects. That wasn't seen, but the cost is two compares.
- **Long reads of the player IDs** (`$7E:1AB0`) in the helpers, because the callers' DB isn't known everywhere.
- **The routines take more cycles than the originals.** The random numbers depend on timing, so a patched ROM's CPU opponent plays differently from the original's after about frame 3175 of the test fight. That doesn't break anything, but it means a recorded fight can't be compared between the original and a patched ROM (see [section 11](#11-what-was-tested)).

### 6.4 Checksum

The editor rewrites the SNES checksum when it saves. After patching by hand, recompute it as `slot_patch.py` does (its IPS already carries the new checksum):

1. Set `$7FDC`–`$7FDF` to `FF FF 00 00`.
2. Sum every byte into 16 bits.
3. Store the sum at `$7FDE` and its complement at `$7FDC`.

Mesen ignores the checksum, but flash carts and some tools check it.

---

## 7. Making it look like someone new

Everything visual is reached through ID 12's own entries, so new art doesn't touch the base fighter. That holds as long as the new art keeps the base's tile placement (see *Graphics* in the table below).

| What | How |
|---|---|
| **Colours** | Copy the base's palette set into free space, point `$81:B3DF` + 26 at the copy, and edit it. A palette set is the list of colour blocks a fighter loads; see the README's *Palettes* section. The editor's Fighter sprites tab edits the twelve fighters' fixed palettes, so a new set has to be edited by hand for now. |
| **Graphics** | `$81:886D`/`88A1` + 26 (P1) and `$81:8887`/`88BB` + 26 (P2) name ID 12's load lists. Copy the base's lists into free space, point the four entries at the copies, and point the copies' entries at new copies of the compressed streams. The *frame records* still come from the base, because they are move data. So new art must put its tiles where the base's frames expect them: the same tile numbers and the same piece layouts. Different shapes mean new frame records, which is [option 4](new-fighter-moves.md). |
| **Name** | ID 12's name is at `$81:B119`: 4 font bytes (`$10` = A … `$29` = Z). The pointer table `$81:B0C9` (by ID) can point it at a longer string elsewhere in bank `$81`. |
| **Voice** | `$81:F8BB` + 26. Values look like sound-set offsets (`$0068` for all four turtles, `$00AC` War, `$0010` Rat King). Not decoded further. |
| **HUD face icon** | `$81:B167` + 3·12: a 24-bit pointer to `$90` bytes for VRAM word `$0B40`. A second table at `$81:B18E` holds `$30` bytes for `$0B88`. Read at `$83:A7E2`/`$83:A828`. |
| **Portrait, select-screen and story art** | Not traced. |

---

## 8. Getting it onto the select screen and into story mode

### 8.1 Select screen (not done)

**What is known.**

- **Cursor → ID.** `$83:A4D8` reads the word table `$81:ADC9`[cursor]: `0 3 2 1 7 6 8 5 4 9 10 11`, then other data.
- **ID → cursor.** `$83:A4C9` reads the word table `$81:ADB1`[ID]: `0 3 2 1 8 7 5 4 6 9 10 11`, followed by `$81:ADC9`.
- **Cursor movement** is in `$83:9E32`, `$83:80CC`, `$83:8029` and `$83:A0D1`. These were found while unlocking Rat King and Karai; see the README's *Rat King and Karai in VS mode*. They limit and wrap the cursor with immediate compares, and test `$1F94` (the boss code).

**What a 13th cursor position needs.**

1. Move both tables somewhere with room and repoint the two reads.
2. Raise every cursor limit.
3. Find where the portraits and name plates are drawn for each position. That isn't traced.

**A shortcut with no select-screen work.** Make an existing position give ID 12: change one word of `$81:ADC9` to `$000C`. The bosses' positions (9–11) are the obvious choice, because they're only reachable with the boss code.

- The select screen still shows the old fighter's portrait.
- The fight uses ID 12's name, colours and graphics.
- Not tested.

### 8.2 Story mode (not tested)

- **Opponent lists.** `$86:A37D` copies one of four 12-word opponent lists into `$19E0`. The list pointer comes from `$81:B4B0`[`$8C` & 3], and the lists are at `$81:B4B8`, `B4D0`, `B4E8` and `B500`. One list is `7 6 0 5 9 3 4 1 8 2 10 11`. Every list ends with 10 and 11, Rat King then Karai.
- **Picking the next opponent.** `$86:A3EF` takes the next opponent from `$19E0`[`$1960`]. An opponent equal to the player's own ID is handled as a mirror match (flag `$0040`).
- **Putting ID 12 in story mode:** change one list entry to `$000C`. The CPU then fights as ID 12 with the base's AI, which follows from `$12` being the base.
- **A 13th opponent** would need longer lists and a change to where the story ends. Not traced.

### 8.3 VS mode

VS mode uses the same select screen as [8.1](#81-select-screen-not-done).

---

## 9. Side effects and limits

| Effect | Why | Matters? |
|---|---|---|
| Opponents' AI treats ID 12 as the base. | The AI compares the opponent's `$12` (`$86:AC4D`, `AE24`, `A8FF`, `B029`). | No: ID 12 moves like the base. |
| ID 12 against its own base gets no alternate palette. Seen with Chrome Dome-based ID 12 against Chrome Dome: both used the same colours. | The mirror-match check apparently compares IDs (12 vs 8), not `$12`. Not traced. | Only cosmetic. With new colours for ID 12 it no longer shows. |
| A CPU-controlled turtle-based ID 12 uses the turtles' CPU palette variant. | `$86:A1D6` adds 8 to the palette when `$12` < 5 and the player is CPU-controlled. | Same as the base. Give ID 12's palette set a matching second half, or patch the check. |
| HUD icon entry 12 is shared. | `$83:A7E2`/`A828` use entry 12 when `$0158` is set and the player is CPU-controlled. What `$0158` means isn't known. | A new icon for ID 12 may also show in that case. |
| Identity readers not found yet. | The read callback only sees code that ran in the tested fights: a story fight and the bonus screen. Win quotes, endings and VS screens weren't run with ID 12. | Those may show Leonardo's data, because ID 12's entries are Leonardo copies, or may read past a table. |
| The slot-13 dispatch entries are no longer used. | `$12` is never 13. | They become free for [option 4](new-fighter-moves.md). |

---

## 10. A 14th fighter and beyond

The slot-map approach scales to more fighters only as far as there are identity entries for them:

- **ID 13 has none.** The per-fighter tables have exactly one spare slot, and ID 12 uses it.
- **Moving a table isn't enough on its own.** Every identity table indexed by ID or `$12` would have to move to free space with room for more entries:
  - graphics load lists `$81:886D`/`8887`/`88A1`/`88BB`;
  - palette sets `$81:B3DF`;
  - voice `$81:F8BB`;
  - layout bank `$81:AE79`;
  - name pointers `$81:B0C9`;
  - HUD icons `$81:B167`/`B18E`.
- **Their readers then need repointing:**
  - the five sites in [5.1](#51-idea), already rewritten above;
  - `$83:A32C`, `$83:AECF`, `$83:A7E2`, `$83:A828` and `$83:A4C9`;
  - any reader not found yet.
- The slot map gets more entries, one per new ID, each naming a base.
- The engine tables (`$81:D3A0`…) need no change, because `$12` never goes past 12.

None of this has been done. Find each table's readers first, with Mesen read callbacks on the table, as for `$0E92` above.

---

## 11. What was tested

**Setup:**

- Mesen 2 headless with Lua scripts, on copies of the ROM in a scratch folder. The original ROM was never written.
- The story fight was scripted with fixed inputs (Start, Start, then A every 40 frames).
- The fighter IDs were forced with `emu.write` on every frame from 1322 to 2950. The fight starts at frame 2731.
- Each run went to frame 9000.

**Tested in Mesen:**

- **The original fighters are unaffected.** This was checked on a ROM with all of the code installed and ID 12 mapped to 13 (`--hook-only`), against the original ROM, for twelve matchups (player 1 = ID *i*, player 2 = ID *i*+5). At the instruction after each rewritten site, the value the game goes on with was logged: A after the graphics sites, Y after the palette and voice sites. The logs were identical for all twelve fighters, as player 1 and as player 2. In the tested fights only the graphics sites and the `$86:A1F3` palette site ran. `$86:A220` and the voice site didn't run before frame 3170.
- **ID 12 as player 1**, logged at frames 3300 and 8990, with screenshots every 500 frames:

  | Base | Result |
  |---|---|
  | Leonardo (`$12`=1) | Leonardo's sprite and blue palette, Leonardo's moves. |
  | Raphael (`$12`=4) | Raphael's sprite, red mask and moves. |
  | War (`$12`=5) | War's sprite and purple palette. |
  | Chrome Dome (`$12`=9), against Chrome Dome | Clean sprites, same colours for both (see [section 9](#9-side-effects-and-limits)). |

  Every run fought two rounds with hits both ways, reached the bonus screen (or time-over), had the HUD name NISE, and showed no garbage.
- **ID 12 as the CPU opponent** (base Raphael, player 1 forced to Leonardo): ID 12 had `$12`=4, played as Raphael with Raphael's AI, and the fight ran clean.
  - The first two screenshots, during loading, show scattered tiles. The original ROM shows the same tiles when player 2 is forced to Raphael, so they come from forcing the ID, not from the patch.
- **Why the layout-bank byte matters.** Without the `$81:AE79` + 12 byte, a War-based ID 12 got Leonardo's layout bank (`$9B` instead of `$A6`) in object `$2A`, and its sprite was drawn from wrong pieces. A WRAM diff against a real War fight found it.
- **Why `$8A` was dropped.** With the first design, Mesen showed the turtle AI writing `$8A` of a CPU-controlled turtle at `$85:82A3`/`$85:82B4` (the PC after the store), for every turtle.

**Only checked against code, not run:**

- The select-screen and story-list changes in [section 8](#8-getting-it-onto-the-select-screen-and-into-story-mode).
- The `$86:A220` palette path and the voice path with ID 12.
- Screens outside the fight with ID 12: VS screen, win quotes, endings.
- Every special move of every base. The scripted fight presses A, and the CPU did some specials against ID 12. Since `$12` is the base, all move code runs exactly as it does for the base.

**Comparing patched ROMs.** Any added cycles change the CPU's random choices, from about frame 3175 of the test fight. So a patched ROM and the original can't be compared by recording a whole fight. To compare, use a ROM with the same code but ID 12 mapped to itself (`slot_patch.py --hook-only`), or log values at the patched sites, as above.

---

## 12. Reference tables

**Turtle state handlers `$84:9024` (state `$14` → handler in bank `$84`):**

```
0:90D2 1:9143 2:925B 3:9263 4:9252 5:9483 6:948C 7:9537 8:9537 9:9675 A:9688 B:969A
C:96B4 D:96D8 E:9719 F:973A 10:95E6 11:9739 12:9790 13:98FE 14:9F02 15:9E8D 16:9CA2
17:9CB6 18:9CD1 19:9C78 1A:9D8E 1B:9DA3 1C:8FD4 1D-20:9E8D 21:9213 22:941B 23:A0C4
24-27:A0F4 28:A2AD 29:A120 2A:A120 2B:A5A7 2C:A1E1 2D:A3E7 2E:A33B 2F:A0F4
```

**CPU dispatch `$83:951F` (by `$12`):**

```
0:94A1 1:953B 2:954D 3:955F 4:9571 5:9583 6:9595 7:959D 8:95A5 9:95AD 10:95C7 11:95B6
12:95CF 13:95BE   (14 and 15 read past the table)
```

**No-AI dispatch `$83:95E6` (by `$12`):**

```
0:94A1 1:9549 2:955B 3:956D 4:957F 5:9591 6:9599 7:95A1 8:95A9 9:95B1 10:95CB 11:95BA
12:95D3 13:95C2
```

**Identity tables (by `$12` unless marked), original values:**

```
$81:886D  FF22 8EE2 8F04 8F34 8F80 8FB0 9014 9028 8FC4 9000 8FD8 8FEC 903C | 8EE2   P1 list 1
$81:88A1  8EF3 9050 9062 9074 9092 90B0 9116 9134 90CE 9104 90E0 90F2 916A | 9050   P1 list 2
$81:8887  8EE2 8EF3 8F1C 8F5A 8F98 8FBA 901E 9032 8FCE 900A 8FE2 8FF6 9046 | 8EF3   P2 list 1
$81:88BB  9050 9059 906B 9083 90A1 90BF 9125 914F 90D7 910D 90E9 90FB 9173 | 9059   P2 list 2
$81:B3DF  0000 8F99 8FC7 8FF5 9023 90ED 90DD 90A5 90CD 9051 90BD 90FD 9161 | 8F99   palette set
$81:F8BB  A852 0068 0068 0068 0068 00AC 00E4 00B4 0058 0098 0010 00D0 0100 | 0068   voice
$81:AE79  9B 9B 9B 9B A6 A6 B8 88 88 88 A6 B8 | 9B            layout bank, by ID (0-11 | 12)
```

The value after `|` is slot 13, ID 12's. Slot 0 of each table is the previous table's slot 13.

**Free space in the original banks** (runs of `$FF` at bank ends):

| Range | Bytes | Good for |
|---|---:|---|
| `$87:F499`–`$87:FFFF` | 2919 | Data. |
| `$86:FB55`–`$86:FFFF` | 1195 | Code that uses bank-`$86` routines with `JSR`. |
| `$82:FC38`–`$82:FFFF` | 968 | Frame records, scripts, hurt lists (these must be in bank `$82`). |
| `$87:DC43`–`$87:DFFF` | 957 | |
| `$80:FDBE`–`$80:FFAC` | 495 | Stop before the header at `$FFB0`. |
| `$88:FEA2`–`$88:FFFF` | 350 | |
| `$83:FEC6`–`$83:FFFF` | 314 | Dispatch trampolines (`JMP ($0000)` stays in bank `$83`). |
| `$85:FF61`–`$85:FFFF` | 159 | |
| `$81:FFA9`–`$81:FFFF` | 87 | Bank `$81` is otherwise full; attack records live here. |
| `$84:FFC6`–`$84:FFFF` | 58 | |
| Expansion `$C0:8000`+ | ~2 MiB | Anything reached with `JML`/`JSL` and long addressing. Use the editor's NEXT_FREE pointer (file `$200008`). Allocations don't cross a 32 KiB bank. |
