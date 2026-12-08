package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;

/**
 * One fight stage, rebuilt from the ROM the way the game builds it, so it can be drawn and edited.
 * <p>
 * The stage number is RAM $82 (0-11). Each fighter's home stage is the word table at $81:AAAD, indexed by fighter ID.
 * When a fight starts the game runs per-stage code (dispatched on $82) that loads:
 * <ul>
 *     <li>a <b>tile list</b> in bank $87: compressed tiles to video memory from word $3000 (both background layers draw
 *     their tiles from there);</li>
 *     <li>a <b>palette set</b> (see {@link PaletteSets}) into CGRAM palettes 0-7, which are the background palettes;</li>
 *     <li>either a <b>map list</b> for the block engine, or a <b>tilemap list</b> of compressed tilemaps straight to video
 *     memory: BG1 at word $1000 (64x32 tiles, two 32x32 halves), BG2 at $2000. Stage 1 uses both: a tilemap for BG1 and
 *     the block engine for BG2.</li>
 * </ul>
 * The list addresses were traced in Mesen by forcing $82 to each value; the code that picks them is not a table.
 * <p>
 * <b>Block engine</b> (stages 0, 1, 7, 9, 10; column builder at $83:87C2). Each layer is a row of 256x256-pixel
 * screens. A screen is 8x8 bytes, each the number of a 32x32-pixel block; a block is 4x4 tilemap words (32 bytes, row
 * by row). In WRAM bank $7F, BG1 has blocks at $1100, screens at $2500 (screen n at $2500 + 64n) and its screen list at
 * $2700; BG2 has blocks at $2800, screens at $4000 and its list at $4600 (descriptors at $81:A91F and $81:A929). The
 * blocks are loaded as two streams with flag $40 (every other byte): one holds the low bytes, the other the high bytes.
 * A block whose first word is $FFxx is block xx flipped left to right ($80:991C builds it after loading). The screen
 * lists are copied from bank $87 through the table at $87:A420 (a count, then screen numbers, for BG1 then BG2).
 */
public final class Stage {

	/** What the game loads for one stage (traced; see the class comment). */
	public record Def(int number, int tileList, List<Integer> paletteCommands, int mapList, int tilemapList) {
	}

	/** The set shared by every fight, then the stage's own last command; the stage's own set comes first. */
	private static final List<Integer> SHARED = List.of(0x818AD9, 0x818ADC, 0x818ADF, 0x818B4E);

	static final Def[] DEFS = {
			def(0, 0x8410, new int[]{0x8A2E, 0x8A31}, 0x8AE5, 0x9453, 0),
			def(1, 0x8555, new int[]{0x8A7F, 0x8A85}, 0x8AE2, 0x93CC, 0x856A),
			def(2, 0x8431, new int[]{0x8A2B}, 0x8AF1, 0, 0x8446),
			def(3, 0x857F, new int[]{0x8A8E}, 0x8AE2, 0, 0x8594),
			def(4, 0x8622, new int[]{0x8A91, 0x8A94}, 0x8AE8, 0, 0x863D),
			def(5, 0x8669, new int[]{0x8AA9}, 0x8AEB, 0, 0x867E),
			def(6, 0x86D4, new int[]{0x8AAC}, 0x8AEE, 0, 0x86FE),
			def(7, 0x8772, new int[]{0x8A40, 0x8A52}, 0x8AFD, 0x9425, 0),
			def(8, 0x8798, new int[]{0x8A70, 0x8A73}, 0x8AF4, 0, 0x87B3),
			def(9, 0x87CE, new int[]{0x8A5B, 0x8A5E}, 0x8AF7, 0x9481, 0),
			def(10, 0x8806, new int[]{0x8A61, 0x8A64}, 0x8AFA, 0x94AF, 0),
			def(11, 0x884D, new int[]{0x8A67, 0x8A6A}, 0x8B03, 0, 0x8868),
	};

	public static final int COUNT = DEFS.length;

	/** One entry of a video memory list: the VRAM word address and the stream loaded there. */
	record VramEntry(int word, int stream) {
	}

