# Tournament Fighters editor

A desktop editor for *Teenage Mutant Ninja Turtles: Tournament Fighters* (SNES, USA, headerless 2 MiB FastROM LoROM, internal title `T.M.N.T.5`): fighter sprites and their pieces, animation timing, walking speeds, attack damage, starting health, Rat King and Karai in VS mode, the game's text, the fight stages (layout, tiles and colours), the colours of the other screens, and every compressed graphic (title, menus, stages, portraits).

## Run

```
mvn package
java -jar target/SNESTurtleTouramentEditor-1.0-SNAPSHOT.jar "path\to\Teenage Mutant Ninja Turtles - Tournament Fighters (USA).sfc"
```

The ROM path is optional. Without it, the editor reopens the last ROM you used. Requires JDK 25.

**Tests:** `mvn test` runs the format tests. Tests that need the game (stream round trips, frames, stages, text, a save that moves a stream, and every tab built and painted headless) run only when you give the ROM: `mvn test "-Dtmnt.rom=path\to\rom.sfc"`. They only read it; anything saved goes to a temporary folder.

## Fighter sprites tab

The animation frames of all twelve fighters, built from their pieces as the game draws them, in their real colours.

- **Pick a frame:** choose a fighter, then a frame from the thumbnails. Thumbnails are labelled with the frame's record address in bank `$82`. **Play** runs the longest animation script the frame is in, at a fixed speed. The Animations tab plays scripts with the game's own timing.
- **Edit:** draw with Pencil, Fill or Picker. A right-click picks a colour. A dotted line surrounds the pixels drawn in the selected colour (not colour 0, which is transparent). The Graphics streams sheet does the same for its paint colour.
  - Every pixel maps back to the stored tile it comes from, which is either a decompressed graphics stream or an uncompressed ROM chunk. Your edits are what the game will show.
  - Pixels with no tile data behind them aren't editable. The line under the frame says so when you hover over one.
- **Shared graphics:** the info line says where the frame's tiles come from. It warns, in orange, when painting changes other fighters too.
  - All four turtles load the stream `$92:8000` with their common poses, so painting those frames changes every turtle.
  - The common turtle poses are listed under each turtle.
- **Mark tiles from earlier frames:** a record uploads only the tiles that changed, so some of a frame's tiles were put in VRAM by an earlier frame of the animation. They are still editable, and painting them changes that earlier frame too.
- **Palette:** palette 0 is the fighter's own and the one you draw with. Double-click a swatch to edit the colour in the ROM; the edit can be undone.
  - Palettes 1 and 2 are shown because some pieces use them, such as weapons and effects. Several fighters share them, so they aren't edited here.
- **Export PNG / Import PNG:** round-trip a whole frame through another paint program.
  - Exported PNGs are indexed and keep their colour numbers. Colour 0 is transparent.
  - Other PNGs are matched to the nearest palette 0 colour.
  - An imported image must be the frame's exported size.
- **Piece outlines** show how the frame is cut into 8x8 and 16x16 hardware sprites. The faint cross marks the fighter's position (its feet).
- **Pieces tool:** click a piece to select it (cyan outline), then drag it, or use the arrow buttons or arrow keys, to move it one pixel at a time. **Flip H** and **Flip V** flip it. This edits the frame's layout, so the panel warns when several frames share that layout; they all change.

**Undo/redo:** Ctrl+Z / Ctrl+Y.

**Save:**
- It recompresses every edited stream and writes it back in place.
- If a stream no longer fits, it moves the stream to an expanded 4 MiB ROM and tells you.
- It fixes the header checksum, and the first time it overwrites a file it keeps a `.bak` of the original.

**Checked in Mesen:** an edited ROM saved by the editor was run into a fight.
- The painted pixels and the edited palette colour appeared on Leonardo.
- His whole WRAM graphics buffer (`$7E:6000–$FDA5`) matched what the editor expected, byte for byte.

## Animations tab

A fighter's animation scripts, each with its frames and how long each frame is shown.

- **Scripts:** the list shows each script the game starts, labelled *timed* (per-frame durations), *even* (every frame the same length, editable), *even, seen in Mesen* (the game works the length out in code, so it is shown but not editable) or *timing unknown*. The editor's script scan also finds every tail of a script; those are left out.
- **Frames:** the Frame column picks which of the fighter's frames an entry shows.
- **Durations:** in frames (60 a second), one column per game speed (the Options setting; 0 is the default). 255 holds the frame. When several moves start the same script with different timing headers, pick the header above the table. The note under the table names other scripts that share the header; they change too.
- **Even scripts:** every frame lasts the same time and the script loops (idle, walking). Depending on the script, the editor changes either the frame count itself or the row of a table shared with attack records.
- **Play** runs the script with the game's timing at the chosen game speed.
- **Coverage:** timings are known for 259 of the 362 scripts listed (72%). The rest weren't reached in the traces (see "How animation timing is stored").

## Stats tab

- **Walking speed:** forward and backward, in pixels per frame, for each game speed.
- **Attack boxes:** every attack record of the fighter, with its damage, box size and offset, and the bytes not yet decoded. Grey rows weren't seen in use in the traces. Damage is 0–96, the length of the health bar. Width and height are half sizes (the box reaches that far each side of its centre).
- **Hit-box preview:** pick a row to see the box (red) over the fighter, on the frame the game was showing while that box was out. That frame is marked "shown with this box"; any other frame of the fighter can be picked.
  - The yellow dot is the fighter's origin (its x position, on the ground line). The box's centre is the X offset in front of it and the Y offset above it.
  - Drag inside the box to move it. Drag an edge to resize it, or right-drag anywhere to set both half sizes. Each drag is one undo step.
  - **Facing left** mirrors the frame and the box, as the game does.
  - **Hurt boxes** (green) are where the fighter can be hit on the frame shown: the list the game had loaded while that frame was on screen. They can be dragged the same way. A list is often shared by several frames (the info line says how many), and an edit changes it for all of them. Frames that weren't traced show no hurt boxes.

## Game tab

- **Rat King and Karai selectable in VS mode:** the same as entering the controller 2 code (X, Up, Y, Left, B, Down, A, Right, X, Up), but always on. On the VS select screen, press Left from Leonardo to reach Karai, then Rat King.
- **Starting health (every fighter):** the game uses 96. Less starts with the bar partly empty; more shows a full bar until health drops below 96.

## Text tab

Every string of the game's text: story scenes, the tournament host, win quotes, menus and HUD words.

- **Find:** filters by text or address.
- **Edit:** select a row, change the text below, then **Apply**. Use letters, digits, space, `, . ? ! '` and new lines. Codes the editor can't name (such as quotes) show as `{XX}` and can be typed that way.
- **Length:** a string can get shorter or stay the same length, not longer. The counter shows bytes used and the room the string has. A string that was shortened and saved has less room the next time the ROM is opened.
- **Position:** menu and HUD strings start with a screen position. It's shown in its own column and isn't edited.

