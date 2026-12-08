package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The game's palettes for everything that isn't a fighter: title, menus, select screen, story scenes, stages.
 * <p>
 * <b>Palette commands</b> are 3 bytes in bank $81: a 16-bit pointer to a palette record in bank $89, then a byte that
 * indexes the word table at $81:88E3, which gives the WRAM address the colours go to. WRAM $7E:4000-$7E:41FF is copied
 * to CGRAM every frame, so $4000 + 32·n is CGRAM palette n. The loader is $80:A894.
 * <p>
 * <b>Palette records</b> are a word holding the byte count minus one, then colours. A colour word with bit 15 set is a
 * run of black: its low byte says how many. The loader never writes colour 0 of a palette (except at the start of
 * CGRAM): when the next colour would land on one, it skips that slot without using any data.
 * <p>
 * <b>Palette sets</b> are zero-terminated lists of 16-bit pointers to commands, at $81:8D10-$81:8F77 (78 sets). A screen
 * loads one set; a fight loads its stage's set, then a set shared by every fight ($81:8D82), then one more command.
 */
public final class PaletteSets {

	static final int SETS_START = 0x818D10;
	static final int SLOT_TABLE = 0x8188E3;

	/** Names for the sets that were seen being loaded in Mesen. */
	private static final Map<Integer, String> NAMES = Map.of(
			0x818D10, "Konami logo",
			0x818D3E, "Title screen",
			0x818D5C, "Select screen",
			0x818E1C, "Story scene",
			0x818D82, "Every fight (shared)");

	/** One set: its address and the commands it lists. */
	public record Set(int address, List<Integer> commands, String name) {
		@Override
		public String toString() {
			return name;
		}
	}

	/** 256 colours as the game would have them in CGRAM after some commands, and where each came from in the ROM. */
	public static final class Cgram {
		private final int[] bgr = new int[256];
		private final int[] source = new int[256];

		public Cgram() {
			java.util.Arrays.fill(source, -1);
		}

		public int bgr(int i) {
			return bgr[i];
		}

		/** File offset of the ROM word colour {@code i} was loaded from, or -1 if no command wrote it. */
		public int source(int i) {
			return source[i];
		}

		public Palette palette(int n) {
			Palette p = new Palette();
			for (int i = 0; i < 16; i++) {
				p.setBgr(i, bgr[n * 16 + i]);
			}
			return p;
		}

		/** Re-reads every colour from the ROM words it came from (after an edit). */
		public void refresh(Rom rom) {
			for (int i = 0; i < 256; i++) {
				if (source[i] >= 0) {
					bgr[i] = rom.u16(source[i]) & 0x7FFF;
				}
			}
		}
	}

	private PaletteSets() {
	}

	/** Every set in the table. */
	public static List<Set> all(Rom rom) {
		List<Set> out = new ArrayList<>();
		int a = SETS_START;
		List<Integer> cur = new ArrayList<>();
		int start = a;
		for (int guard = 0; guard < 2000; guard++, a += 2) {
			int w = rom.u16(Rom.fileOffset(a));
			if (w == 0) {
				if (cur.isEmpty()) {
					break;
				}
				out.add(new Set(start, List.copyOf(cur), name(start)));
				cur.clear();
				start = a + 2;
			} else if (w >= 0x8900 && w < 0x9200) {
				cur.add(0x810000 | w);
			} else {
				break;
			}
		}
		return out;
	}

	static String name(int address) {
		String n = NAMES.get(address);
		return n != null ? n + " (" + Rom.hex24(address) + ")" : "Palette set " + Rom.hex24(address);
	}

	/** Applies the commands in order, as the loader at $80:A894 would. */
	public static Cgram build(Rom rom, List<Integer> commands) {
		Cgram c = new Cgram();
		for (int cmd : commands) {
			apply(rom, cmd, c);
		}
		return c;
	}

	public static void apply(Rom rom, int command, Cgram c) {
		int o = Rom.fileOffset(command);
		int record = 0x890000 | rom.u16(o);
		int slot = rom.u8(o + 2);
		int x = rom.u16(Rom.fileOffset(SLOT_TABLE) + slot) - 0x4000;
		if (x < 0 || x >= 0x200) {
			return;
		}
		int y = Rom.fileOffset(record);
		int n = rom.u16(y) & 0x7FFF;
		y += 2;
		for (int guard = 0; n >= 0 && x < 0x200 && guard < 600; guard++) {
			if ((x & 0x1FF) != 0 && (x & 0x1F) == 0) {
				x += 2;
				continue;
			}
			int w = rom.u16(y);
			if ((w & 0x8000) != 0) {
				for (int k = 0; k < (w & 0xFF) && x < 0x200; k++) {
					c.bgr[x / 2] = 0;
					c.source[x / 2] = -1;
					x += 2;
					n -= 2;
				}
				y += 2;
				continue;
			}
			c.bgr[x / 2] = w;
			c.source[x / 2] = y;
			x += 2;
			y += 2;
			n -= 2;
		}
	}
}
