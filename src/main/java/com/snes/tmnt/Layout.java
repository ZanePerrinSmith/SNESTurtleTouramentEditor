package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;

/**
 * A piece layout: how the sprite tiles of a frame are put together, read by the OAM builder at $80:95E6.
 * <p>
 * Layouts live in the fighter's layout bank (see {@link Fighter#layoutBank}). A count byte, then 4 bytes per piece:
 * y (low 8 bits), x (signed byte), tile, attributes. The attribute byte is the OAM attribute byte, except that the
 * two priority bits are reused: bit 4 = 16x16 piece, bit 5 = sign of y. Bits 7/6 = vertical/horizontal flip,
 * bits 3-1 = palette (0 = the fighter's own; the game adds the player's palette), bit 0 = tile bit 8.
 * The first piece is drawn on top. Offsets are from the fighter's position (its feet), facing right.
 */
public record Layout(int bank, int address, List<Piece> pieces) {

	public record Piece(int x, int y, int tile, int attr) {
		public int size() {
			return (attr & 0x10) != 0 ? 16 : 8;
		}

		public boolean hFlip() {
			return (attr & 0x40) != 0;
		}

		public boolean vFlip() {
			return (attr & 0x80) != 0;
		}

		public int palette() {
			return attr >> 1 & 7;
		}

		/**
		 * Tile at column {@code dx}, row {@code dy} (0 or 1) of a 16x16 piece. As on the hardware, the column wraps
		 * within the 16-tile row and the row within the 256-tile name table (bit 8 is kept).
		 */
		public int tileAt(int dx, int dy) {
			int t = tile | (attr & 1) << 8;
			return t & 0x100 | (t + dy * 16) & 0xF0 | (t + dx) & 0xF;
		}
	}

	/** Reads a layout, or null if it is not plausible (no pieces, too many, or past the end of the ROM). */
	public static Layout read(Rom rom, int bank, int address) {
		int o = Rom.fileOffset(bank << 16 | address);
		if (address < 0x8000 || o >= rom.length()) {
			return null;
		}
		int n = rom.u8(o);
		if (n == 0 || n > 64 || o + 1 + n * 4 > rom.length()) {
			return null;
		}
		List<Piece> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			int b = o + 1 + i * 4;
			int attr = rom.u8(b + 3);
			int y = rom.u8(b) | ((attr & 0x20) != 0 ? ~0xFF : 0);
			int x = (byte) rom.data()[b + 1];
			out.add(new Piece(x, y, rom.u8(b + 2), attr));
		}
		return new Layout(bank, address, List.copyOf(out));
	}
}