## Stages tab

The twelve fight stages, drawn from the ROM the way the game builds them. Each one is labelled with the fighters whose home stage it is.

- **What you see:** both background layers. BG1 is in front and BG2 behind, and tiles marked "in front of sprites" are drawn last. **Show BG1** and **Show BG2** hide a layer; **Grid** shows the 8×8 tile grid, or the 32×32 block grid with yellow lines between screens on block-built layers.
- **Edit:** choose the layer to edit, then a mode. In every mode left-click (or drag) edits and right-click picks up what's under the mouse.
  - **Tiles:** puts the brush (tile number, palette 0–7, flips, and whether it goes in front of sprites) in a tile position. Pick a tile from the sheet on the right, which is drawn in the brush's palette.
  - **Blocks:** on block-built layers, puts a 32×32 block in a screen position.
  - **Pixels:** paints the tile under the mouse in the colour chosen below the tile sheet. Every place that uses the tile changes.
- **Colours:** the stage's eight background palettes. Click a colour to choose that palette and paint colour; double-click it to change it in the ROM.
- **Sharing:** the status line says what you're pointing at. On block-built layers that includes the block, which screen it's in, and how many cells use it. Editing a tile inside a block changes every cell that uses that block. Editing a block cell changes the screen, so every place in the screen list that shows it. A block that's a flipped copy of another is edited through the block it copies.
- **Save:** edits go into the stage's compressed streams and are recompressed on save, like the Graphics streams tab. Colours are written straight into the ROM.

## Graphics streams tab

Every compressed graphic the game loads: fighters, title screen, menus, select screen, stages, portraits and story scenes (514 streams).

- **Pick a stream:** the list shows its address, its decompressed and compressed sizes, how many load-list entries name it, and the fighters that use it. The line above the tiles says where it is loaded to.
- **Edit:** the tiles work like the Tile sheet tab: left-click paints, right-click picks a colour. Choose 4 or 2 bits per pixel.
- **Colours:** choose greyscale, a fighter, a stage's colours, or any of the game's 78 palette sets (the title screen, select screen and others are named). **Palette** picks which of the set's 16 CGRAM palettes to draw with; backgrounds use 0–7. Selecting a stage's tile stream switches to that stage's colours. The strip below the tiles shows the 16 colours: click one to paint with it, double-click to change it in the ROM.
- **Plane-split streams:** 33 streams (most stage tiles) are stored with each tile row's two bit-plane pairs apart (header bit 15). They are shown and edited as the game puts them in video memory and split again on save.
- **Fighter streams:** they are chains of chunks, each a 2-byte size followed by tiles, so their tiles can start 2 bytes off a multiple of 32. Use **+1 byte** to line them up. The Fighter sprites tab is easier for these.
- **Save:** edited streams are recompressed. Unedited, 508 of the 514 recompress into their old space (the other 6 share bytes with another stream, so they always move); a stream that doesn't fit after editing moves to the expanded ROM and every load list naming it is repointed. A stream that would have to move but that no load list names (so nothing could be repointed) isn't saved: the save report says so and the edit stays in the editor.

## Tile sheet (ROM) tab

Raw tiles at any ROM address, for the few graphics that aren't compressed (some fighter chunks are). Type an address like `$90:8000` and press **Go**. The colour choices and the colour strip work as on the Graphics streams tab.

## How the game stores fighter sprites (found by tracing the game in the Mesen emulator)

Addresses are CPU addresses (FastROM banks `$80` and up; file offset = (bank & `$7F`) × `$8000` + (address − `$8000`)). WRAM addresses are `$7E:xxxx` / `$7F:xxxx`.

### The twelve fighters

Character IDs (RAM `$1AB0` after picking a fighter; the bosses were reached by forcing the ID):

| ID | Fighter | Layout bank | Palette 0 | Palette 1 (7 colours) | Palette 2 |
|---|---|---|---|---|---|
| 0 | Leonardo | `$9B` | `$89:87BE` | `$89:87FE` | `$89:880E` |
| 1 | Michelangelo | `$9B` | `$89:889E` | `$89:87FE` | `$89:88EE` |
| 2 | Donatello | `$9B` (moves also use `$A6`) | `$89:890E` | `$89:87FE` | `$89:895E` |
| 3 | Raphael | `$9B` | `$89:882E` | `$89:87FE` | `$89:887E` |
| 4 | War | `$A6` | `$89:8AB0` | `$89:AB78` | none |
| 5 | Aska | `$A6` | `$89:855C` | `$89:AB78` | `$89:859C` |
| 6 | Wingnut | `$B8` | `$89:8B30` | `$89:AB78` | `$89:8B50` |
| 7 | Armaggon | `$88` | `$89:84F2` | `$89:8532` | none |
| 8 | Chrome Dome | `$88` | `$89:897E` | `$89:AB78` | `$89:899E` |
| 9 | Cyber Shredder | `$88` | `$89:8452` | `$89:AB78` | `$89:8472` |
| 10 | Rat King | `$A6` | `$89:8620` | `$89:AB78` | `$89:8660` |
| 11 | Karai | `$B8` | `$89:8BB0` | `$89:8BD0` | `$89:8BF0` |

- **Layout bank:** table `$81:AE79` + ID (16 entries: `9B 9B 9B 9B A6 A6 B8 88 88 88 A6 B8 …`), copied into the object's `$2A` (`$0EAA` for player 1) and read at `$83:A330`. The bank really belongs to the animation: Donatello's moves read layouts from `$A6` (seen in a Mesen dump of `$0EAA`).
- **Load lists:** `$81:886D` + (ID+1)×2 is a pointer into bank `$87` to the list that loads the fighter's graphics when it is player 1; `$81:8887` is the same for player 2. Read at `$80:A496` / `$80:A4B6`, selected by `$80:A48D` from `$0E92` (ID + 1).

### Palettes

- **Colour format:** 15-bit BGR words (`0BBBBBGG GGGRRRRR`); colour 0 is transparent and isn't stored.
- **Records:** a palette record is a word holding the byte count − 1 (`$1D` = 15 colours, `$0D` = 7), then the colours. The table addresses above point at colour 1, so Leonardo's record starts at `$89:87BC`.
- **Loading:** the palette loader at `$80:A894` reads 3-byte commands, such as `BC 87 10` at `$81:8BAE`: a pointer into bank `$89`, then the CGRAM palette × 2, relative to the player.
- **Which CGRAM palettes:** player 1 uses OBJ palettes 8, 9, 10 and player 2 uses 12, 13, 14, for piece palettes 0, 1, 2. Palettes 11 and 15 hold shared effects.
- **Palette 1:** only 7 colours are the fighter's own. Colours 8–15 are the same for every fighter: `035E 027E 329E 084A 001F 0000 7BFF 7E60`.
- **How this was checked:** each address was found by forcing each ID in Mesen, dumping CGRAM in a fight and finding the colours in bank `$89`. Two exceptions:
  - Cyber Shredder's palette 2 matched only 4 colours, probably caught mid-effect. Its record header at `$89:8470` says 15 colours.
  - Palette 1 at `$89:AB78` has no record header in front of it, so it may sit inside another table. Edit it with care.

