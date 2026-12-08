package com.snes.tmnt;

/**
 * The twelve fighters, in the game's character-ID order (the ID is the enum ordinal). IDs were read from RAM $1AB0
 * after picking each fighter on the select screen in Mesen; the two bosses were reached by forcing the ID.
 * <p>
 * Per-fighter tables in the ROM (all indexed by ID, or ID+1 where noted):
 * <ul>
 *     <li>{@code $81:AE79} + ID: bank of the fighter's piece layouts (read at $83:A330).</li>
 *     <li>{@code $81:886D} + (ID+1)*2: 16-bit pointer into bank $87 to the load list that decompresses the fighter's
 *     graphics into WRAM $7E:6000 when it is player 1; {@code $81:8887} is the same for player 2 ($7F:6000).
 *     Read at $80:A496 and $80:A4B6.</li>
 * </ul>
 * The palette is the fighter's 15 colours (CGRAM colours 1-15 of OBJ palette 0 for player 1). Their addresses were
 * found by forcing each ID, dumping CGRAM in a fight and finding the colours in bank $89. Each is a palette record
 * whose word before the colours is the byte count minus one ($1D).
 * <p>
 * Pieces can also use the fighter's second and third palettes (CGRAM palettes 9 and 10 for player 1, 13 and 14 for
 * player 2), found the same way from CGRAM dumps of a fight with each fighter as player 1.
 */
public enum Fighter {
	LEONARDO("Leonardo", 0x8987BE, 0x8987FE, 0x89880E),
	MICHELANGELO("Michelangelo", 0x89889E, 0x8987FE, 0x8988EE),
	DONATELLO("Donatello", 0x89890E, 0x8987FE, 0x89895E),
	RAPHAEL("Raphael", 0x89882E, 0x8987FE, 0x89887E),
	WAR("War", 0x898AB0, 0x89AB78, 0),
	ASKA("Aska", 0x89855C, 0x89AB78, 0x89859C),
	WINGNUT("Wingnut", 0x898B30, 0x89AB78, 0x898B50),
	ARMAGGON("Armaggon", 0x8984F2, 0x898532, 0),
	CHROME_DOME("Chrome Dome", 0x89897E, 0x89AB78, 0x89899E),
	SHREDDER("Cyber Shredder", 0x898452, 0x89AB78, 0x898472),
	RAT_KING("Rat King", 0x898620, 0x89AB78, 0x898660),
	KARAI("Karai", 0x898BB0, 0x898BD0, 0x898BF0);

	static final int LAYOUT_BANK_TABLE = 0x81AE79;
	static final int P1_LIST_TABLE = 0x81886D;
	static final int P2_LIST_TABLE = 0x818887;

	/** Colours 8-15 of the second palette: the same for every fighter, loaded from elsewhere (CGRAM in Mesen). */
	private static final int[] SECOND_PALETTE_UPPER = {0x035E, 0x027E, 0x329E, 0x084A, 0x001F, 0x0000, 0x7BFF, 0x7E60};

	private final String label;
	private final int paletteAddress;
	private final int secondPalette;
	private final int thirdPalette;

	Fighter(String label, int paletteAddress, int secondPalette, int thirdPalette) {
		this.label = label;
		this.paletteAddress = paletteAddress;
		this.secondPalette = secondPalette;
		this.thirdPalette = thirdPalette;
	}

	public int id() {
		return ordinal();
	}

	public String label() {
		return label;
	}

	/** File offset of colour 1 of the fighter's palette (15 colours follow). */
	public int paletteOffset() {
		return Rom.fileOffset(paletteAddress);
	}

	public int layoutBank(Rom rom) {
		return rom.u8(Rom.fileOffset(LAYOUT_BANK_TABLE) + id());
	}

	/** The distinct banks in the layout bank table ($81:AE79, 16 entries). */
	public static java.util.SortedSet<Integer> layoutBanks(Rom rom) {
		java.util.SortedSet<Integer> out = new java.util.TreeSet<>();
		for (int i = 0; i < 16; i++) {
			out.add(rom.u8(Rom.fileOffset(LAYOUT_BANK_TABLE) + i));
		}
		return out;
	}

	/** CPU address (bank $87) of the player 1 load list. */
	public int p1List(Rom rom) {
		return 0x870000 | rom.u16(Rom.fileOffset(P1_LIST_TABLE) + (id() + 1) * 2);
	}

	/** CPU address (bank $87) of the player 2 load list. */
	public int p2List(Rom rom) {
		return 0x870000 | rom.u16(Rom.fileOffset(P2_LIST_TABLE) + (id() + 1) * 2);
	}

	/** Reads the palette from the ROM. Colour 0 is transparent and is not stored. */
	public Palette palette(Rom rom) {
		Palette p = new Palette();
		int o = paletteOffset();
		for (int i = 1; i < 16; i++) {
			p.setBgr(i, rom.u16(o + (i - 1) * 2));
		}
		return p;
	}

	/**
	 * The palette a piece with palette bits {@code n} is drawn in: 0 = {@link #palette}; 1 = 7 colours of the fighter's
	 * own (CGRAM palette 9 for player 1) plus 8 shared ones; 2 = 15 colours (palette 10), which War and Armaggon don't
	 * have. Others (and missing ones) fall back to palette 0.
	 */
	public Palette piecePalette(Rom rom, int n) {
		if (n == 1) {
			Palette p = new Palette();
			int o = Rom.fileOffset(secondPalette);
			for (int i = 1; i < 8; i++) {
				p.setBgr(i, rom.u16(o + (i - 1) * 2));
			}
			for (int i = 8; i < 16; i++) {
				p.setBgr(i, SECOND_PALETTE_UPPER[i - 8]);
			}
			return p;
		}
		if (n == 2 && thirdPalette != 0) {
			Palette p = new Palette();
			int o = Rom.fileOffset(thirdPalette);
			for (int i = 1; i < 16; i++) {
				p.setBgr(i, rom.u16(o + (i - 1) * 2));
			}
			return p;
		}
		return palette(rom);
	}

	@Override
	public String toString() {
		return label;
	}
}
