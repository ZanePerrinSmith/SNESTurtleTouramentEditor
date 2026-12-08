package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;

/**
 * A graphics load list in bank $87, read by the loader at $80:98DB and decompressed by $80:A2E7.
 * <p>
 * Two header bytes, then 7-byte entries ended by {@code $FF}: a 24-bit destination (WRAM), the 24-bit address of a
 * compressed stream, and a flag byte. Entries are loaded in order, so a later entry overwrites an earlier one where
 * they overlap. Fighter lists come in pairs: the player 1 list writes to $7E:6000-$7E:FFFF, the player 2 list loads
 * the same streams to $7F:6000-$7F:FFFF.
 */
public record LoadList(int address, List<Entry> entries) {

	/** One entry. {@code fileOffset} is where the entry starts in the ROM. */
	public record Entry(int fileOffset, int dest, int source, int flag) {
	}

	public static LoadList read(Rom rom, int address) {
		int o = Rom.fileOffset(address) + 2;
		List<Entry> out = new ArrayList<>();
		while (rom.u8(o) != 0xFF && out.size() < 32) {
			out.add(new Entry(o, rom.u24(o), rom.u24(o + 3), rom.u8(o + 6)));
			o += 7;
		}
		return new LoadList(address, List.copyOf(out));
	}

	/**
	 * Every stream reference in bank $87, found by shape rather than by following the list interpreter ($80:98DB and
	 * the command handlers after it, which take several entry formats): a 24-bit address in banks $88-$BF (or the
	 * expanded banks $C0-$FF) at which a well-formed compressed stream starts, one that decompresses to at most 64 KiB
	 * and whose last command ends exactly where its header says. The three bytes before the address are the
	 * destination: a WRAM address for fighter lists ($7E:6000, $7F:6000) and others; for streams that go to video
	 * memory they read as $00:xx00 and similar. Checked in Mesen by logging every call of the decompressor ($80:A2E7)
	 * from power-on through the title, menus, select screen and a fight: all 20 streams it read are found.
	 * Returned entries have {@code fileOffset} at the destination, so the source is at {@code fileOffset + 3}.
	 */
	public static List<Entry> scan(Rom rom) {
		List<Entry> out = new ArrayList<>();
		java.util.Map<Integer, Boolean> valid = new java.util.HashMap<>();
		int start = Rom.fileOffset(0x878000), end = start + 0x8000 - 3;
		byte[] d = rom.data();
		for (int o = start + 3; o <= end; o++) {
			int srcBank = d[o + 2] & 0xFF, src = rom.u16(o);
			if (srcBank < 0x88 || src < 0x8000) {
				continue;
			}
			int a = srcBank << 16 | src;
			int so = Rom.fileOffset(a);
			if (so >= d.length) {
				continue;
			}
			boolean ok = valid.computeIfAbsent(a, k -> so + 2 <= d.length
					&& (src & 0x7FFF) + KonamiLz.compressedSize(d, so) <= 0x8000 && KonamiLz.isStream(d, so, 0x10000));
			if (ok) {
				int flag = o + 3 < d.length ? d[o + 3] & 0xFF : 0;
				out.add(new Entry(o - 3, rom.u24(o - 3), a, flag));
			}
		}
		return out;
	}
}
