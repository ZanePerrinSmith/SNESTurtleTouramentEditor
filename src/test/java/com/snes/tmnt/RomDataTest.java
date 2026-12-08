package com.snes.tmnt;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks against the real game. Run with {@code mvn test -Dtmnt.rom=path\to\rom.sfc}; skipped without it. The ROM is
 * only read: anything saved goes to a temporary folder.
 */
class RomDataTest {

	private static Rom rom;
	private static byte[] original;

	@BeforeAll
	static void load() throws IOException {
		String p = System.getProperty("tmnt.rom");
		assumeTrue(p != null && Files.isRegularFile(Path.of(p)), "set -Dtmnt.rom to the Tournament Fighters (USA) ROM");
		rom = Rom.load(Path.of(p));
		original = rom.data().clone();
	}

	private static Rom fresh() {
		return Rom.of(original.clone());
	}

	@Test
	void isTheUsaRomWithAValidChecksum() {
		assertTrue(rom.internalTitle().startsWith("T.M.N.T.5"));
		assertEquals(2 * 1024 * 1024, rom.length());
		assertTrue(rom.checksumValid());
	}

	/**
	 * Every stream decompresses and recompresses to the same bytes, and fits back in place unless it shares bytes with
	 * another stream (README: 508 of 514). No stream a fighter or a stage loads (the ones checked in Mesen) uses the $80
	 * command, so reading it as 256 literals, as the game's code does, changes none of them.
	 */
	@Test
	void everyStreamRoundTripsAndFits() {
		Rom r0 = fresh();
		Graphics g = new Graphics(r0);
		int fit = 0, total = 0, uses80 = 0;
		for (Graphics.Stream s : g.streams()) {
			total++;
			byte[] raw = s.bytes().clone();
			if (s.isPlanar()) {
				Graphics.fromVram(raw);
			}
			byte[] packed = KonamiLz.compress(raw, KonamiLz.flag(original, Rom.fileOffset(s.address())));
			assertArrayEquals(raw, KonamiLz.decompress(packed, 0), s.describe());
			if (packed.length <= s.capacity()) {
				fit++;
			}
			if ((!s.users().isEmpty() || Stage.listedStreams(r0).contains(s.address()))
					&& usesLiteral80(original, Rom.fileOffset(s.address()))) {
				uses80++;
			}
		}
		assertEquals(514, total);
		assertTrue(fit >= 508, "fit " + fit);
		assertNotNull(g.streamAt(0xA8999B), "the stream that $99:9B4F was a misaligned read of");
		assertEquals(null, g.streamAt(0x908000), "$90:8000 parsed only with $80 read as 0 literals");
		assertEquals(0, uses80);
	}

	/** Walks a stream's commands and reports whether any is $80. */
	private static boolean usesLiteral80(byte[] d, int off) {
		int size = KonamiLz.compressedSize(d, off), y = 2;
		while (y < size) {
			int b = d[off + y++] & 0xFF;
			if (b == 0x80) {
				return true;
			}
			if (b < 0x80 || b >= 0xC0 && b < 0xE0 || b == 0xFF) {
				y++;
			} else if (b < 0xA0) {
				y += b & 0x1F; // never $80 here
			} else if (b < 0xC0) {
				y += (b & 0x1F) + 2;
			}
		}
		return false;
	}

	@Test
	void everyFighterHasFrames() {
		Map<Fighter, FrameCatalog> all = FrameCatalog.buildAll(new Graphics(fresh()));
		for (Fighter f : Fighter.values()) {
			FrameCatalog c = all.get(f);
			assertFalse(c.frames().isEmpty(), f.label());
			for (FrameCatalog.Frame fr : c.frames()) {
				assertNotNull(c.frame(fr.address()));
			}
		}
		assertNotNull(all.get(Fighter.LEONARDO).frame(0x9AAA), "Leonardo's idle $82:9AAA");
	}

	@Test
	void everyStageLoadsWithoutProblems() {
		Graphics g = new Graphics(fresh());
		for (int n = 0; n < Stage.COUNT; n++) {
			Stage s = new Stage(g, Stage.definition(n));
			assertEquals(java.util.List.of(), s.problems(), "stage " + n);
			assertEquals(2, s.layers().size());
		}
	}

	@Test
	void textsAreFound() {
		assertEquals(521, Texts.scan(rom).size());
	}

	/** An edited stream that no longer fits moves to the expanded ROM, its lists follow, and it reads back. */
	@Test
	void savingMovesAGrownStream(@TempDir Path dir) throws IOException {
		Rom r = fresh();
		Graphics g = new Graphics(r);
		Graphics.Stream s = g.streamAt(0x8AC612); // a title-screen stream (README)
		assertNotNull(s);
		new Random32(7).fill(s.bytes()); // noise compresses badly, so it must move
		s.touched();
		Graphics.WriteReport report = g.writeBack();
		assertEquals(1, report.moved(), report.notes().toString());
		assertTrue(Expansion.isExpanded(r));
		int now = s.address();
		assertTrue(now >> 16 >= 0xC0, Rom.hex24(now));
		Path out = dir.resolve("edited.sfc");
		r.save(out);
		Rom back = Rom.load(out);
		assertTrue(back.checksumValid());
		byte[] want = s.bytes().clone();
		if (s.isPlanar()) {
			Graphics.fromVram(want);
		}
		assertArrayEquals(want, KonamiLz.decompress(back.data(), Rom.fileOffset(now)));
		// every load-list entry that named the old address now names the new one
		assertFalse(LoadList.scan(back).stream().anyMatch(e -> e.source() == 0x8AC612));
		assertTrue(LoadList.scan(back).stream().anyMatch(e -> e.source() == now));
		// and nothing outside the stream's old bytes, the entries, the header and the expansion changed
		int diffs = 0;
		for (int i = 0; i < Expansion.BASE; i++) {
			if (original[i] != back.data()[i]) {
				diffs++;
			}
		}
		assertTrue(diffs <= 3 * 8 + 4 + 1, "bytes changed in the original 2 MiB: " + diffs);
	}

	/** A small deterministic byte filler (java.util.Random would do; this keeps the data independent of the JDK). */
	private record Random32(int seed) {
		void fill(byte[] d) {
			int x = seed;
			for (int i = 0; i < d.length; i++) {
				x ^= x << 13;
				x ^= x >>> 17;
				x ^= x << 5;
				d[i] = (byte) x;
			}
		}
	}

	@Test
	void theOriginalRomIsUntouched() throws IOException {
		assertArrayEquals(original, Arrays.copyOf(Files.readAllBytes(Path.of(System.getProperty("tmnt.rom"))), original.length));
	}
}