	/** A video memory list: a header byte, then 6-byte entries (VRAM word, 24-bit stream, flag) up to {@code $FF}. */
	static List<VramEntry> vramList(Rom rom, int list) {
		List<VramEntry> out = new ArrayList<>();
		int o = Rom.fileOffset(list) + 1;
		for (int guard = 0; guard < 40 && rom.u8(o) != 0xFF; guard++, o += 6) {
			out.add(new VramEntry(rom.u16(o), rom.u24(o + 2)));
		}
		return out;
	}

	/** The stage's video memory lists: its tiles, then its tilemaps if it has them. */
	private static List<Integer> vramLists(Def d) {
		return d.tilemapList() == 0 ? List.of(d.tileList()) : List.of(d.tileList(), d.tilemapList());
	}

	/** The stage whose tile or tilemap list loads the stream at {@code address}, or -1. */
	public static int stageLoading(Rom rom, int address) {
		for (Def d : DEFS) {
			for (int list : vramLists(d)) {
				for (VramEntry e : vramList(rom, list)) {
					if (e.stream() == address) {
						return d.number();
					}
				}
			}
		}
		return -1;
	}

	/** Every stream the stage lists name (they were all seen loading in Mesen). */
	static java.util.Set<Integer> listedStreams(Rom rom) {
		java.util.Set<Integer> out = new java.util.LinkedHashSet<>();
		for (Def d : DEFS) {
			for (int list : vramLists(d)) {
				for (VramEntry e : vramList(rom, list)) {
					out.add(e.stream());
				}
			}
			if (d.mapList() != 0) {
				int o = Rom.fileOffset(d.mapList()) + 2;
				for (int g = 0; g < 40 && rom.u8(o) != 0xFF; g++, o += 7) {
					out.add(rom.u24(o + 3));
				}
			}
		}
		return out;
	}

	/** The traced definition of stage {@code n} (0-11). */
	public static Def definition(int n) {
		return DEFS[n];
	}

	private static Def def(int n, int tiles, int[] own, int last, int map, int tilemap) {
		List<Integer> cmds = new ArrayList<>();
		for (int c : own) {
			cmds.add(0x810000 | c);
		}
		cmds.addAll(SHARED);
		cmds.add(0x810000 | last);
		return new Def(n, 0x870000 | tiles, List.copyOf(cmds), map == 0 ? 0 : 0x870000 | map,
				tilemap == 0 ? 0 : 0x870000 | tilemap);
	}

	static final int HOME_TABLE = 0x81AAAD;
	static final int SCREEN_LISTS = 0x87A420;
	/** Video memory word address of the background tiles. */
	public static final int TILE_BASE = 0x3000;

	/** Bytes from a stream placed at an address: {@code stride} 2 for the flag-$40 byte-interleaved loads. */
	private record Placement(Graphics.Stream stream, int at, int stride) {
		int length() {
			return stream.length() * stride;
		}
	}

	/** One background layer. */
	public final class Layer {
		private final int bg;
		private final boolean blocks;
		private final int[] screens;
		private final int screenListLength;

		private Layer(int bg, boolean blocks, int[] screens, int screenListLength) {
			this.bg = bg;
			this.blocks = blocks;
			this.screens = screens;
			this.screenListLength = screenListLength;
		}

		/** 1 or 2. */
		public int bg() {
			return bg;
		}

		public boolean usesBlocks() {
			return blocks;
		}

		/** Screen numbers left to right (block layers); the list repeats after these if the game's list is longer. */
		public int[] screens() {
			return screens.clone();
		}

		public int screenListLength() {
			return screenListLength;
		}

		public int widthTiles() {
			return blocks ? screens.length * 32 : 64;
		}

		int blockBase() {
			return bg == 1 ? 0x1100 : 0x2800;
		}

		int screenBase() {
			return bg == 1 ? 0x2500 : 0x4000;
		}

		int tilemapBase() {
			return bg == 1 ? 0x1000 : 0x2000;
		}

