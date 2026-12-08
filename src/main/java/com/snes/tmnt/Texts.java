package com.snes.tmnt;

import java.util.ArrayList;
import java.util.List;

/**
 * The game's text: story scenes, the fighters' win quotes, menus and HUD words.
 * <p>
 * One byte per character: space $00, digits 0-9 $01-$0A, comma $0D, full stop $0E, question mark $0F, A-Z $10-$29,
 * exclamation mark $2A, apostrophe $2F, new line $FE, end $FF. Other codes (quotes $2C-$2E, $0C and the like) are
 * shown as {XX}. Strings are reached through pointer tables (16-bit, same bank), so a string can be changed in place
 * as long as it gets no longer: a shorter one simply ends earlier.
 * <p>
 * Menu and HUD strings in bank $81 begin with a 16-bit position on screen (a tilemap offset), which is kept apart
 * from the text. Story and quote text is in banks $86 and $87.
 * <p>
 * The strings are found by shape: runs that end in $FF and are mostly letters and spaces.
 */
public final class Texts {

	/** A string: {@code offset} is where its bytes start (after any position), {@code room} how many bytes it may use. */
	public record Text(int offset, int room, int position) {
		public boolean hasPosition() {
			return position >= 0;
		}
	}

	private static final int[] BANKS = {0x81, 0x86, 0x87};
	private static final String DIGITS = "0123456789";

	private Texts() {
	}

	public static List<Text> scan(Rom rom) {
		List<Text> out = new ArrayList<>();
		byte[] d = rom.data();
		for (int bank : BANKS) {
			int base = Rom.fileOffset(bank << 16 | 0x8000);
			int prevEnd = base - 1;
			for (int i = base; i < base + 0x8000; i++) {
				if ((d[i] & 0xFF) != 0xFF) {
					continue;
				}
				int start = Math.max(prevEnd + 1, i - 240);
				prevEnd = i;
				int n = i - start;
				if (n < 4) {
					continue;
				}
				int letters = 0, plain = 0;
				for (int k = start; k < i; k++) {
					int b = d[k] & 0xFF;
					if (b >= 0x10 && b <= 0x29) {
						letters++;
					}
					if (b >= 0x10 && b <= 0x29 || b == 0 || b == 0xFE) {
						plain++;
					}
				}
				if (letters < 3 || plain * 10 < n * 7) {
					continue;
				}
				int pos = -1;
				if (bank == 0x81 && n > 2 && (d[start + 1] & 0xFF) < 0x30) {
					pos = (d[start] & 0xFF) | (d[start + 1] & 0xFF) << 8;
					start += 2;
				}
				out.add(new Text(start, i - start, pos));
			}
		}
		return out;
	}

	public static String decode(byte[] d, int off, int len) {
		StringBuilder sb = new StringBuilder();
		for (int k = off; k < off + len; k++) {
			int b = d[k] & 0xFF;
			if (b == 0) {
				sb.append(' ');
			} else if (b >= 1 && b <= 10) {
				sb.append(DIGITS.charAt(b - 1));
			} else if (b >= 0x10 && b <= 0x29) {
				sb.append((char) ('A' + b - 0x10));
			} else if (b == 0x0D) {
				sb.append(',');
			} else if (b == 0x0E) {
				sb.append('.');
			} else if (b == 0x0F) {
				sb.append('?');
			} else if (b == 0x2A) {
				sb.append('!');
			} else if (b == 0x2F) {
				sb.append('\'');
			} else if (b == 0xFE) {
				sb.append('\n');
			} else {
				sb.append(String.format("{%02X}", b));
			}
		}
		return sb.toString();
	}

	/** The bytes for {@code s} (without the end mark). Throws with a readable message on characters it can't write. */
	public static byte[] encode(String s) {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		String t = s.replace("\r", "");
		for (int i = 0; i < t.length(); i++) {
			char c = Character.toUpperCase(t.charAt(i));
			if (c == '{') {
				int close = t.indexOf('}', i);
				if (close != i + 3) {
					throw new IllegalArgumentException("Write other codes as {XX}, two hex digits");
				}
				int v = Integer.parseInt(t.substring(i + 1, close), 16);
				if (v == 0xFF) {
					throw new IllegalArgumentException("{FF} ends a string; it can't be inside one");
				}
				out.write(v);
				i = close;
			} else if (c == ' ') {
				out.write(0);
			} else if (c >= '0' && c <= '9') {
				out.write(1 + c - '0');
			} else if (c >= 'A' && c <= 'Z') {
				out.write(0x10 + c - 'A');
			} else if (c == ',') {
				out.write(0x0D);
			} else if (c == '.') {
				out.write(0x0E);
			} else if (c == '?') {
				out.write(0x0F);
			} else if (c == '!') {
				out.write(0x2A);
			} else if (c == '\'') {
				out.write(0x2F);
			} else if (c == '\n') {
				out.write(0xFE);
			} else {
				throw new IllegalArgumentException("The game's font has no '" + t.charAt(i) + "'");
			}
		}
		return out.toByteArray();
	}

	public static String text(Rom rom, Text t) {
		return decode(rom.data(), t.offset(), used(rom, t));
	}

	/** Bytes the string uses now (up to its end mark), at most its room. */
	public static int used(Rom rom, Text t) {
		for (int k = 0; k < t.room(); k++) {
			if (rom.u8(t.offset() + k) == 0xFF) {
				return k;
			}
		}
		return t.room();
	}

	/** Writes {@code s} in place, ending it with $FF. */
	public static void write(Rom rom, Text t, String s) {
		byte[] b = encode(s);
		if (b.length > t.room()) {
			throw new IllegalArgumentException("Too long: " + b.length + " bytes, room for " + t.room());
		}
		System.arraycopy(b, 0, rom.data(), t.offset(), b.length);
		rom.put8(t.offset() + b.length, 0xFF);
	}
}
