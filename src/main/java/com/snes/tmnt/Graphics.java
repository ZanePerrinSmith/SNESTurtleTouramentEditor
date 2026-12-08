package com.snes.tmnt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The fighters' sprite graphics, decompressed and editable.
 * <p>
 * When a round starts, each fighter's load list decompresses one or more streams into WRAM: $7E:6000-$7E:FFFF for
 * player 1, $7F:6000-$7F:FFFF for player 2. Each stream decompresses to a chain of tile chunks, each a 16-bit byte
 * count followed by 4bpp tiles; frame records point at those chunks. Some frames also take chunks straight from the
 * ROM (uncompressed, same size-word format).
 * <p>
 * A stream may be loaded by several fighters: all four turtles load $92:8000 (the body poses they share) into the
 * start of their buffer. It is decompressed once here, so painting it changes every fighter that loads it.
 */
public final class Graphics {

	/** A compressed stream, held decompressed. */
	public static final class Stream implements ByteStore {
		private int address;
		private int capacity;
		private final boolean flag;
		private final byte[] data;
		private boolean dirty;
		/** Its bytes overlap another stream's, so it is only ever written to new space. */
		private boolean overlapped;
		/**
		 * Tiles stored a plane pair at a time (header bit 15, video memory loads only): held here in the order the game
		 * puts them in video memory, and split again when saved. See {@link #toVram}.
		 */
		private boolean planar;
		/** Seen being loaded in Mesen (a stage list), so never dropped as a false find. */
		private boolean confirmed;
		private final Set<Fighter> users = EnumSet.noneOf(Fighter.class);
		private final List<LoadList.Entry> entries = new ArrayList<>();

		private Stream(Rom rom, int address) {
			this.address = address;
			int off = Rom.fileOffset(address);
			this.capacity = KonamiLz.compressedSize(rom.data(), off);
			this.flag = KonamiLz.flag(rom.data(), off);
			this.data = KonamiLz.decompress(rom.data(), off);
		}

		/** Current CPU address of the compressed stream (changes if it is moved on save). */
		public int address() {
			return address;
		}

		public int length() {
			return data.length;
		}

		public Set<Fighter> users() {
			return users;
		}

		/** The load-list entries that load this stream (bank $87). */
		public List<LoadList.Entry> entries() {
			return entries;
		}

		/** Bytes the compressed stream may use where it is now. */
		public int capacity() {
			return capacity;
		}

		public boolean isDirty() {
			return dirty;
		}

		/** Whether the stream's tiles are stored plane-split in the ROM (header bit 15); shown here as the game shows them. */
		public boolean isPlanar() {
			return planar;
		}

		@Override
		public byte[] bytes() {
			return data;
		}

		@Override
		public void touched() {
			dirty = true;
		}

		@Override
		public String describe() {
			return "stream " + Rom.hex24(address);
		}
	}

	/** Where a stream lands in a fighter's buffer: {@code dest} is the offset from $6000. */
	public record Placement(Stream stream, int dest) {
	}

	/** A byte position in a store. */
	public record Loc(ByteStore store, int offset) {
	}

	private final Rom rom;
	private final ByteStore romStore;
	private final Map<Integer, Stream> streams = new LinkedHashMap<>();
	private final Map<Fighter, List<Placement>> placements = new EnumMap<>(Fighter.class);

	public Graphics(Rom rom) {
		this.rom = rom;
		this.romStore = new ByteStore() {
			@Override
			public byte[] bytes() {
				return rom.data();
			}

			@Override
			public void touched() {
				rom.markDirty();
			}

			@Override
			public String describe() {
				return "ROM";
			}
		};
		for (Fighter f : Fighter.values()) {
			List<Placement> list = new ArrayList<>();
			for (LoadList.Entry e : LoadList.read(rom, f.p1List(rom)).entries()) {
				if (e.dest() >> 16 != 0x7E || (e.dest() & 0xFFFF) < 0x6000) {
					continue;
				}
				Stream s = streams.computeIfAbsent(e.source(), a -> new Stream(rom, a));
				s.users.add(f);
				list.add(new Placement(s, (e.dest() & 0xFFFF) - 0x6000));
			}
			placements.put(f, List.copyOf(list));
		}
		List<LoadList.Entry> scanned = LoadList.scan(rom);
		for (LoadList.Entry e : scanned) {
			if (!streams.containsKey(e.source())) {
				try {
					streams.put(e.source(), new Stream(rom, e.source()));
				} catch (RuntimeException ex) {
					// not a stream after all (the scan goes by shape)
				}
			}
			Stream s = streams.get(e.source());
			if (s != null) {
				s.entries.add(e);
			}
		}
		for (int a : Stage.listedStreams(rom)) {
			Stream s = streams.get(a);
			if (s == null) {
				try {
					s = new Stream(rom, a);
				} catch (RuntimeException ex) {
					continue;
				}
				streams.put(a, s);
				for (LoadList.Entry e : scanned) {
					if (e.source() == a) {
						s.entries.add(e);
					}
				}
			}
			s.confirmed = true;
		}
		dropNested();
		for (Stream s : streams.values()) {
			if (s.flag && !s.entries.isEmpty() && s.entries.stream().noneMatch(Graphics::isWram)) {
				s.planar = true;
				toVram(s.data);
			}
		}
	}

