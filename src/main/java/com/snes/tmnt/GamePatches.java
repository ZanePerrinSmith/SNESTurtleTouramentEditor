package com.snes.tmnt;

/**
 * Small code patches the editor can turn on and off.
 * <p>
 * <b>Bosses in VS mode.</b> The code "on controller 2: X, Up, Y, Left, B, Down, A, Right, X, Up" is the third
 * sequence in the table at $82:8000 (pointers) / $82:800A (flag addresses); the checker at $80:F80C compares new
 * presses in $2A with it and writes 1 to $1F94. With $1F94 non-zero, the select screen ($83:9E32, $83:80CC, $83:8029)
 * lets the cursor move left from Leonardo onto Karai and Rat King. Every reader only tests zero/non-zero. Power-on
 * clears $1F94 with STZ at $83:B40D (A holds 1 there) and $86:A19C (A holds 3); turning those into STA sets the flag
 * from power-on, as if the code had been entered. Checked in Mesen: on the VS select screen, Left from Leonardo goes
 * to Karai, then Rat King.
 */
public final class GamePatches {

	/**
	 * Starting health, the same for every fighter: {@code LDA #$0060 / STA $64,X} at $85:FF52, called before
	 * $83:AD03 copies it to the player struct ($1AAE/$1AFE). The health bar is 96 units long; checked in Mesen: 48
	 * starts half full, 144 shows full until health drops below 96.
	 */
	private static final int START_HEALTH = 0x85FF53;

	public static int startHealthOffset() {
		return Rom.fileOffset(START_HEALTH);
	}

	/** Starting health, or -1 if the code isn't the USA ROM's. */
	public static int startHealth(Rom rom) {
		int o = startHealthOffset();
		return rom.u8(o - 1) == 0xA9 && rom.u8(o + 1) == 0 && rom.u8(o + 2) == 0x95 && rom.u8(o + 3) == 0x64 ? rom.u8(o) : -1;
	}

	public static void setStartHealth(Rom rom, int v) {
		if (startHealth(rom) < 0 || v < 1 || v > 255) {
			throw new IllegalArgumentException("Starting health must be 1-255");
		}
		rom.put8(startHealthOffset(), v);
	}

	private static final int[] BOSS_FLAG_CLEARS = {0x83B40D, 0x86A19C};
	private static final int STZ_ABS = 0x9C, STA_ABS = 0x8D;

	private GamePatches() {
	}

	/** True if the boss patch is applied, false if the ROM is original; null if those bytes are something else. */
	public static Boolean bossesUnlocked(Rom rom) {
		int on = 0, off = 0;
		for (int a : BOSS_FLAG_CLEARS) {
			int o = Rom.fileOffset(a);
			if (rom.u8(o + 1) != 0x94 || rom.u8(o + 2) != 0x1F) {
				return null;
			}
			if (rom.u8(o) == STA_ABS) {
				on++;
			} else if (rom.u8(o) == STZ_ABS) {
				off++;
			}
		}
		return on == BOSS_FLAG_CLEARS.length ? Boolean.TRUE : off == BOSS_FLAG_CLEARS.length ? Boolean.FALSE : null;
	}

	/** File offsets of the bytes {@link #setBossesUnlocked} changes (for undo). */
	public static int[] bossPatchOffsets() {
		int[] out = new int[BOSS_FLAG_CLEARS.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = Rom.fileOffset(BOSS_FLAG_CLEARS[i]);
		}
		return out;
	}

	public static void setBossesUnlocked(Rom rom, boolean on) {
		if (bossesUnlocked(rom) == null) {
			throw new IllegalStateException("The boss flag code isn't where it is in the USA ROM");
		}
		for (int o : bossPatchOffsets()) {
			rom.put8(o, on ? STA_ABS : STZ_ABS);
		}
	}
}
