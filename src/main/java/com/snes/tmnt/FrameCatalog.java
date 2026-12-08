package com.snes.tmnt;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Finds each fighter's frames.
 * <p>
 * The game reaches frames through animation scripts in bank $82 (stepped by $86:C931): a list of 16-bit record
 * addresses, each with bit 15 set except the last, after which the script loops. The tables that pick scripts are
 * spread through each fighter family's own code, so instead of following the code this class works from the data:
 * <ol>
 *     <li><b>Scripts.</b> Bank $82 is scanned for scripts whose every record has valid uploads for the fighter: WRAM
 *     uploads point at the start of a tile chunk in the fighter's buffer, ROM uploads at a plausible chunk (size a
 *     multiple of 32, at most $800), and upload rows are multiples of 16 below $80, in decreasing order (as all the
 *     game's are).</li>
 *     <li><b>Layout bank.</b> The bank a frame's layout is read from belongs to the animation, not the fighter: it
 *     is the object's $2A, normally the fighter's entry in $81:AE79, but Donatello's moves also use bank $A6 (seen in
 *     Mesen). So each script gets the layout bank that fits all its records best: every piece within the fighter's 128
 *     tiles, fewest tiles neither uploaded nor carried over, then fewest uploaded tiles left unused; ties go to the
 *     fighter's own bank.</li>
 *     <li><b>Ownership.</b> Frames whose tiles come only from the ROM are valid for every fighter sharing a layout
 *     bank (War, Aska and Rat King; Wingnut and Karai; Armaggon, Chrome Dome and Shredder). A frame belongs to a
 *     fighter if it uploads from that fighter's WRAM buffer (anywhere but $6000, which every buffer starts with a
 *     chunk), or shares a script with such a frame, or uses only ROM
 *     chunks that the fighter's frames use; this is repeated until nothing changes. Frames shared this way by several
 *     fighters (the turtles' common poses) are listed for each.</li>
 * </ol>
 * The fight-intro stances set a layout without a record, reusing tiles already in VRAM; they aren't listed.
 */
public final class FrameCatalog {

	/** A tile a frame draws but doesn't upload itself, as uploaded by an earlier frame of the animation. */
	public record Carried(FrameRecord.Upload upload, int fromRecord) {
	}

	public record Frame(FrameRecord record, Layout layout, List<Integer> scripts, Map<Integer, Carried> carried) {
		public int address() {
			return record.address();
		}

		/** The same frame with its layout read again from the ROM (after pieces were moved or flipped). */
		public Frame refreshed(Rom rom) {
			Layout l = Layout.read(rom, layout.bank(), layout.address());
			return l == null ? this : new Frame(record, l, scripts, carried);
		}
	}

	private final Fighter fighter;
	private final List<Frame> frames;
	private final Map<Integer, List<Integer>> scripts;
	private final Map<Integer, Frame> byAddress = new HashMap<>();
	private final Map<Integer, Set<Fighter>> sharedWith;

	private FrameCatalog(Fighter fighter, List<Frame> frames, Map<Integer, List<Integer>> scripts,
			Map<Integer, Set<Fighter>> sharedWith) {
		this.fighter = fighter;
		this.frames = frames;
		this.scripts = scripts;
		this.sharedWith = sharedWith;
		frames.forEach(f -> byAddress.put(f.address(), f));
	}

	public Fighter fighter() {
		return fighter;
	}

	/** The fighter's frames, in the order their scripts appear in bank $82. */
	public List<Frame> frames() {
		return frames;
	}

	/** The frame whose record is at {@code $82:address} (16-bit), or null if it isn't one of the fighter's. */
	public Frame frame(int address) {
		return byAddress.get(address & 0xFFFF);
	}

	/** Script address to its record addresses, for the fighter's own frames. */
	public Map<Integer, List<Integer>> scripts() {
		return scripts;
	}

	/** Other fighters that list the same frame (an empty set if none). */
	public Set<Fighter> sharedWith(int address) {
		return sharedWith.getOrDefault(address, Set.of());
	}

	// --- building -------------------------------------------------------------------------------------------------

	/** One fighter's candidate frames before ownership is decided. */
	private record Candidates(Fighter fighter, Map<Integer, List<Integer>> scripts, Map<Integer, Frame> frames) {
	}

	/** Builds the catalogs of all fighters (ownership needs all of them). */
	public static Map<Fighter, FrameCatalog> buildAll(Graphics g) {
		Map<Fighter, Candidates> cands = new EnumMap<>(Fighter.class);
		for (Fighter f : Fighter.values()) {
			cands.put(f, candidates(g, f));
		}
		Map<Fighter, Set<Integer>> owned = owners(cands);
		Map<Integer, Set<Fighter>> who = new HashMap<>();
		owned.forEach((f, set) -> set.forEach(a -> who.computeIfAbsent(a, k -> EnumSet.noneOf(Fighter.class)).add(f)));
		Map<Fighter, FrameCatalog> out = new EnumMap<>(Fighter.class);
		for (Fighter f : Fighter.values()) {
			Candidates c = cands.get(f);
			Set<Integer> mine = owned.get(f);
			List<Frame> frames = new ArrayList<>();
			Map<Integer, Set<Fighter>> shared = new HashMap<>();
			for (Frame fr : c.frames().values()) {
				if (mine.contains(fr.address())) {
					frames.add(fr);
					Set<Fighter> others = EnumSet.copyOf(who.get(fr.address()));
					others.remove(f);
					if (!others.isEmpty()) {
						shared.put(fr.address(), others);
					}
				}
			}
			Map<Integer, List<Integer>> scripts = new LinkedHashMap<>();
			c.scripts().forEach((s, recs) -> {
				if (mine.containsAll(recs)) {
					scripts.put(s, recs);
				}
			});
			out.put(f, new FrameCatalog(f, List.copyOf(frames), scripts, shared));
		}
		return out;
	}

	/** How far (in file bytes) a frame's ROM chunks may lie from a fighter's own for {@link #owners} to give it to them. */
	private static final int NEAR = 0x4000;

	private static Map<Fighter, Set<Integer>> owners(Map<Fighter, Candidates> cands) {
		Map<Fighter, Set<Integer>> owned = new EnumMap<>(Fighter.class);
		Map<Fighter, Set<Integer>> romChunks = new EnumMap<>(Fighter.class);
		for (Candidates c : cands.values()) {
			Set<Integer> o = new HashSet<>();
			for (Frame fr : c.frames().values()) {
				// $7E:6000 is the first chunk of every fighter's buffer, so an upload from there fits anyone: such a
				// frame (Cyber Shredder's $82:AC3C) only says who it belongs to through its scripts.
				if (fr.record().uploads().stream().anyMatch(u -> !u.fromRom() && u.pointer() != 0x6000)) {
					o.add(fr.address());
				}
			}
			owned.put(c.fighter(), o);
			romChunks.put(c.fighter(), new HashSet<>());
		}
		propagate(cands, owned, romChunks);
		// Frames made only of ROM chunks that no fighter's frames use: give each to the candidate fighter whose own ROM
		// chunks are nearest (each fighter's uncompressed frames are stored together), then propagate again.
		while (true) {
			Map<Integer, Set<Integer>> who = new HashMap<>();
			owned.forEach((f, set) -> set.forEach(a -> who.computeIfAbsent(a, k -> new HashSet<>()).add(f.ordinal())));
			Map<Fighter, TreeSet<Integer>> near = new EnumMap<>(Fighter.class);
			romChunks.forEach((f, set) -> {
				TreeSet<Integer> offs = new TreeSet<>();
				set.forEach(a -> offs.add(Rom.fileOffset(a)));
				near.put(f, offs);
			});
			boolean any = false;
			for (Candidates c : cands.values()) {
				for (Frame fr : c.frames().values()) {
					if (who.containsKey(fr.address())) {
						continue;
					}
					Fighter best = null;
					int bestDist = NEAR;
					for (Candidates o : cands.values()) {
						if (!o.frames().containsKey(fr.address())) {
							continue;
						}
						int d = distance(fr.record(), near.get(o.fighter()));
						if (d < bestDist) {
							bestDist = d;
							best = o.fighter();
						}
					}
					if (best != null) {
						owned.get(best).add(fr.address());
						who.computeIfAbsent(fr.address(), k -> new HashSet<>()).add(best.ordinal());
						any = true;
					}
				}
			}
			if (!any) {
				break;
			}
			propagate(cands, owned, romChunks);
		}
		return owned;
	}

	/** Smallest distance between one of the record's ROM chunks and one of {@code offs}. */
	private static int distance(FrameRecord r, TreeSet<Integer> offs) {
		int best = Integer.MAX_VALUE;
		for (FrameRecord.Upload u : r.uploads()) {
			if (!u.fromRom()) {
				continue;
			}
			int o = Rom.fileOffset(u.bank() << 16 | u.pointer());
			Integer lo = offs.floor(o), hi = offs.ceiling(o);
			if (lo != null) {
				best = Math.min(best, o - lo);
			}
			if (hi != null) {
				best = Math.min(best, hi - o);
			}
		}
		return best;
	}

	private static void propagate(Map<Fighter, Candidates> cands, Map<Fighter, Set<Integer>> owned,
			Map<Fighter, Set<Integer>> romChunks) {
		boolean changed = true;
		while (changed) {
			changed = false;
			for (Candidates c : cands.values()) {
				Set<Integer> o = owned.get(c.fighter()), rc = romChunks.get(c.fighter());
				for (Frame fr : c.frames().values()) {
					if (o.contains(fr.address())) {
						for (FrameRecord.Upload u : fr.record().uploads()) {
							if (u.fromRom()) {
								changed |= rc.add(u.bank() << 16 | u.pointer());
							}
						}
					}
				}
				for (List<Integer> s : c.scripts().values()) {
					if (s.stream().anyMatch(o::contains)) {
						for (int r : s) {
							changed |= o.add(r);
						}
					}
				}
				for (Frame fr : c.frames().values()) {
					if (o.contains(fr.address())) {
						continue;
					}
					List<FrameRecord.Upload> roms = fr.record().uploads().stream().filter(FrameRecord.Upload::fromRom).toList();
					if (!roms.isEmpty() && roms.stream().allMatch(u -> rc.contains(u.bank() << 16 | u.pointer()))) {
						changed |= o.add(fr.address());
					}
				}
			}
		}

	}

	private static Candidates candidates(Graphics g, Fighter f) {
		Rom rom = g.rom();
		Set<Integer> starts = g.chunkStarts(f);
		Map<Integer, FrameRecord> records = new HashMap<>();
		Map<Integer, Boolean> valid = new HashMap<>();
		java.util.function.IntPredicate ok = a -> valid.computeIfAbsent(a, k -> {
			FrameRecord r = FrameRecord.read(rom, k);
			if (r == null || !uploadsValid(g, f, r, starts)) {
				return false;
			}
			records.put(k, r);
			return true;
		});

		int base = Rom.fileOffset(0x828000);
		Map<Integer, List<Integer>> found = new LinkedHashMap<>();
		for (int i = 0; i < 0x8000 - 2; i++) {
			List<Integer> recs = new ArrayList<>();
			int j = i;
			boolean ended = false;
			while (j + 2 <= 0x8000 && recs.size() < 64) {
				int w = rom.u16(base + j);
				j += 2;
				if (!ok.test(w | 0x8000)) {
					break;
				}
				recs.add(w | 0x8000);
				if ((w & 0x8000) == 0) {
					ended = true;
					break;
				}
			}
			if (ended && recs.size() >= 2) {
				found.put(0x8000 + i, List.copyOf(recs));
			}
		}

		List<Integer> banks = new ArrayList<>();
		banks.add(f.layoutBank(rom));
		for (int b : Fighter.layoutBanks(rom)) {
			if (!banks.contains(b)) {
				banks.add(b);
			}
		}
		Map<Integer, List<Integer>> scripts = new LinkedHashMap<>();
		Map<Integer, Frame> frames = new LinkedHashMap<>();
		Map<Integer, Map<Integer, FrameRecord.Upload>> uploads = new HashMap<>();
		for (Map.Entry<Integer, List<Integer>> e : found.entrySet()) {
			List<Integer> recs = e.getValue();
			int bestBank = -1;
			long bestScore = Long.MAX_VALUE;
			for (int b : banks) {
				long score = scriptScore(g, f, rom, b, recs, records, uploads);
				if (score < bestScore) {
					bestScore = score;
					bestBank = b;
				}
			}
			if (bestBank < 0) {
				continue;
			}
			scripts.put(e.getKey(), recs);
			for (int a : recs) {
				if (!frames.containsKey(a)) {
					FrameRecord r = records.get(a);
					Layout l = Layout.read(rom, bestBank, r.layout());
					frames.put(a, new Frame(r, l, new ArrayList<>(), carried(g, f, r, l, recs, records)));
				}
				frames.get(a).scripts().add(e.getKey());
			}
		}
		Map<Integer, Frame> fixed = new LinkedHashMap<>();
		frames.forEach((a, fr) -> fixed.put(a, new Frame(fr.record(), fr.layout(), List.copyOf(fr.scripts()), fr.carried())));
		return new Candidates(f, scripts, fixed);
	}

	/**
	 * How badly a script fits a layout bank: {@link Long#MAX_VALUE} if a layout can't be read or uses a tile outside the
	 * fighter's 128, otherwise (tiles missing) * 2^20 + (tiles uploaded but unused), summed over the script.
	 */
	private static long scriptScore(Graphics g, Fighter f, Rom rom, int bank, List<Integer> recs,
			Map<Integer, FrameRecord> records, Map<Integer, Map<Integer, FrameRecord.Upload>> uploads) {
		long missing = 0, unused = 0;
		Set<Integer> have = new HashSet<>();
		for (int b : recs) {
			have.addAll(uploads.computeIfAbsent(b, k -> uploadedTiles(g, f, records.get(k))).keySet());
		}
		for (int a : new java.util.LinkedHashSet<>(recs)) {
			Layout l = Layout.read(rom, bank, records.get(a).layout());
			if (l == null) {
				return Long.MAX_VALUE;
			}
			Set<Integer> need = tilesOf(l);
			if (need.stream().anyMatch(t -> t >= 0x80)) {
				return Long.MAX_VALUE;
			}
			Set<Integer> own = uploads.get(a).keySet();
			for (int t : need) {
				if (!have.contains(t)) {
					missing++;
				}
			}
			for (int t : own) {
				if (!need.contains(t)) {
					unused++;
				}
			}
		}
		return (missing << 20) + unused;
	}

	private static boolean uploadsValid(Graphics g, Fighter f, FrameRecord r, Set<Integer> starts) {
		int last = 0x100;
		for (FrameRecord.Upload u : r.uploads()) {
			if ((u.tile() & 0x0F) != 0 || u.tile() >= 0x80 || u.tile() >= last) {
				return false;
			}
			last = u.tile();
			if (u.fromRom()) {
				Graphics.Chunk c = g.chunk(f, u.pointer(), u.bank());
				if (c == null || c.size() == 0 || c.size() % 32 != 0 || c.size() > 0x800) {
					return false;
				}
			} else if (u.bank() != 0 || u.pointer() < 0x6000 || !starts.contains(u.pointer() - 0x6000)) {
				return false;
			}
		}
		return true;
	}

	static Set<Integer> tilesOf(Layout l) {
		Set<Integer> out = new HashSet<>();
		for (Layout.Piece p : l.pieces()) {
			int n = p.size() / 8;
			for (int dy = 0; dy < n; dy++) {
				for (int dx = 0; dx < n; dx++) {
					out.add(p.tileAt(dx, dy));
				}
			}
		}
		return out;
	}

	/** Tiles the layout draws that the record doesn't upload, taken from the frames before it in its script. */
	private static Map<Integer, Carried> carried(Graphics g, Fighter f, FrameRecord r, Layout l, List<Integer> script,
			Map<Integer, FrameRecord> records) {
		Set<Integer> missing = new TreeSet<>(tilesOf(l));
		missing.removeAll(uploadedTiles(g, f, r).keySet());
		Map<Integer, Carried> out = new HashMap<>();
		int at = script.indexOf(r.address());
		for (int k = 1; k < script.size() && !missing.isEmpty(); k++) {
			FrameRecord prev = records.get(script.get(Math.floorMod(at - k, script.size())));
			for (Map.Entry<Integer, FrameRecord.Upload> e : uploadedTiles(g, f, prev).entrySet()) {
				if (missing.remove(e.getKey())) {
					out.put(e.getKey(), new Carried(e.getValue(), prev.address()));
				}
			}
		}
		if (!missing.isEmpty()) {
			// Scripts that loop on a pose often upload only the rows that change and rely on rows a previous animation
			// uploaded (Leonardo's idle relies on the sword rows of $82:9ACB). Borrow them from a record that uploads
			// everything this one does, plus the missing tiles.
			for (FrameRecord other : records.values()) {
				if (missing.isEmpty()) {
					break;
				}
				if (other == r || !other.uploads().containsAll(r.uploads())) {
					continue;
				}
				for (Map.Entry<Integer, FrameRecord.Upload> e : uploadedTiles(g, f, other).entrySet()) {
					if (missing.remove(e.getKey())) {
						out.put(e.getKey(), new Carried(e.getValue(), other.address()));
					}
				}
			}
		}
		return out;
	}

	/** Tile number to the upload that fills it (the last one in record order, as the game copies them in order). */
	public static Map<Integer, FrameRecord.Upload> uploadedTiles(Graphics g, Fighter f, FrameRecord r) {
		Map<Integer, FrameRecord.Upload> out = new HashMap<>();
		for (FrameRecord.Upload u : r.uploads()) {
			Graphics.Chunk c = g.chunk(f, u.pointer(), u.bank());
			if (c == null) {
				continue;
			}
			for (int t = 0; t < c.size() / 32; t++) {
				out.put(u.tile() + t, u);
			}
		}
		return out;
	}
}
