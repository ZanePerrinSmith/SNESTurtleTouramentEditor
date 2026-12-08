package com.snes.tmnt;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonamiLzTest {

	private static void roundTrip(byte[] data) {
		byte[] packed = KonamiLz.compress(data, false);
		assertTrue(KonamiLz.isStream(packed, 0, 0x10000) || data.length == 0);
		assertEquals(packed.length, KonamiLz.compressedSize(packed, 0));
		assertArrayEquals(data, KonamiLz.decompress(packed, 0));
	}

	@Test
	void roundTripsTileLikeData() {
		Random r = new Random(1);
		for (int n : new int[]{1, 2, 31, 33, 257, 1023, 1024, 1025, 5000}) {
			byte[] d = new byte[n];
			for (int i = 0; i < n; i++) {
				// runs of zeros, repeats and noise, like 4bpp tiles
				d[i] = (byte) (i % 97 < 40 ? 0 : i % 7 == 0 ? r.nextInt(256) : d[Math.max(0, i - 32)]);
			}
			roundTrip(d);
		}
	}

	@Test
	void roundTripsRandomData() {
		Random r = new Random(2);
		byte[] d = new byte[3000];
		r.nextBytes(d);
		roundTrip(d);
	}

	@Test
	void flagBitIsKept() {
		byte[] packed = KonamiLz.compress(new byte[100], true);
		assertTrue(KonamiLz.flag(packed, 0));
		assertEquals(packed.length, KonamiLz.compressedSize(packed, 0));
	}

	/** $80 is 256 literals: the count is an 8-bit DEC $0E / BEQ loop in the game's decompressor ($80:A40B). */
	@Test
	void literalCommandZeroMeans256() {
		byte[] s = new byte[2 + 1 + 256];
		s[2] = (byte) 0x80;
		for (int i = 0; i < 256; i++) {
			s[3 + i] = (byte) i;
		}
		s[0] = (byte) s.length;
		s[1] = (byte) (s.length >> 8);
		byte[] out = KonamiLz.decompress(s, 0);
		assertEquals(256, out.length);
		assertEquals(255, out[255] & 0xFF);
		assertTrue(KonamiLz.isStream(s, 0, 0x10000));
	}

	@Test
	void commandsDecodeAsTheGameDoes() {
		// $C2 07: 4 x 7; $A0 01 02: pairs (0,1) (0,2); $E1: 3 zeros; $FF 00: 2 zeros; copy 3 bytes from output 0.
		int raw = (0 + 0x3DF) & 0x3FF;
		byte[] s = {0, 0, (byte) 0xC2, 7, (byte) 0xA0, 1, 2, (byte) 0xE1, (byte) 0xFF, 0, (byte) (1 << 2 | raw >> 8), (byte) raw};
		s[0] = (byte) s.length;
		byte[] want = {7, 7, 7, 7, 0, 1, 0, 2, 0, 0, 0, 0, 0, 7, 7, 7};
		assertArrayEquals(want, KonamiLz.decompress(s, 0));
	}

	@Test
	void rejectsCommandsThatRunPastTheHeaderSize() {
		byte[] s = {4, 0, (byte) 0x83, 1, 2, 3};
		assertFalse(KonamiLz.isStream(s, 0, 0x10000));
		byte[] ok = Arrays.copyOf(s, 6);
		ok[0] = 6;
		assertTrue(KonamiLz.isStream(ok, 0, 0x10000));
	}
}
