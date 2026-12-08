package com.snes.tmnt;

import java.nio.charset.StandardCharsets;

/**
 * Extra ROM space for data that no longer fits where it was, such as a recompressed stream that grew.
 * <p>
 * The original ROM is 2 MiB and almost full (the largest gap is about 2.9 KB at the end of bank $87). The editor grows
 * it to 4 MiB: file $200000-$3FFFFF, which appears at CPU banks $C0-$FF, $8000-$FFFF (checked in Mesen: markers
 * written there read back through $C0:8000 and $FF:8000, and the game still runs). The header's ROM-size byte ($7FD7)
 * becomes $0C. Only the $8000-$FFFF half of those banks is ROM, so an allocation never crosses a bank boundary.
 * <p>
 * A small header at file $200000 records how much of the new space is used, so allocations survive saving and
 * reopening.
 */
public final class Expansion {

	public static final int BASE = 0x200000;
	public static final int EXPANDED_SIZE = 0x400000;
	private static final byte[] MAGIC = "TMNTTFED".getBytes(StandardCharsets.US_ASCII);
	private static final int NEXT_FREE = BASE + 8;
	private static final int DATA_START = BASE + 16;

	private Expansion() {
	}

	public static boolean isExpanded(Rom rom) {
		byte[] d = rom.data();
		if (d.length < EXPANDED_SIZE) {
			return false;
		}
		for (int i = 0; i < MAGIC.length; i++) {
			if (d[BASE + i] != MAGIC[i]) {
				return false;
			}
		}
		return true;
	}

	/** Grows the ROM to 4 MiB. Does nothing if it is already expanded. */
	public static void expand(Rom rom) {
		if (isExpanded(rom)) {
			return;
		}
		if (rom.length() != BASE) {
			throw new IllegalStateException("Expected a 2 MiB ROM, found " + rom.length() + " bytes");
		}
		rom.resize(EXPANDED_SIZE, (byte) 0xFF);
		byte[] d = rom.data();
		d[0x7FD7] = 0x0C;
		System.arraycopy(MAGIC, 0, d, BASE, MAGIC.length);
		rom.put24(NEXT_FREE, DATA_START);
		rom.markDirty();
	}

	/** Reserves {@code size} bytes that do not cross a 32 KiB bank, expanding first if needed; returns the file offset. */
	public static int allocate(Rom rom, int size) {
		expand(rom);
		int next = rom.u24(NEXT_FREE);
		if ((next & 0x7FFF) + size > 0x8000) {
			next = (next | 0x7FFF) + 1;
		}
		if (next + size > EXPANDED_SIZE) {
			throw new IllegalStateException("The expanded ROM space is full");
		}
		rom.put24(NEXT_FREE, next + size);
		return next;
	}
}
