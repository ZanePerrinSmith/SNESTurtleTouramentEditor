package com.snes.tmnt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How long each frame of an animation script is shown.
 * <p>
 * Most scripts are started by $86:CABD with Y = the script and A = a <b>timing header</b>, both in bank $82. The header
 * is 4 bytes, one per game speed ($194A, 0-3; 0 is the default): byte s is the offset from the header to that speed's
 * list of durations, one byte per script entry, in frames. Lists of different headers may share bytes. A value of 255
 * effectively holds the frame. These scripts don't loop: after the last entry (the one without bit 15) the move's code
 * takes over. The header usually sits right after its script, but not always, and a script can be started with
 * different headers by different moves.
 * <p>
 * Other scripts (idle and walk loops among them) are <b>even</b>: every entry lasts the same number of frames, and the
 * script loops. $86:C929 takes Y = script and A = that number of frames; $86:C923 first turns an index into frames
 * through the table at $81:EC77 (4 bytes per index, one per game speed, the same table attack records use, via
 * $85:E5B1). The editor can change the number where it is an immediate in the code that starts the script:
 * {@code LDY #script / LDA #index / JSL $86:C923}, {@code LDA #index / JSL $85:E5B1 / LDY #script / JSL $86:C929}
 * (both an index) or {@code LDY #script / LDA #frames / JSL $86:C929} (frames). Many are computed instead (the
 * turtles' idle comes through a table at $84:9ACA); for those the frames seen in Mesen at game speed 0 are shown.
 * <p>
 * Which header goes with which script is set by the move code, often through tables, so the editor uses a fixed list:
 * the immediates of every LDY #script / LDA #header / JSL $86:CABD in the ROM, plus every pair logged in Mesen while
 * each of the 12 fighters played a long fight (an exec hook on $86:CABD).
 */
public final class AnimationTimings {

	public static final int SPEEDS = 4;
	private static final int FIXED_TABLE = 0x81EC77;

	/** Script and timing-header pairs logged in Mesen (both bank $82), 8 hex digits each. */
	private static final String TRACED = ""
			+ "8092A310 8096A310 809AA36C 8704870F 8753875D 8773878A 8775878E 87D887F3 88218838 888688A0 88EE8909 89378955 "
			+ "8983899B 89BD8A0A 8A548A6B 8A568A6F 8AB98B02 8BA98BC2 8C178C24 8C828C9C 8D6E8D84 8DE18DF6 8EE3A310 8EE7A310 "
			+ "8EEBA36C 8EF3A386 8EFFA310 9640964B 969B96A5 96BB96DD 9713972A 97789796 97D497EF 981D9836 9860986A 995F9970 "
			+ "9A769A7A A164A16C A180A188 A19CA1A0 A1B0A1B6 A1C6A1CE A1FEA208 A220A226 A236A23C A24CA254 A268A26E A27EA284 "
			+ "A294A29C A2B8A2DC A2F0A2F8 A30CA310 A31CA310 A334A33C A334A350 A364A36C A396A3A2 A396A3BE A3DAA3DE A3EAA3F4 "
			+ "A410A44C A41CA468 A47CA488 A4B8A4C0 A4B8A4D4 A4E8A4F0 A524A530 A52AA530 ADF4AE14 AE28AE40 AE5CAE6C AE80AE88 "
			+ "AE9CAEC4 AEDCAEEC AF06AF36 AF52AF58 AF68AF76 AFBAAFCC AFBAAFDC AFE8AFFA AFE8B00A B02EB03A B056AFCC B056AFDC "
			+ "B068B06C B078A310 B07CA310 B084A36C B092B09A B0AEAFDC B7E9A310 B7EDA310 B7F1A36C B7F9A386 B805A310 B988B9A1 "
			+ "B98AB9A5 B9F3BA1D BA57BA6D BAE1BABF BAE1BAFA BB4CBB72 BBEABBFF BC21BC47 BC79BC98 BC7BBC9C BCF0BD05 BD27BD57 "
			+ "BD91BDAD BDD7BDE4 BDFABE1D BE6ABE7F BEA1BEC7 BF4DBF61 BF4DBF93 BFC5BFCD BFEBBFEF C3CEA310 C3D2A310 C3DAA36C "
			+ "C42AC430 C440C44C C490C496 C4A6C4B0 C4E8C4F0 C504C508 C514C51C C538C544 C560C568 C584C58E C5A6C5AA C5BAC5C0 "
			+ "C5ECC5F6 C60EC616 C632C638 CD21CD27 CD37CD3D CD69CD73 CD8BA226 CD91A23C CD97A254 CD9FCDAB CDC7A284 CDCDA29C "
			+ "CDDDA2F8 CDF5CDFF CE1BCE23 CE3FCE23 CE45A310 CE49A310 CE55A36C CE63CE6B CE7FCE89 CEA1CEA7 CEB7CEBF CED3CEDB "
			+ "CEEFCEFD CF1DCF21 CF3BA530 CF41A530 D4EED4F4 D51AA1EA D522A208 D538A254 D540A226 D540A23C D540A26E D546D54C "
			+ "D546D55C D56CD57C D598A2DC D5A8D5B2 D5E2D5EA D612D61C D634A310 D638A310 D644A36C D652D65A D6C4D6CC D6F0A530 "
			+ "D6F6A530 DE20A1B6 DE26CD3D DE3CA1EA DE44A208 DE54A254 DE5CA226 DE5CA26E DE62A284 DE68D54C DE6ED57C DE7AA2F8 "
			+ "DE82A2DC DE92DE9C DEB4A1A0 DEB8A310 DEBCA310 DEC0A310 DEC8A36C DED6DEDE DEF2DF02 DEF6DF02 DF1EDF24 DFA0DFA4 "
			+ "DFB8DFC2 DFDEA530 DFE4A530 E6E2E6EE E6E2E6FE E70AE722 E742E75E E782E796 E7B2E7CA E7EAE802 E822E82E E842E856 "
			+ "E872E886 E8A2E8BA E8DAE8FA E926E93A E956E96A E986E99A E9B6E9C2 E9D6E9EA EA06EA1A EA42E6EE EA42EA4A EAA6EAAE "
			+ "EAD8EAFC EAE4EAFC EAF0EAFC EB14EB1E EB36A36C F0A6F0B2 F0C2A310 F0C6A310 F0CAA36C F0E0F0EA F102F10C F12EF136 "
			+ "F176F17E F192F198 F1A8F1B6 F1E4F1EC F23AF242 F256F25C F272F27A F274F28E F2C8A310 F2CCF2D0 F2DCF2E0 F2ECF2F2 "
			+ "F31EF322 F48BF491 F4D1F4E5 F4D5F4FD F4D5F50D F51DA310 F521A310 F529A36C F537F543 F553F55B F58BF597 F5A7F5BB "
			+ "F5D3F5DB F5EFF5F7 F60BF613 F627F639 F645F64B F65BF665 F67DF681 F68DF695 ";

	/** Even scripts and their frames per entry at game speed 0, logged in Mesen by an exec hook on $86:C929. */
	private static final String TRACED_EVEN = ""
			+ "872D04 874004 8D0B08 8D1D08 8EBF03 966904 98DD02 999604 9A610C A14808 A15008 A15804 A40C02 A51410 "

			+ "ADE209 ADEA06 B0B208 B7DB09 B95A04 B97104 BF2008 BF3408 C3BE0D C3C606 C5B608 CD0508 CD0D08 CD1504 "

			+ "CF3710 D4D208 D4DA08 D4E204 D6E010 DE0C08 DE1404 DFDA10 E6CA0A E6D206 E6DA08 EB0C10 F09208 F09A07 "

			+ "F0D808 F29E01 F2AE04 F2C004 F47B0E F47F07 F4A108 ";

	private AnimationTimings() {
	}

	/** Frames per entry seen in Mesen at game speed 0 for even scripts. */
	public static Map<Integer, Integer> tracedEven() {
		Map<Integer, Integer> out = new TreeMap<>();
		for (String p : TRACED_EVEN.trim().split(" ")) {
			out.put(Integer.parseInt(p.substring(0, 4), 16), Integer.parseInt(p.substring(4), 16));
		}
		return out;
	}

	/**
	 * Scripts started with an immediate frame count ({@code LDY #script / LDA #frames / JSL or JML $86:C929}), mapped
	 * to the file offsets of those immediates.
	 */
	public static Map<Integer, List<Integer>> directScripts(Rom rom) {
		Map<Integer, List<Integer>> out = new LinkedHashMap<>();
		byte[] d = rom.data();
		for (int i = 6; i + 4 <= d.length; i++) {
			if (isCall(d, i, 0xC929) && (d[i - 6] & 0xFF) == 0xA0 && (d[i - 3] & 0xFF) == 0xA9 && d[i - 1] == 0) {
				out.computeIfAbsent(rom.u16(i - 5), k -> new ArrayList<>()).add(i - 2);
			}
		}
		return out;
	}

	/** Timing headers known for each script (bank $82 addresses), from the code and the trace. */
	public static Map<Integer, List<Integer>> headers(Rom rom) {
		Map<Integer, List<Integer>> out = new TreeMap<>();
		for (String p : TRACED.trim().split(" ")) {
			add(out, Integer.parseInt(p.substring(0, 4), 16), Integer.parseInt(p.substring(4), 16));
		}
		byte[] d = rom.data();
		for (int i = 6; i + 4 <= d.length; i++) {
			if (isCall(d, i, 0xCABD) && (d[i - 6] & 0xFF) == 0xA0 && (d[i - 3] & 0xFF) == 0xA9) {
				add(out, rom.u16(i - 5), rom.u16(i - 2));
			}
		}
		out.values().removeIf(l -> {
			l.removeIf(h -> !validHeader(rom, h));
			return l.isEmpty();
		});
		return out;
	}

	private static void add(Map<Integer, List<Integer>> m, int script, int header) {
		List<Integer> l = m.computeIfAbsent(script, k -> new ArrayList<>());
		if (!l.contains(header)) {
			l.add(header);
		}
	}

	/** JSL/JML $86:target, or JSR/JMP target from inside bank $86. */
	private static boolean isCall(byte[] d, int i, int target) {
		if ((d[i + 1] & 0xFF) != (target & 0xFF) || (d[i + 2] & 0xFF) != target >> 8) {
			return false;
		}
		int op = d[i] & 0xFF;
		return (op == 0x22 || op == 0x5C) && (d[i + 3] & 0xFF) == 0x86 || (op == 0x20 || op == 0x4C) && i / 0x8000 == 6;
	}

	private static boolean validHeader(Rom rom, int header) {
		if (header < 0x8000 || header > 0xFFF0) {
			return false;
		}
		int o = Rom.fileOffset(0x820000 | header);
		for (int s = 0; s < SPEEDS; s++) {
			int v = rom.u8(o + s);
			if (v < SPEEDS || v > 0x80 || (header & 0x7FFF) + v >= 0x8000) {
				return false;
			}
		}
		return true;
	}

	/** Entries in a script (its record addresses; the last has bit 15 clear). */
	public static int scriptLength(Rom rom, int script) {
		int o = Rom.fileOffset(0x820000 | script), n = 0;
		while (n < 64) {
			n++;
			if ((rom.u16(o) & 0x8000) == 0) {
				break;
			}
			o += 2;
		}
		return n;
	}

	/** File offset of the duration of entry {@code entry} at game speed {@code speed} under {@code header}. */
	public static int durationOffset(Rom rom, int header, int speed, int entry) {
		int o = Rom.fileOffset(0x820000 | header);
		return o + rom.u8(o + speed) + entry;
	}

	/**
	 * Every script started with an immediate index into $81:EC77 (through $86:C923, or $85:E5B1 then $86:C929),
	 * mapped to the offsets of those immediates.
	 */
	public static Map<Integer, List<Integer>> fixedScripts(Rom rom) {
		Map<Integer, List<Integer>> out = new LinkedHashMap<>();
		byte[] d = rom.data();
		for (int i = 10; i + 4 <= d.length; i++) {
			if (isCall(d, i, 0xC923) && (d[i - 6] & 0xFF) == 0xA0 && (d[i - 3] & 0xFF) == 0xA9 && d[i - 1] == 0) {
				out.computeIfAbsent(rom.u16(i - 5), k -> new ArrayList<>()).add(i - 2);
			}
			// LDA #index / JSL $85:E5B1 / LDY #script / JSL or JML $86:C929
			if (isCall(d, i, 0xC929) && (d[i - 3] & 0xFF) == 0xA0 && (d[i - 7] & 0xFF) == 0x22 && (d[i - 6] & 0xFF) == 0xB1
					&& (d[i - 5] & 0xFF) == 0xE5 && (d[i - 4] & 0xFF) == 0x85 && (d[i - 10] & 0xFF) == 0xA9 && d[i - 8] == 0) {
				out.computeIfAbsent(rom.u16(i - 2), k -> new ArrayList<>()).add(i - 9);
			}
		}
		return out;
	}

	/** Frames per entry for an index of the $81:EC77 table at a game speed. */
	public static int fixedFrames(Rom rom, int index, int speed) {
		int o = Rom.fileOffset(FIXED_TABLE) + index * 4 + speed;
		return o < rom.length() ? rom.u8(o) : 0;
	}
}