### Compressed graphics

The streaming decompressor is at `$80:A2E7`–`$80:A48B`, with its inner loop at `$80:A31E`. It is the same command set as Turtles in Time, and decompressing Michelangelo's stream `$A3:8000` matched the 39,846 bytes in WRAM byte for byte.

- **Header:** a 16-bit word. Bits 0–14 are the size of the whole stream, header included. Bit 15 marks tiles stored plane-split; no fighter stream sets it (see "How the stages are stored").
- **Ring buffer:** output goes through a 1 KiB ring buffer that starts zeroed. Output byte *k* lands at ring position *k* & `$3FF`.
- **Commands:**
  - `$00–$7F` + 1 byte: copy (*b*>>2)+2 bytes from ring position ((*b*<<8 | *next*) − `$3DF`) & `$3FF`.
  - `$80–$9F`: *b* & `$1F` literal bytes follow. `$80` itself means 256: the count is 8 bits, decremented before the test (`DEC $0E` / `BEQ` at `$80:A40B`). No stream a fighter or stage loads uses it, and the editor's compressor never writes it.
  - `$A0–$BF`: (*b*&`$1F`)+2 pairs of a zero byte and a literal byte.
  - `$C0–$DF` + 1 byte: that byte repeated (*b*&`$1F`)+2 times.
  - `$E0–$FE`: (*b*&`$1F`)+2 zero bytes.
  - `$FF` + *n*: *n*+2 zero bytes.

The editor's compressor uses an optimal parse. Every fighter stream recompresses smaller than the original, so edits are normally written back in place.

### Load lists (bank `$87`)

A list has two header bytes, then 7-byte entries ended by `$FF`: a 24-bit WRAM destination, the 24-bit address of a compressed stream, and a flag byte. The loader is `$80:98DB`. Entries load in order, so a later one overwrites an earlier one where they overlap.

- **Player 1 vs player 2:** the player 1 list fills `$7E:6000–$7E:FFFF`. The player 2 list loads the same streams to `$7F:6000–$7F:FFFF`.
- **Shared turtle stream:** all four turtles load `$92:8000` to the start of their buffer. It holds the body poses they share, so editing it changes all four turtles.
- **Stream lists:**
  - Leo: `$92:8000`→`$6000`, `$92:A31C`→`$908C`.
  - Mike: `$A2:8000`→`$C400`, `$92:8000`→`$6000`, `$9A:E9B0`→`$908C`.
  - Don: `$A5:B08A`→`$B700`, `$92:8000`→`$6000`, `$A2:DFAF`→`$908C`, `$95:FC4D`→`$FC50`, `$95:FD8E`→`$FDF0`.
  - Raph: `$A0:A04D`→`$908C`, `$A0:8000`→`$D530`, `$92:8000`→`$6000`.
  - The other fighters load one stream each: War `$A7:8000`, Aska `$B4:8000`, Wingnut `$B9:8000`, Armaggon `$91:894C`, Chrome Dome `$A3:8000`, Shredder `$8E:8000`, Rat King `$B0:8000`, Karai `$BC:8000`.
- **Tile chunks:** each stream decompresses to a chain of tile chunks. A chunk is a 16-bit byte count followed by that many bytes of 4bpp tiles.

### Frame records (bank `$82`)

A frame record says what to copy to sprite VRAM and which piece layout to draw. It is read by `$86:C96A`, which is called from `$83:949D` for player 1 (object `$0E80`) and `$83:95B1` for player 2 (object `$0F60`).

- **First word:** the layout pointer.
- **Upload entries when bit 15 of the first word is set:** each entry is 4 bytes: a 16-bit pointer, a bank, and a first tile number. Bank `$80`+ means a ROM address (an uncompressed chunk, same size-word format). Bank 0 means the fighter's WRAM buffer.
- **Upload entries when bit 15 is clear:** each entry is 3 bytes (pointer, tile) and all come from the WRAM buffer. The layout pointer is the word with bit 15 set.
- **End of the list:** the entry whose tile number is 0 is the last.
- **Where tiles go:** each pointer names a chunk. The chunk's tiles are copied to the fighter's sprite VRAM starting at the given tile: tile *t* is at VRAM word `$6000` + *t*×16 for player 1, or `$7000` + *t*×16 for player 2. A fighter has 128 tiles.
- **Partial uploads:** a record uploads only what changed. A frame can draw tiles that an earlier frame of its animation uploaded.

Example, Leonardo's idle `$82:9AAA`: layout `$9B:A2D7`, then uploads `$6284`→tile `$20`, `$6142`→`$10`, `$6000`→`$00`.

### Animation scripts (bank `$82`)

A script is a list of 16-bit record addresses. Every entry has bit 15 set except the last. For example, `$82:A148` is `9AAA 9AB5 9AAA 1AC0`. Scripts started through `$86:C923` (stepped by `$86:C931`) loop after the last entry; scripts started through `$86:CABD` (stepped by `$86:CAEE`) end there and hand back to the move's code.

- **Durations:** see "How animation timing is stored".
- **Script tables:** scripts are picked through per-fighter tables. One of them is `$81:C0CD`, with 4 script pointers per row, read at `$84:9AD2` and `$84:9AE1`.
- **How the editor finds frames:** it doesn't follow those tables. It finds each fighter's frames from the data, by scanning bank `$82` for scripts whose records are all valid for that fighter. The rules are in the comment on `FrameCatalog`.
- **Ownership pitfall:** a frame that uploads only from `$6000` fits every fighter, because every buffer starts with a chunk there. Cyber Shredder's `$82:AC3C` is one. Such frames are given an owner only through the scripts they appear in. Without that rule, Shredder's 20 ROM-only frames were listed for all twelve fighters.

### Piece layouts

A layout is a count byte, then 4 bytes per piece: y (low 8 bits), x (signed), tile, attributes. The OAM builder that reads them is at `$80:95E6`/`$80:961E`.