	private static boolean isWram(LoadList.Entry e) {
		int bank = e.dest() >> 16;
		return bank == 0x7E || bank == 0x7F;
	}

	/**
	 * The video memory loader ($80:9BFB) reorders streams whose header has bit 15 set: in each 16-byte group, byte k
	 * and byte k+8 become the pair 2k, 2k+1 (the two bit planes of a tile row were stored apart). Bytes past the last
	 * whole group are left alone.
	 */
	static void toVram(byte[] d) {
		byte[] g = new byte[16];
		for (int o = 0; o + 16 <= d.length; o += 16) {
			for (int k = 0; k < 8; k++) {
				g[2 * k] = d[o + k];
				g[2 * k + 1] = d[o + 8 + k];
			}
			System.arraycopy(g, 0, d, o, 16);
		}
	}

	/** The inverse of {@link #toVram}. */
	static void fromVram(byte[] d) {
		byte[] g = new byte[16];
		for (int o = 0; o + 16 <= d.length; o += 16) {
			for (int k = 0; k < 8; k++) {
				g[k] = d[o + 2 * k];
				g[8 + k] = d[o + 2 * k + 1];
			}
			System.arraycopy(g, 0, d, o, 16);
		}
	}

	/** The stream whose compressed bytes are now at {@code address} (it may have moved since loading), or null. */
	public Stream streamAt(int address) {
		Stream s = streams.get(address);
		if (s != null && s.address == address) {
			return s;
		}
		for (Stream t : streams.values()) {
			if (t.address == address) {
				return t;
			}
		}
		return null;
	}

	/**
	 * The scan goes by shape, so some "streams" are really runs of other data that happen to parse, overlapping real
	 * streams (one at $BB:9B85 claims 20 KB that hold $BB:A4A8 and others). A stream named by only one load-list entry
	 * is dropped if it overlaps one that a fighter loads, one named more often, or one that starts earlier. Streams
	 * that still overlap (both named twice or more, such as $8C:A783 and $8C:A98E) are kept but marked, and are never
	 * written back in place, so saving one cannot damage the other.
	 */
	private void dropNested() {
		List<Stream> order = new ArrayList<>(streams.values());
		order.sort(java.util.Comparator.comparing((Stream x) -> x.users.isEmpty() && !x.confirmed)
				.thenComparing(x -> -x.entries.size()).thenComparingInt(x -> Rom.fileOffset(x.address)));
		List<Stream> kept = new ArrayList<>();
		for (Stream s : order) {
			int o = Rom.fileOffset(s.address), e = o + s.capacity;
			Stream hit = null;
			for (Stream k : kept) {
				int ko = Rom.fileOffset(k.address);
				if (ko < e && o < ko + k.capacity) {
					hit = k;
					break;
				}
			}
			if (hit != null && s.users.isEmpty() && !s.confirmed && s.entries.size() <= 1) {
				streams.remove(s.address);
				continue;
			}
			if (hit != null) {
				for (Stream k : kept) {
					int ko = Rom.fileOffset(k.address);
					if (ko < e && o < ko + k.capacity) {
						k.overlapped = true;
					}
				}
				s.overlapped = true;
			}
			kept.add(s);
		}
	}

	public Rom rom() {
		return rom;
	}

	public ByteStore romStore() {
		return romStore;
	}

	public List<Placement> placements(Fighter f) {
		return placements.get(f);
	}

	/** Every compressed stream named by a load list: the fighters' first, then the rest in ROM order of their lists. */
	public java.util.Collection<Stream> streams() {
		return streams.values();
	}

	/**
	 * The byte a fighter's buffer holds at WRAM address {@code $7E:ptr} (ptr $6000-$FFFF), as the stream and offset it
	 * came from, or null if no stream loads it. Later list entries win, as in the game.
	 */
	public Loc resolve(Fighter f, int ptr) {
		int off = ptr - 0x6000;
		List<Placement> list = placements.get(f);
		for (int i = list.size() - 1; i >= 0; i--) {
			Placement p = list.get(i);
			if (off >= p.dest() && off < p.dest() + p.stream().length()) {
				return new Loc(p.stream(), off - p.dest());
			}
		}
		return null;
	}