		/** WRAM offset (bank $7F) of the byte naming the block at block cell (bx, by). */
		public int blockCell(int bx, int by) {
			return screenBase() + screens[bx / 8] * 64 + by * 8 + bx % 8;
		}

		public int block(int bx, int by) {
			return wram(blockCell(bx, by));
		}

		/** WRAM offset of word (c, r) of block b, following a mirror block to its source; bit 16 set if mirrored. */
		public int blockWord(int b, int c, int r) {
			int o = blockBase() + b * 32;
			int first = wram(o) | wram(o + 1) << 8;
			if (first >= 0xFF00) {
				int src = blockBase() + (first & 0xFF) * 32;
				return 0x10000 | (src + r * 8 + (3 - c) * 2);
			}
			return o + r * 8 + c * 2;
		}

		/** Whether block b is drawn as a flipped copy of another block. */
		public int mirrorOf(int b) {
			int o = blockBase() + b * 32;
			int first = wram(o) | wram(o + 1) << 8;
			return first >= 0xFF00 ? first & 0xFF : -1;
		}

		/** The tilemap word at tile (cx, cy). */
		public int entry(int cx, int cy) {
			if (blocks) {
				int w = blockWord(block(cx / 4, cy / 4), cx % 4, cy % 4);
				int v = wram(w & 0xFFFF) | wram((w & 0xFFFF) + 1) << 8;
				return (w & 0x10000) != 0 ? v ^ 0x4000 : v;
			}
			int b = tilemapByte(cx, cy);
			return vram(b) | vram(b + 1) << 8;
		}

		private int tilemapByte(int cx, int cy) {
			return (tilemapBase() + (cx >= 32 ? 0x400 : 0) + cy * 32 + (cx & 31)) * 2;
		}

		/** Where the bytes of tile (cx, cy)'s word live: two locations, low byte then high byte. */
		public Graphics.Loc[] entryBytes(int cx, int cy) {
			if (blocks) {
				int w = blockWord(block(cx / 4, cy / 4), cx % 4, cy % 4) & 0xFFFF;
				return new Graphics.Loc[]{wramLoc(w), wramLoc(w + 1)};
			}
			int b = tilemapByte(cx, cy);
			return new Graphics.Loc[]{vramLoc(b), vramLoc(b + 1)};
		}

		/** Sets tile (cx, cy). In a block layer this changes the block, so every place the block is used. */
		public void setEntry(int cx, int cy, int word) {
			int v = word;
			if (blocks && (blockWord(block(cx / 4, cy / 4), cx % 4, cy % 4) & 0x10000) != 0) {
				v ^= 0x4000;
			}
			Graphics.Loc[] at = entryBytes(cx, cy);
			put(at[0], v & 0xFF);
			put(at[1], v >> 8 & 0xFF);
		}

		/** Puts block b in cell (bx, by): this changes the screen, so every place in the list that shows it. */
		public void setBlock(int bx, int by, int b) {
			put(wramLoc(blockCell(bx, by)), b);
		}

		@Override
		public String toString() {
			return "BG" + bg + (blocks ? " (blocks)" : " (tilemap)");
		}
	}

	private final Def def;
	private final Graphics graphics;
	private final List<Placement> vram = new ArrayList<>();
	private final List<Placement> wram = new ArrayList<>();
	private final List<String> problems = new ArrayList<>();
	private final List<Layer> layers = new ArrayList<>();
	private PaletteSets.Cgram cgram;

