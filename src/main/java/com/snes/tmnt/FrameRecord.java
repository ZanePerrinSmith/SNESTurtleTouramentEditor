package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;

/**
 * One animation frame of a fighter: what to upload to sprite VRAM and which piece layout to draw. Records live in
 * bank $82 and are read by $86:C96A (traced in Mesen).
 * <p>
 * The first word is the layout pointer. If its bit 15 is set, upload entries are 4 bytes: a 16-bit pointer, a bank
 * and a VRAM row. Bank $80 and up is a ROM address; bank 0 means the fighter's WRAM buffer ($7E for player 1, $7F
 * for player 2). If bit 15 is clear, entries are 3 bytes (pointer, row) and all come from the WRAM buffer; the
 * layout pointer is the word with bit 15 set. The entry whose row is 0 is the last one.
 * <p>
 * A pointer names a chunk: a 16-bit byte count, then 4bpp tiles. The row byte is the first tile number the chunk is
 * copied to: the fighter's sprite VRAM starts at word $6000 (player 1) or $7000 (player 2), and tile {@code t} is at
 * word base + t*16. Chunks are copied in record order.
 * <p>
 * A record uploads only what changed: a frame may use tiles that an earlier frame of the animation uploaded.
 */
public record FrameRecord(int address, int layout, boolean longEntries, List<Upload> uploads, int length) {

	/** One upload entry. {@code bank} 0 = WRAM buffer. {@code tile} = first tile it fills. */
	public record Upload(int pointer, int bank, int tile) {
		public boolean fromRom() {
			return bank >= 0x80;
		}
	}

	/** Reads the record at {@code $82:address}, or returns null if it is not well formed. */
	public static FrameRecord read(Rom rom, int address) {
		if (address < 0x8000) {
			return null;
		}
		int start = Rom.fileOffset(0x820000 | address);
		int end = Rom.fileOffset(0x82FFFF) + 1;
		if (start + 2 > end) {
			return null;
		}
		int w0 = rom.u16(start);
		boolean four = (w0 & 0x8000) != 0;
		int o = start + 2;
		List<Upload> ups = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			if (o + (four ? 4 : 3) > end) {
				return null;
			}
			Upload u = four ? new Upload(rom.u16(o), rom.u8(o + 2), rom.u8(o + 3)) : new Upload(rom.u16(o), 0, rom.u8(o + 2));
			o += four ? 4 : 3;
			ups.add(u);
			if (u.tile() == 0) {
				return new FrameRecord(address, w0 | 0x8000, four, List.copyOf(ups), o - start);
			}
		}
		return null;
	}

	/** Address as shown to the user. */
	public String label() {
		return String.format("$82:%04X", address);
	}
}