- **Attribute byte:** it is the OAM attribute byte, except that the two priority bits are reused.
  - Bit 4 = 16×16 piece.
  - Bit 5 = sign of y.
  - Bits 7/6 = vertical/horizontal flip.
  - Bits 3–1 = piece palette (0–2 above; the game adds the player's base palette).
  - Bit 0 = tile bit 8.
- **Drawing order:** the first piece is drawn on top.
- **Offsets:** relative to the fighter's feet, facing right.
- **16×16 pieces:** they use tiles *t*, *t*+1, *t*+16 and *t*+17, as the hardware does: the column wraps within the 16-tile row and the row within the 256-tile name table, so bit 8 (the attribute's tile bit) never changes.

### ROM space and expansion

The ROM is almost full; the largest gap is about 2.9 KB at the end of bank `$87`. If an edited stream recompresses larger than its old space, the editor grows the ROM to 4 MiB and moves the stream there.

- **How the expansion maps:** file `$200000–$3FFFFF` appears at banks `$C0–$FF`, `$8000–$FFFF`. The header's ROM-size byte `$7FD7` becomes `$0C`.
- **Repointing:** every load-list entry naming the moved stream is repointed.
- **Bookkeeping:** a header at file `$200000` (`TMNTTFED` + next free offset) records the space used.
- **Checked in Mesen:** markers written to the new space read back through `$C0:8000` and `$FF:8000`, and the game still runs.

## How animation timing is stored (traced in Mesen)

There are two ways to start a script. The object's `$22` is the frame counter, `$24` the reload value or duration pointer, `$26` the next entry, `$28` the start or entry number.

**Timed scripts (most moves).** `$86:CABD` takes Y = script and A = a *timing header*, both in bank `$82`.
- **Header:** 4 bytes, one per game speed (RAM `$194A`, 0–3). Byte *s* is the offset from the header to that speed's duration list.
- **Duration list:** one byte per script entry, in frames. `$86:CAEE` counts `$22` down and, when it runs out, shows the next entry and loads the next duration (`$86:CB3B`). 255 effectively holds the frame.
- **Sharing:** lists of different headers may overlap, and a script can be started with different headers by different moves (`$82:A334` is started with `$A33C` and with `$A350`).
- **Where headers are:** usually right after their script, but often not, so the editor uses a list: the immediates of every `LDY #script / LDA #header / JSL $86:CABD` in the ROM (68), plus every pair logged by an exec hook on `$86:CABD` while each of the 12 fighters played a long fight (240). 272 pairs in all, for 257 scripts.
- **Example:** Leonardo's `$82:A47C` has 6 entries and header `$A488` (offsets 4, 10, 16, 22). Speed 0 is 4, 4, 4, 8, 6, 6 frames.
- **Checked in Mesen:** with that list set to 30, the counter was loaded with 30 at each entry and the entries changed exactly 30 frames apart (originally 4, 4, 4, 8, 6, 6 apart).

**Even scripts.** `$86:C929` takes Y = script and A = frames per entry; every entry lasts that long and the script loops (`$86:C931` steps it). `$86:C923` first turns an index into frames with `$85:E5B1`: byte index×4 + game speed of the table at `$81:EC77`, the same table attack records use. Row *n* starts with *n*, so at speed 0 the index is the frame count.
- **Editable:** where the number is an immediate: `LDY #script / LDA #index / JSL $86:C923`, `LDA #index / JSL $85:E5B1 / LDY #script / JSL $86:C929` (17 scripts in all), or `LDY #script / LDA #frames / JSL $86:C929` (2 scripts).
- **Computed:** many, including the turtles' idle and walk loops, get the number in code (the turtles' through a per-turtle table at `$84:9ACA`). An exec hook on `$86:C929` logged 49 even scripts and their frames at speed 0 across the 12 fights; the editor shows those read-only. Every logged value agrees with the immediates where both are known.
- **Checked in Mesen:** setting the index for `$82:ADE2` (at `$85:EC3C` and `$85:EC7E`) from 9 to 20 made the game start it with 20 frames per entry.

**Game speed:** every traced fight ran at speed 0, the default.

## How the text is stored

One byte per character, in banks `$81` (menus, HUD), `$86` and `$87` (story, the tournament host, win quotes):

| Code | Character |
|---|---|
| `$00` | space |
| `$01–$0A` | 0–9 |
| `$0D` `$0E` `$0F` | `,` `.` `?` |
| `$10–$29` | A–Z |
| `$2A` | `!` |
| `$2F` | `'` |
| `$FE` | new line |
| `$FF` | end |

- **Not decoded:** `$2C`–`$2E` look like quote marks; `$0C` appears after "WAOO" in Rat King's line. The editor keeps these as `{XX}`.
- **Font order:** the string at `$81:FF34` is the font in order: A–Z, `.`, `!` and so on.
- **Pointers:** strings are reached through 16-bit pointer tables in the same bank (for example `$86:F100`), so a string can shrink in place without moving anything else.
- **Screen position:** menu and HUD strings in bank `$81` start with a 16-bit position (`$1AEB` for "1 PLAYER GAME").
- **How the editor finds strings:** by shape: runs ending in `$FF` that are mostly letters and spaces. That finds 521, 93 of them with a position.
- **Checked in Mesen:** the tournament host's line at `$86:E5D6` ("ULTIMATE / TOURNAMENT IN") rewritten as "EDITED 0123 / HELLO, 9?!" showed exactly that in her speech box.

## How the other graphics are loaded

The fighters' 7-byte load-list entries are one kind of entry. The list interpreter at `$80:98DB` reads a command byte and takes several entry formats; the decompressor is called from `$80:9BE6`, `$80:9DAF`, `$80:9E09`, `$80:A087` and `$80:A29F`. Graphics that go to video memory use 6-byte entries that start with the VRAM word address (`$00 $30` for word `$3000`; see "How the stages are stored") where fighter entries name `$7E:6000`.

- **How the editor finds streams:** it doesn't follow the interpreter. It scans bank `$87` for any 24-bit address in banks `$88–$BF` (or the expanded `$C0–$FF`) where a well-formed stream starts: every command fits in the size the header gives, the last one ends exactly there, and it decompresses to at most 64 KiB. That gives 868 references to 602 candidates.
- **The `$80` command:** the editor used to read `$80` as 0 literal bytes. Read as the game's code does (256), 24 candidates stop parsing. They weren't streams: none is named by a fighter or stage list, and two are misaligned reads. For example, `$99:9B4F` comes from the bytes `4F 9B 99 A8` at `$87:84D6`, which name the real stream `$A8:999B`. `$90:8000` is named by an entry of another format.
- **False positives:** a few candidates are runs of other data that happen to parse, overlapping real streams (`$BB:9B85` claims 20 KB that hold `$BB:A4A8` and others). Where two overlap, a candidate named only once is dropped in favour of one a fighter or a stage loads, one named more often, or one that starts earlier. 514 streams remain. (Before the stages were traced, six real stage streams were dropped this way, so every stream the stage lists name is now kept.)
- **Real overlaps:** pairs that are both named twice or more, such as `$8C:A783` and `$8C:A98E`, are kept but are only ever written to new space, so saving one can't damage the other.
- **Checked in Mesen:** an exec hook on `$80:A2E7` logged the 20 streams decompressed from power-on through the title, menus, select screen and a fight; all 20 are in the list. A title-screen stream (`$8A:C612`) filled with noise grew, moved to `$C0:8010` with its list entry repointed, and the noise showed on the title screen. A curtain stream (`$B8:C728`) rewritten in place changed the curtains.

## How the stages are stored (traced in Mesen)

There are twelve stages, numbered by RAM `$82` (0–11). The word table at `$81:AAAD`, indexed by fighter ID, gives each fighter's home stage (Donatello 0, Karai 1, Michelangelo 2, Raphael 3, Leonardo 4, War 5, Aska 6, Rat King 7, Wingnut 8, Chrome Dome 9, Armaggon 10, Cyber Shredder 11). The story fight is written to `$82` at `$83:988F`.

**What a fight loads.** The game runs per-stage code dispatched on `$82` (for example `$83:86D0`), not a table, so the editor holds the list addresses it saw. They were found by forcing `$82` to each value in Mesen (a write hook on `$7E:0082`) and logging the list interpreter (`$80:98DB`) and the palette loader (`$80:A894`):

| Stage | Tiles (to VRAM word `$3000`) | Own palette commands | Block lists | Tilemap list |
|---|---|---|---|---|
| 0 | `$87:8410` | `$81:8A2E`, `8A31` | `$87:9453` | |
| 1 | `$87:8555` | `$81:8A7F`, `8A85` | `$87:93CC` (BG2 only) | `$87:856A` (BG1) |
| 2 | `$87:8431` | `$81:8A2B` | | `$87:8446` |
| 3 | `$87:857F` | `$81:8A8E` | | `$87:8594` |
| 4 | `$87:8622` | `$81:8A91`, `8A94` | | `$87:863D` |
| 5 | `$87:8669` | `$81:8AA9` | | `$87:867E` |
| 6 | `$87:86D4` | `$81:8AAC` | | `$87:86FE` |
| 7 | `$87:8772` | `$81:8A40`, `8A52` | `$87:9425` | |
| 8 | `$87:8798` | `$81:8A70`, `8A73` | | `$87:87B3` |
| 9 | `$87:87CE` | `$81:8A5B`, `8A5E` | `$87:9481` | |
| 10 | `$87:8806` | `$81:8A61`, `8A64` | `$87:94AF` | |
| 11 | `$87:884D` | `$81:8A67`, `8A6A` | | `$87:8868` |

After its own commands every fight loads `$81:8AD9`, `8ADC`, `8ADF`, `8B4E` and one more per stage (`$81:8AE2`–`8B03`).

**Video memory.** Mode 1. BG1's tilemap is at word `$1000` (64×32 tiles, as two 32×32 halves at `$1000` and `$1400`), BG2's at `$2000`, and both draw tiles from word `$3000`. Tilemap words are the usual SNES format: tile number (bits 0–9), palette 0–7 (bits 10–12), priority (bit 13), horizontal and vertical flip (bits 14, 15).

**Video memory lists** have a header byte, then 6-byte entries: the VRAM word address, the 24-bit stream address, and a flag byte; `$FF` ends the list. (In work-RAM lists the entries are 7 bytes: a 24-bit WRAM address, the stream, a flag.)

**Plane-split tiles.** When a stream's header has bit 15 set, the video memory loader (`$80:9BD2` → `$80:9BFB`) reorders it before the DMA: in every 16 bytes, byte *k* and byte *k* + 8 become bytes 2*k* and 2*k* + 1. In other words, each tile row's two bit-plane bytes were stored 8 bytes apart. 33 streams do this, most of them stage tiles. The editor shows them in video memory order and splits them again when saving.

**Tilemap stages** (2–6, 8, 11, and BG1 of stage 1) decompress their tilemaps straight into video memory: words `$1000`, `$1400`, `$2000`, `$2400`.

**Block stages** (0, 1, 7, 9, 10) build the tilemap as the camera scrolls. The column builder is at `$83:87C2`, and the descriptors at `$81:A91F` (BG1) and `$81:A929` (BG2) name these WRAM addresses (bank `$7F`):

| | Blocks | Screens | Screen list | Scroll |
|---|---|---|---|---|
| BG1 | `$1100` | `$2500` | `$2700` | `$1860` |
| BG2 | `$2800` | `$4000` | `$4600` | `$188A` |

- **Screens:** each screen is 256×256 pixels, stored as 64 bytes: 8 rows of 8 block numbers. Screen *n* is at `$2500` + 64*n* (screen 0 is unused, so the stage's screens load to `$2540` and `$4040`).
- **Blocks:** each block is 32×32 pixels, stored as 4 rows of 4 tilemap words (32 bytes).
- **Two streams per block set:** each block set is loaded as two streams whose list entries have flag `$40` (to `$1100` and `$1101`, say). The loader writes every other byte, so one stream holds the words' low bytes and the other their high bytes.
- **Mirrored blocks:** after loading, `$80:991C` turns every block whose first word is `$FFxx` into block `xx` flipped left to right: each row is reversed and bit 14 toggled.
- **Screen lists:** the screen list is a count, then screen numbers, for BG1 and then BG2. It is copied from bank `$87` through the word table `$87:A420`, indexed by stage. Stage 1's BG1 list is empty, since BG1 is a tilemap there. Its BG2 list is 35 entries of 1–5 repeated, a strip that scrolls past continuously.

**Checked in Mesen.** All twelve stages were forced in turn, and video memory, CGRAM and WRAM were dumped mid-fight. The editor's model matches the dumps:

- **Tilemap layers:** all 2,048 positions match on every layer.
- **Block layers:** all 40 columns the game had drawn match on every layer, including stage 1's looping BG2.
- **Tiles:** every tile byte matches, except on stages 0 and 4, whose animated tiles (concert lights, for one) are swapped in during the fight.
- **Colours:** every background colour matches, except a few on stages 1, 2, 4 and 7, which cycle during the fight.
- **Stage 3:** 65 positions of BG2's bottom rows differ. That stage animates part of its tilemap.

A copy was then edited through the editor's code:
- Stage 9: eight block cells changed, eight tiles inside a block changed, and one colour.
- Stage 4: a row of ten tilemap words changed, drawn in front of sprites.
- Stage 5: a plane-split tile repainted.

Saving moved five streams to the expanded ROM. In the game, the dumps matched the edited model exactly, the new row was drawn over the fighters and the statues turned green.

## How the other palettes are stored

- **Palette commands** are 3 bytes in bank `$81` (about `$81:8950`–`$81:9197`):
  - Bytes 0–1: a pointer to a palette record in bank `$89`.
  - Byte 2: an offset into the word table at `$81:88E3`, which gives the WRAM address to load to. `$7E:4000`–`$7E:41FF` is copied to CGRAM every frame, so `$4000` + 32·*n* is CGRAM palette *n*; for example, offset `$04` is palette 2.
  - The loader is `$80:A894`. A second loader at `$80:A8CF` reads the same records but writes every colour, colour 0 included.
- **Palette records** are a word holding the byte count − 1, then colours (the fighters' records are the same).
  - A colour word with bit 15 set is a run of black; its low byte is the length.
  - The loader never writes colour 0 of a palette, except at the very start of CGRAM. When the next colour would land on one, it skips that slot without using any data.
- **Palette sets** are zero-terminated lists of 16-bit pointers to commands, at `$81:8D10`–`$81:8F77` (78 sets). Each screen loads one. Seen in Mesen:
  - `$81:8D10`: Konami logo.
  - `$81:8D3E`: title screen.
  - `$81:8D5C`: select screen.
  - `$81:8E1C`: story scenes.
  - `$81:8D82`: every fight.
- **Checked in Mesen:**
  - The title screen's CGRAM matches the title set for all 137 colours the set loads.
  - With colour 1:2 of that set changed in the ROM (`$89:8160`), CGRAM had the new colour.
  - The stage colour edit above was confirmed the same way.

## How fighter stats are stored (traced in Mesen)

All in bank `$81`.

### Health

Each player has 96 health at the start of a round.
- **Where it is:** player 1 keeps health at `$1AAE` (player struct `$1AA0` + `$0E`) and at `$0EE4` (object `$0E80` + `$64`). The bar's displayed value is at `$1AAA`. Player 2's object is `$0F60`.
- **How damage applies:** `$85:E7FE` subtracts the damage held in the victim object's `$30`. When the victim has less than 24 health left, the damage is halved (rounded up).
- **Game state 30:** when RAM `$70` is `$1E`, no damage is taken.
- **Starting health:** `LDA #$0060 / STA $64,X` at `$85:FF52` (the value byte is `$85:FF53`), the same for every fighter; `$83:AD03` copies it to the player struct. The bar is 96 units long. **Checked in Mesen:** 48 starts the bar half full; 144 shows it full until health drops below 96.

### Walking speed

Walking speeds are 8.8 fixed point, in pixels per frame. Each one is a table of four words, indexed by the game speed option (RAM `$194A`, 0–3). Speed 0 is the default and the slowest: Leonardo walks forward at 2.25, 2.70, 3.375 and 4.5 pixels per frame.
- **Where they go:** `$86:C8E4`/`$86:C8F1` load them into the object's x velocity (`$1A` fraction, `$1C` pixels).
- **Turtles:** `$84:9AF0` indexes by the object's `$12` (ID + 1). Forward is `$81:C08D` + (ID+1)×8 and backward is `$81:C06D` + (ID+1)×8. Their backward speeds are stored positive and negated by direction.
- **Other fighters:**

| Fighter | Forward | Backward | Speed 0 (default) fwd / back |
|---|---|---|---|
| Leonardo | `$C095` | `$C075` | 2.25 / 1.375 |
| Michelangelo | `$C09D` | `$C07D` | 2.375 / 1.5 |
| Donatello | `$C0A5` | `$C085` | 2.125 / 1.25 |
| Raphael | `$C0AD` | `$C08D` | 2.5 / 1.625 |
| War | `$B958` | `$B950` | 1.75 / 1.0 |
| Aska | `$E662` | `$E66A` | 2.25 / 1.375 |
| Wingnut | `$B7E0` | `$B7D0` | 2.25 / 2.25 |
| Armaggon | `$E447` | `$E44F` | 1.75 / 1.375 |
| Chrome Dome | `$C784` | `$C774` | 2.0 / 2.0 |
| Cyber Shredder | `$ED33` | `$ED3B` | 2.5 / 2.0 |
| Rat King | `$EAEF` | `$EAF7` | 1.19 / 1.0 |
| Karai | `$BAB1` | `$BAA1` | 2.25 / 2.25 |

- **How they're reached:**
  - Aska, Armaggon, Shredder and Rat King pass the table address in Y, from their own move code (for example `$85:B097`).
  - Wingnut, Chrome Dome and Karai pass it in A, to `$84:BBA8`.
  - War's code is at `$83:D9AF`.
- **Checked in Mesen:** Leonardo's forward speed set to 4.0 put `$0004.0000` in his velocity every frame while walking.

### Attack boxes (damage)

When an attack becomes active, the fighter's move code puts a record pointer in the object's `$3A`. `$85:E533` copies the 10-byte record (code at `$85:E54F`) into a new hit-box object (`$0980`, `$0C00`, `$0C40`…).

| Byte | Field | Meaning |
|---|---|---|
| 0, 1 | `$16`, `$18` | half width, half height |
| 2 | `$38` | x offset (signed), forward from the fighter |
| 3 | `$3A` | y offset (unsigned), up from the fighter |
| 4 | `$2E` | not decoded yet |
| 5 | `$34` | index ×4 + game speed into `$81:EC77`. `$FF` stores 255 in `$34`, not 0 (`$85:E594`); what reads it then isn't traced |
| 6 | `$30` | damage. `$31` is set to damage/2: a box that stays out loses 1 damage per frame down to that (`$84:8A94`) |
| 7 | `$32` | copied to the victim at the hit (`$84:86F1`) |
| 8, 9 | `$2F`, `$33` | not decoded yet |

When a box hits, `$84:86E3` copies `$30` to the victim. Records are referenced from all over each family's move code: as immediates (`LDA #$BD62 / STA $3A,X`) and in move lists read through `($56,X)`.

**Where a box is:**
- **Placement:** after copying, `$85:E533` jumps to `$85:E2EA`. That routine places the box every frame:
  - box x (`$08`) = owner x + x offset, or − x offset when the owner faces left (owner `$2C` bit 0 = 1)
  - box y (`$10`) = owner y − y offset
  - x offset is sign-extended into `$39`; y offset is unsigned, since nothing writes `$3B` (`$85:E293`, `$85:E2EA`)
- **Fighter position:** a fighter's y is 0 on the ground and negative in the air, so the offset points up from the feet.
- **Overlap test:** `$84:86BA` takes X = attack box and Y = one of the victim's hurt boxes (player 1 `$14C0`–`$1540`, player 2 `$1580`–`$1600`; see "Hurt boxes"). They touch when |Δx| < w₁ + w₂ and |Δy| < h₁ + h₂. So `$16`/`$18` are half sizes and the box is a 2w × 2h rectangle centred on (x, y).
- **Facing:** bit 0 = 0 is facing right. The frames as stored (unflipped) face right too.
  - **Checked:** with all 61 traced record/frame pairs drawn, the box lands on the fist, foot or weapon with the offset added, and on empty space when mirrored.

**Which frame goes with which box:** the same traced fights logged the frame record (`$86:C96A`, Y = frame, X = object) shown on every frame a box was alive. `FighterStats.tracedFrame` keeps the most-seen frame for each fighter and record (175 pairs). Records that weren't traced have no frame; any frame can be picked for them.

**How the record lists were made:** each fighter played a long scripted fight as player 1 in Mesen, mashing buttons, directions, jumps and special-move motions. Every record it used was logged. Each fighter's records form one or two blocks with a 10-byte stride:
- **Turtles (shared):** `$BD4E–$BE5B` holds the normal attacks all four turtles share.
- **Turtles (own):** Michelangelo `$DD25–$DD88`, Donatello `$DE3D–$DEE6` (and `$DD6B`), Raphael `$DB55–$DBA4`.
- **Others:**
  - War `$DFB5–$E05E`
  - Aska `$F193–$F25A`
  - Wingnut `$B6D6–$B7C5`
  - Armaggon `$F0AD–$F14C`
  - Chrome Dome `$C644–$C765`
  - Shredder `$EFD1–$F0AC`
  - Rat King `$F25B–$F30E`
  - Karai `$BB91–$BCA8`

The editor lists every slot from a fighter's first to last traced record. The 62 slots that weren't seen in use are shown grey.

**Checked in Mesen:**
- **Damage:** Chrome Dome's `$81:C70C` set to 48 damage took exactly 48 off Leonardo with the first hit.
- **Editor edit reaches the game:** Leonardo's `$81:BD4E` was dragged in the preview from half size 24×8, offset (52, 40) to half size 15×12, offset (62, 45), then saved. In the game, the box object got `$16`=15, `$18`=12, `$38`=62, `$3A`=45. It was placed 62 px in front of Leonardo (−62 when facing left) and 45 px up.
- **Hits follow the box:**
  - **Unedited:** this jab hits player 2 for 6 at frames 3217 and 3349 of the test fight.
  - **Moved away:** with the box made 1×1 and moved to (127, 255), the same jab misses, and player 2 hits back instead.
  - **Enlarged:** made 240×200 at (0, 0), it still hits.

### Hurt boxes

Each fighter has three hurt-box objects: player 1 `$14C0`, `$1500`, `$1540`; player 2 `$1580`, `$15C0`, `$1600`. An attack hits when its box overlaps one of the victim's (`$84:86BA`, the same test as above).

- **Hurt-box list:** three entries in bank `$82`, one per object. An entry is either one `$00` byte (no box; the object's `$12` is cleared) or 4 bytes laid out like an attack record's first four:

| Byte | Field | Meaning |
|---|---|---|
| 0 | `$16` | half width (0 = no box, 1 byte entry) |
| 1 | `$18` | half height |
| 2 | `$38` | x offset (signed), forward |
| 3 | `$3A` | y offset (unsigned), up |

  Example: `$82:B815` = `0C 18 04 30 / 0F 18 00 18 / 00`, two boxes.
- **Loading:** `$85:E293` loads the list at Y; `$85:E284` loads the list a word at Y points to.
  - **Direct:** move code calls `$85:E293` for single poses, for example Leonardo standing (`$82:A540`).
  - **Per animation step:** move code can instead start a sequence: the object's `$78` turns it on and `$7A` points to a list of words in bank `$82`, one per animation step. Each time the animation script shows its next frame (`$86:CB25` and `$86:CB53`, right after `$86:C96A`), it loads the next list. For example, Leonardo's jab starts at `$82:A5A9` (`$A5AF`, `$A5B8`, `$A5AF`).
- **Placement:** every frame, `$85:E30B` places the three boxes with `$85:E2EA`, the same routine as attack boxes.
- **Which list goes with which frame:** lists belong to animation steps, not frame records, so the editor uses a traced table. The test fights logged the list loaded while each frame was shown, for both players. `HurtBoxes.tracedList` keeps the most-seen list per frame (668 of the 827 catalog frames; 163 of the traced frames were seen with more than one list, usually because several moves share the frame).

**Checked in Mesen:**
- **Edited list is used:** with player 2's list `$82:B815` set to two 1×1 boxes 255 px up, Leonardo's jab at frame 3216 of the test fight tested against them (`$16`=1, `$18`=1) and missed. Unedited, the jab hits that frame.
- **Next list still hits:** on the next frame player 2 loaded another list and the jab connected, for 5 (the lingering box had decayed from 6).
- **Not run in Mesen:** a hurt-box edit made by dragging in the editor. That was checked in the editor only: it changed the right 4 bytes of `$82:A5B8`, and undo restored them. It writes the same bytes as the patched test above.

## Rat King and Karai in VS mode

The code "on controller 2: X, Up, Y, Left, B, Down, A, Right, X, Up" is the third of five sequences in the table at `$82:8000` (pointers) / `$82:800A` (flag addresses `$1F9A $1F96 $1F94 $1F9C $1F98`). The checker at `$80:F80C` compares new presses in `$2A` with it and writes 1 to `$1F94`.

- **What the flag does:** with `$1F94` non-zero, the select screen (`$83:9E32`, `$83:80CC`, `$83:8029`, `$83:A0D1`) lets the cursor move left from Leonardo onto Karai and Rat King. Every reader only tests zero/non-zero.
- **The patch:** power-on clears `$1F94` with `STZ` at `$83:B40D` (A holds 1 there) and `$86:A19C` (A holds 3). Turning both into `STA` sets the flag from power-on, as if the code had been entered.
- **What didn't work:** patching the flag readers instead (`$83:802C`, `$83:80CF`, `$83:A0D4`) didn't unlock them; the cursor reads the flag at `$83:9E32` too.
- **Checked in Mesen:** with the patch, on the VS select screen, Left from Leonardo goes to Karai, then Rat King.

## Adding new characters (traced in Mesen)

The editor doesn't add fighters. The findings below, and two step-by-step guides, show how it can be done with a ROM patch:

- [docs/thirteenth-fighter.md](docs/thirteenth-fighter.md): a 13th fighter with its own ID, name and art that reuses another fighter's moves. [docs/tools/slot_patch.py](docs/tools/slot_patch.py) writes the patch as an IPS file and only reads the ROM.
- [docs/new-fighter-moves.md](docs/new-fighter-moves.md): how a move is coded and how to add new moves for that fighter, with a working example. [docs/tools/demo_move.py](docs/tools/demo_move.py) writes the example as an IPS file.

### How fighters are dispatched

- **IDs.** Each player's fighter ID is at `$1AB0` (P1) / `$1B00` (P2). IDs are 0–11, in the order Leonardo, Michelangelo, Donatello, Raphael, War, Aska, Wingnut, Armaggon, Chrome Dome, Shredder, Rat King, Karai.
- **Fight start.** At fight start, `$86:A04D` writes ID+1 into the fighter objects' `$12` (`$0E92`, `$0F72`). Nearly every per-fighter lookup in a fight is indexed by that `$12`.
- **Per-frame dispatch.** Every frame, `$83:94F4` runs each fighter through a jump table by `$12`:
  - `$83:947D` for a human player (`$83:946B`);
  - `$83:951F` for a CPU player (`$83:9510`, the AI routine first);
  - `$83:95E6` without the AI (`$83:95D7`).
- **Families.** Fighters are grouped into families of move code, each with a pad read, special-move detectors and a state machine on `$14`. For example, the four turtles share `$84:8F65`, with states in table `$84:9024`.

### The unused 13th slot

ID 12 (`$12` = 13) is half set up:

- **Dispatch:** its entries in all three dispatch tables run Leonardo's code.
- **Name:** `$81:B119` = "NISE".
- **Other tables:** the graphics load lists (`$81:886D`/`8887`/`88A1`/`88BB`), palette set (`$81:B3DF`), voice (`$81:F8BB`), layout bank (`$81:AE79`, by ID) and the engine tables `$81:D3A0`–`D576` all hold Leonardo's values in slot 13. Slot 13 of each table is slot 0 of the next.
- **What's missing:** the turtles' 23 per-turtle tables (`$81:C08D`–`C1E7`, read by the helpers at `$84:9ABE`–`9B28`) have 5 slots, so with ID 12 forced, the turtle code reads other data and the screen fills with garbage about ten frames into the fight.
- **Hit-reaction rows:** row 13 of `$81:C44E` isn't real either.

**The 13th-fighter patch** works around this:

1. At fight start it sets `$12` from a slot map, so ID 12 gets a base fighter's `$12`.
2. The five readers that pick graphics, palette and voice are sent to the real ID instead:
   - `$80:A48D` and `$80:A4AD` (load lists);
   - `$86:A1F3` and `$86:A220` (palette set);
   - `$86:C74E` (voice).
3. ID 12's byte in `$81:AE79` must equal the base's, because the frames are the base's.
4. The name (`$83:AECF` via `$81:B0C9`), HUD icon (`$83:A7E2` via `$81:B167`) and select-screen cursor (`$83:A4C9`) already use the ID.

### The select screen and story order

- **Select screen:** cursor → ID is the word table `$81:ADC9` (read at `$83:A4D8`), and ID → cursor is `$81:ADB1` (`$83:A4C9`).
- **Story order:** `$86:A37D` copies one of four 12-word opponent lists (`$81:B4B8`, `B4D0`, `B4E8`, `B500`, picked through `$81:B4B0`) to `$19E0`. `$86:A3EF` takes the next opponent from it.

**Checked in Mesen:**

- **ID 12 with each base.** With the patch, ID 12 based on Leonardo, Raphael, War or Chrome Dome played full story fights as player 1, and ID 12 based on Raphael played as the CPU opponent. All had the base's moves and art, the HUD name NISE and no garbage.
- **The twelve fighters unchanged.** For all twelve fighters as player 1 and player 2, the values at every rewritten site matched the original ROM.
- **A new move.** The Power Jab example (L+R, new attack record `$81:FFB0` with 40 damage, new hurt sequence `$82:FC40`) hit for exactly 40, and ID 12's normal moves still worked.
- **Not run in Mesen:** the select screen and story lists were not changed, so ID 12 still can't be picked in a normal game.

**What doesn't work:** a separate "move-set" number in object `$8A`. The turtle CPU AI writes `$8A` (`$85:82A1`, `$85:82B2`), and both fighter objects are fully rewritten at round resets, so the object has no free field.

### What the editor does instead

The editor makes the two bosses that the game already supports in VS mode, Rat King and Karai, selectable (see above).

## Disassembling with asmdev

[docs/tools/spasmdis.ps1](docs/tools/spasmdis.ps1) prints a range of the ROM as 65816 code using asmdev's disassembler (`spasm.dll` from an asmdev install; the ROM is only read). spasm.dll is 32-bit, so run it with the 32-bit PowerShell:

```
C:\Windows\SysWOW64\WindowsPowerShell\v1.0\powershell.exe -ExecutionPolicy Bypass -File docs\tools\spasmdis.ps1 "path\to\asmdev" "path\to\rom.sfc" 80A2E7 80A48C 0 0
```

- **Arguments:** start and end are CPU addresses. The last two numbers are the m and x flags at the start: 1 means an 8-bit accumulator or 8-bit index registers.
- **Register sizes:** asmdev reads straight through and applies REP/SEP in file order, not along branches. If code after a branch target looks wrong, run that part again with the right m/x.
- **Calling asmdev:** the script calls spasm.dll's `Disassemble` export directly. asmdev's own `map20.dll` no longer loads on Windows 11, so the script supplies the LoROM address conversion itself, using the same formula as `Maps\map20.asm`.
- **Output fixes:** the script tidies asmdev's output.
  - Lines carry CPU addresses.
  - `$22` and `$5C` print as JSL and JML. asmdev prints them as JSR and JMP.
  - Every short branch prints its target. asmdev prints some of them, such as BPL, as the raw offset.

## Known gaps

- **Armaggon:** only 19 frames are found for him. Some of his animations aren't reached by the script scan yet.
- **Missing tiles:** a few frames draw tiles that neither they nor an earlier frame of their script upload. Those pixels show as empty and can't be edited from that frame.
- **Not listed:** the fight-intro stances set a layout without a record, reusing tiles already in VRAM, so they aren't in the frame list.
- **Animation timing:** 103 of the 362 scripts listed have no known timing. They are started through tables or code the traces didn't reach. Even scripts whose length is computed in code are shown but not editable.
- **Colours of other graphics:** the Graphics streams tab offers every palette set and stage, but it doesn't know which one a given non-stage stream is drawn with; you pick it.
- **Text:** a string can't grow, and quote marks and a few other codes aren't named.
- **Stage animations:** some stages swap tiles, colours or tilemap rows during a fight (stage 0's and 4's tiles, stage 3's bottom rows, colours on stages 1, 2, 4 and 7). The Stages tab shows the stage as loaded, so those spots can look different; their animation data isn't edited. A few spots, such as the middle of stage 10's frog, are blank in the editor and filled by something not traced yet.
- **Stage structure:** screens, blocks and tilemaps are edited in place; the editor doesn't add screens, change a screen list's order or make a stage wider.
- **Other screens' layouts:** the title, menus and story scenes have tilemaps too, but only their tiles and colours are edited.
- **Hurt boxes:** shown only for frames seen in the traces, with the list most often loaded for them; a frame used by several moves can have other lists in some of them. The per-step list sequences themselves (`$78`/`$7A`) aren't listed or edited as sequences.
- **New fighters:** the editor doesn't add fighters or moves. The patches in `docs/` do it by hand. The select screen's cursor limits, portraits and name plates aren't traced, so ID 12 can't be put on the select screen yet.
- **Untraced boxes:** 62 attack records weren't seen in use, so the preview has no frame for them, and a few traced records were seen with more than one frame (the most-seen one is shown).