	public Stage(Graphics graphics, Def def) {
		this.graphics = graphics;
		this.def = def;
		Rom rom = graphics.rom();
		for (int list : vramLists(def)) {
			readVramList(list);
		}
		if (def.mapList() != 0) {
			readWramList(def.mapList());
		}
		cgram = PaletteSets.build(rom, def.paletteCommands());
		int lists = def.mapList() == 0 ? 0 : rom.u16(Rom.fileOffset(SCREEN_LISTS) + def.number() * 2);
		int[][] screenLists = new int[3][];
		if (def.mapList() != 0) {
			if (lists != 0) {
				int o = Rom.fileOffset(0x870000 | lists);
				for (int bg = 1; bg <= 2; bg++) {
					int n = rom.u8(o);
					screenLists[bg] = new int[n];
					for (int i = 0; i < n; i++) {
						screenLists[bg][i] = rom.u8(o + 1 + i);
					}
					o += n + 1;
				}
			} else {
				for (int bg = 1; bg <= 2; bg++) {
					int base = bg == 1 ? 0x2700 : 0x4600;
					List<Integer> s = new ArrayList<>();
					for (int i = 0; i < 64 && wram(base + i) != 0; i++) {
						s.add(wram(base + i));
					}
					screenLists[bg] = s.stream().mapToInt(Integer::intValue).toArray();
				}
			}
		}
		for (int bg = 1; bg <= 2; bg++) {
			int[] s = screenLists[bg] == null ? new int[0] : trimZeros(screenLists[bg]);
			if (s.length > 0) {
				layers.add(new Layer(bg, true, period(s), s.length));
			} else {
				layers.add(new Layer(bg, false, new int[0], 0));
			}
		}
	}

	private static int[] trimZeros(int[] s) {
		int n = 0;
		while (n < s.length && s[n] != 0) {
			n++;
		}
		return java.util.Arrays.copyOf(s, n);
	}

	/** The shortest prefix the list repeats (stage 1's back layer is 5 screens over and over). */
	private static int[] period(int[] s) {
		for (int p = 1; p < s.length; p++) {
			boolean ok = true;
			for (int i = p; i < s.length && ok; i++) {
				ok = s[i] == s[i % p];
			}
			if (ok) {
				return java.util.Arrays.copyOf(s, p);
			}
		}
		return s;
	}

	private void readVramList(int list) {
		for (VramEntry e : vramList(graphics.rom(), list)) {
			Graphics.Stream s = graphics.streamAt(e.stream());
			if (s == null) {
				problems.add("Stream " + Rom.hex24(e.stream()) + " (list " + Rom.hex24(list) + ") isn't among the editor's streams");
				continue;
			}
			vram.add(new Placement(s, e.word() * 2, 1));
		}
	}

	private void readWramList(int list) {
		Rom rom = graphics.rom();
		int o = Rom.fileOffset(list) + 2;
		for (int guard = 0; guard < 40 && rom.u8(o) != 0xFF; guard++, o += 7) {
			int dest = rom.u24(o);
			int src = rom.u24(o + 3);
			int flag = rom.u8(o + 6);
			if (dest >> 16 != 0x7F) {
				continue;
			}
			Graphics.Stream s = graphics.streamAt(src);
			if (s == null) {
				problems.add("Stream " + Rom.hex24(src) + " (list " + Rom.hex24(list) + ") isn't among the editor's streams");
				continue;
			}
			wram.add(new Placement(s, dest & 0xFFFF, (flag & 0x40) != 0 ? 2 : 1));
		}
	}

	public Def def() {
		return def;
	}

	public int number() {
		return def.number();
	}

	public List<Layer> layers() {
		return layers;
	}

	public List<String> problems() {
		return problems;
	}

	public PaletteSets.Cgram cgram() {
		return cgram;
	}

	/** The fighters whose home this is ($81:AAAD). */
	public static List<Fighter> homeOf(Rom rom, int stage) {
		List<Fighter> out = new ArrayList<>();
		for (Fighter f : Fighter.values()) {
			if (rom.u16(Rom.fileOffset(HOME_TABLE) + f.id() * 2) == stage) {
				out.add(f);
			}
		}
		return out;
	}

	// --- memory as the game would have it -----------------------------------------------------------------------

	private static Graphics.Loc find(List<Placement> ps, int addr) {
		for (int i = ps.size() - 1; i >= 0; i--) {
			Placement p = ps.get(i);
			int rel = addr - p.at;
			if (rel >= 0 && rel < p.length() && rel % p.stride == 0) {
				return new Graphics.Loc(p.stream, rel / p.stride);
			}
		}
		return null;
	}

	public Graphics.Loc vramLoc(int byteAddr) {
		return find(vram, byteAddr);
	}

	public Graphics.Loc wramLoc(int off) {
		return find(wram, off);
	}