	/** Offsets (from $6000) of every tile chunk in the fighter's buffer, found by walking each stream's chunk chain. */
	public Set<Integer> chunkStarts(Fighter f) {
		Set<Integer> out = new java.util.HashSet<>();
		for (Placement p : placements.get(f)) {
			byte[] d = p.stream().bytes();
			int o = 0;
			while (o + 2 <= d.length) {
				int size = (d[o] & 0xFF) | (d[o + 1] & 0xFF) << 8;
				if (size == 0 || size % 32 != 0 || o + 2 + size > d.length) {
					break;
				}
				out.add(p.dest() + o);
				o += 2 + size;
			}
		}
		return out;
	}

	/** A tile chunk: where its tiles start and how many bytes of tiles it has. */
	public record Chunk(Loc tiles, int size) {
	}

	/**
	 * The chunk an upload entry points at: {@code bank} 0 means the fighter's WRAM buffer, $80 and up a ROM address.
	 * Returns null if it cannot be read.
	 */
	public Chunk chunk(Fighter f, int ptr, int bank) {
		if (bank >= 0x80) {
			int off = Rom.fileOffset(bank << 16 | ptr);
			if (ptr < 0x8000 || off + 2 > rom.length()) {
				return null;
			}
			int size = rom.u16(off);
			return off + 2 + size <= rom.length() ? new Chunk(new Loc(romStore, off + 2), size) : null;
		}
		Loc at = resolve(f, ptr);
		if (at == null || at.offset() + 2 > at.store().bytes().length) {
			return null;
		}
		byte[] d = at.store().bytes();
		int size = (d[at.offset()] & 0xFF) | (d[at.offset() + 1] & 0xFF) << 8;
		if (at.offset() + 2 + size > d.length) {
			return null;
		}
		return new Chunk(new Loc(at.store(), at.offset() + 2), size);
	}

	public boolean hasUnsavedStreams() {
		return streams.values().stream().anyMatch(Stream::isDirty);
	}

	/** What {@link #writeBack} did. */
	public record WriteReport(int inPlace, int moved, List<String> notes) {
	}

	/**
	 * Recompresses every edited stream and writes it to the ROM: in place if it fits in the space the old stream used,
	 * otherwise in the expanded ROM (growing the ROM to 4 MiB if needed), repointing every load list that names it.
	 */
	public WriteReport writeBack() {
		int inPlace = 0, moved = 0;
		List<String> notes = new ArrayList<>();
		List<LoadList.Entry> refsScan = null;
		for (Stream s : streams.values()) {
			if (!s.dirty) {
				continue;
			}
			byte[] raw = s.data;
			if (s.planar) {
				raw = s.data.clone();
				fromVram(raw);
			}
			byte[] packed = KonamiLz.compress(raw, s.flag);
			if (!Arrays.equals(KonamiLz.decompress(packed, 0), raw)) {
				throw new IllegalStateException("Recompressing " + s.describe() + " did not round-trip");
			}
			if (packed.length <= s.capacity && !s.overlapped) {
				System.arraycopy(packed, 0, rom.data(), Rom.fileOffset(s.address), packed.length);
				inPlace++;
			} else {
				int old = s.address;
				if (refsScan == null) {
					refsScan = LoadList.scan(rom);
				}
				List<Integer> refs = new ArrayList<>();
				for (LoadList.Entry e : refsScan) {
					if (e.source() == old) {
						refs.add(e.fileOffset() + 3);
					}
				}
				if (refs.isEmpty()) {
					// Moving it would leave nothing pointing at the new copy, and the edit would silently be lost.
					notes.add(Rom.hex24(old) + " was not saved: it no longer fits in place and no load list in bank $87 "
							+ "names it, so it can't be moved. Undo the edit or make it compress smaller.");
					continue;
				}
				int off = Expansion.allocate(rom, packed.length);
				System.arraycopy(packed, 0, rom.data(), off, packed.length);
				int now = Rom.cpuAddress(off);
				for (int r : refs) {
					rom.put24(r, now);
				}
				boolean shared = s.overlapped;
				s.address = now;
				s.capacity = packed.length;
				s.overlapped = false;
				moved++;
				notes.add(Rom.hex24(old) + (shared ? " (which shares bytes with another stream)" : " grew to "
						+ packed.length + " bytes and") + " moved to " + Rom.hex24(now)
						+ " (" + refs.size() + " load list entries repointed)");
			}
			s.dirty = false;
			rom.markDirty();
		}
		return new WriteReport(inPlace, moved, notes);
	}
}
