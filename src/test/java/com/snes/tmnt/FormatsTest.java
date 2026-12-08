package com.snes.tmnt;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The small formats: addresses, tiles, plane-split streams, 16x16 pieces, text, expansion. */
class FormatsTest {

	@Test
	void loRomAddresses() {
		assertEquals(0x050000, Rom.fileOffset(0x8A8000));
		assertEquals(0x050000, Rom.fileOffset(0x0A8000));
		assertEquals(0x200000, Rom.fileOffset(0xC08000));
		assertEquals(0x3FFFFF, Rom.fileOffset(0xFFFFFF));
		assertEquals(0xC08000, Rom.cpuAddress(0x200000));
		assertEquals("$8A:8000", Rom.snesAddress(0x050000));
		for (int off : new int[]{0, 0x7FFF, 0x8000, 0x123456, 0x3FFFFF}) {
			assertEquals(off, Rom.fileOffset(Rom.cpuAddress(off)));
		}
	}

	@Test
	void tileCodecRoundTrips() {
		Random r = new Random(3);
		for (int bpp : new int[]{2, 4}) {
			int[] px = new int[64];
			for (int i = 0; i < 64; i++) {
				px[i] = r.nextInt(1 << bpp);
			}
			byte[] d = new byte[TileCodec.bytesPerTile(bpp)];
			TileCodec.encode(px, bpp, d, 0);
			int[] back = new int[64];
			TileCodec.decode(d, 0, bpp, back);
			assertArrayEquals(px, back);
		}
	}

	@Test
	void planeSplitIsUndone() {
		byte[] d = new byte[40];
		for (int i = 0; i < d.length; i++) {
			d[i] = (byte) i;
		}
		byte[] v = d.clone();
		Graphics.toVram(v);
		assertEquals(0, v[0]);
		assertEquals(8, v[1]);
		assertEquals(1, v[2]);
		assertEquals(39, v[39]); // past the last whole group: left alone
		Graphics.fromVram(v);
		assertArrayEquals(d, v);
	}

	@Test
	void sixteenBySixteenPiecesWrapLikeTheHardware() {
		Layout.Piece p = new Layout.Piece(0, 0, 0x2F, 0x10);
		assertEquals(0x2F, p.tileAt(0, 0));
		assertEquals(0x20, p.tileAt(1, 0)); // column wraps within the row
		assertEquals(0x3F, p.tileAt(0, 1));
		assertEquals(0x30, p.tileAt(1, 1));
		Layout.Piece last = new Layout.Piece(0, 0, 0xF0, 0x11); // tile $1F0
		assertEquals(0x100, last.tileAt(0, 1)); // row wraps within the name table, bit 8 kept
	}

	@Test
	void textRoundTrips() {
		String s = "ULTIMATE\nTOURNAMENT 0123, ?!'{2C}";
		byte[] b = Texts.encode(s);
		assertEquals(s, Texts.decode(b, 0, b.length));
		assertEquals(0x10, Texts.encode("a")[0]);
		assertThrows(IllegalArgumentException.class, () -> Texts.encode("{FF}"));
		assertThrows(IllegalArgumentException.class, () -> Texts.encode("~"));
	}

	@Test
	void expansionNeverCrossesABank() {
		Rom rom = Rom.of(new byte[Expansion.BASE]);
		int a = Expansion.allocate(rom, 0x7000);
		assertEquals(4 * 1024 * 1024, rom.length());
		assertEquals(0x0C, rom.u8(0x7FD7));
		assertEquals(Expansion.BASE + 16, a);
		int b = Expansion.allocate(rom, 0x2000);
		assertEquals(Expansion.BASE + 0x8000, b);
		assertTrue(Expansion.isExpanded(rom));
	}

	@Test
	void checksumIsFixed() {
		Rom rom = Rom.of(new byte[0x10000]);
		rom.data()[5] = 9;
		rom.fixChecksum();
		assertTrue(rom.checksumValid());
		assertEquals(0xFFFF, rom.storedChecksum() ^ (rom.u16(0x7FDC)));
	}
}