	private static int read(Graphics.Loc l) {
		return l == null ? 0 : l.store().bytes()[l.offset()] & 0xFF;
	}

	public int vram(int byteAddr) {
		return read(vramLoc(byteAddr));
	}

	public int wram(int off) {
		return read(wramLoc(off));
	}

	private static void put(Graphics.Loc l, int v) {
		if (l != null) {
			l.store().bytes()[l.offset()] = (byte) v;
			l.store().touched();
		}
	}

	/** Colour index 0-15 of pixel (x, y) of background tile t. */
	public int pixel(int t, int x, int y) {
		int o = (TILE_BASE + (t & 0x3FF) * 16) * 2 + y * 2;
		int v = 0;
		for (int p = 0; p < 4; p++) {
			v |= (vram(o + (p >> 1) * 16 + (p & 1)) >> (7 - x) & 1) << p;
		}
		return v;
	}

	/** The 32 bytes of tile t, read through the placements (fast path when one stream holds them all). */
	public void tile(int t, int[] px) {
		int o = (TILE_BASE + (t & 0x3FF) * 16) * 2;
		Graphics.Loc a = vramLoc(o), b = vramLoc(o + 31);
		if (a != null && b != null && a.store() == b.store() && b.offset() - a.offset() == 31) {
			TileCodec.decode(a.store().bytes(), a.offset(), 4, px);
			return;
		}
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				px[y * 8 + x] = pixel(t, x, y);
			}
		}
	}

	/** Sets pixel (x, y) of background tile t to colour index v (0-15). */
	public void setPixel(int t, int x, int y, int v) {
		int o = (TILE_BASE + (t & 0x3FF) * 16) * 2 + y * 2;
		for (int p = 0; p < 4; p++) {
			Graphics.Loc l = vramLoc(o + (p >> 1) * 16 + (p & 1));
			int b = read(l) & ~(0x80 >> x) | (v >> p & 1) << (7 - x);
			put(l, b);
		}
	}

	/** The streams holding the background tiles (video memory from word $3000). */
	public List<Graphics.Stream> tileStreams() {
		List<Graphics.Stream> out = new ArrayList<>();
		for (Placement p : vram) {
			if (p.at >= TILE_BASE * 2 && !out.contains(p.stream)) {
				out.add(p.stream);
			}
		}
		return out;
	}

	/** The streams holding the layer's map: its tilemap, or its screens and blocks. */
	public List<Graphics.Stream> mapStreams(Layer l) {
		List<Graphics.Stream> out = new ArrayList<>();
		if (l.usesBlocks()) {
			for (Placement p : wram) {
				int lo = l.bg() == 1 ? 0x1100 : 0x2800, hi = l.bg() == 1 ? 0x2800 : 0x4700;
				if (p.at < hi && p.at + p.length() > lo && !out.contains(p.stream)) {
					out.add(p.stream);
				}
			}
		} else {
			for (Placement p : vram) {
				int lo = l.tilemapBase() * 2, hi = lo + 0x1000;
				if (p.at < hi && p.at + p.length() > lo && !out.contains(p.stream)) {
					out.add(p.stream);
				}
			}
		}
		return out;
	}

	/** How many block cells of the layer's screens name block b (each screen counted once). */
	public int blockUses(Layer l, int b) {
		int n = 0;
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (int s : l.screens) {
			if (seen.add(s)) {
				for (int i = 0; i < 64; i++) {
					if (wram(l.screenBase() + s * 64 + i) == b) {
						n++;
					}
				}
			}
		}
		return n;
	}

	/** Every stream the stage draws from (for undo snapshots and the info line). */
	public List<Graphics.Stream> streams() {
		List<Graphics.Stream> out = new ArrayList<>();
		for (Placement p : vram) {
			if (!out.contains(p.stream)) {
				out.add(p.stream);
			}
		}
		for (Placement p : wram) {
			if (!out.contains(p.stream)) {
				out.add(p.stream);
			}
		}
		return out;
	}

	@Override
	public String toString() {
		return "Stage " + def.number();
	}
}
