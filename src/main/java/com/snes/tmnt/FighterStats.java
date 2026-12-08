package com.snes.tmnt;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fighter stats: walking speeds and attack boxes (damage). All of it lives in bank $81 and was found by tracing the
 * game in Mesen; see the README ("How fighter stats are stored").
 * <p>
 * <b>Walking speed</b> is an 8.8 fixed-point number of pixels per frame, loaded into the object's x velocity
 * ($1A/$1C) by $86:C8E4/$86:C8F1. Every fighter has a forward and a backward table of four words, one per game speed
 * setting (RAM $194A, 0-3). Some families store backward speeds negative, some positive (the code negates by
 * direction), so edits keep the stored sign.
 * <p>
 * <b>Attack boxes</b> are 10-byte records copied into a new hit-box object by $85:E54F when an attack becomes active:
 * <pre>
 *  0 half width  ($16)    5 index into $81:EC77 by game speed ($34), $FF = none
 *  1 half height ($18)    6 damage ($30); $31 = damage/2, the least a lingering box decays to
 *  2 x offset, signed ($38), forward  7 copied to the victim's $32
 *  3 y offset ($3A), up    8 ($2F)
 *  4 ($2E)                9 ($33)
 * </pre>
 * Damage is subtracted from the victim's health ($64 of the object, 96 at the start of a round) by $85:E7FE, halved
 * when the victim is below 24. The records are referenced from each fighter family's move code, so the lists here are
 * the records each fighter was seen using in Mesen, from the first to the last of its block (gaps filled).
 */
public final class FighterStats {

	public static final int SPEED_SETTINGS = 4;
	public static final int RECORD_SIZE = 10;

	/** Forward and backward speed tables (CPU addresses, bank $81) and record ranges, by fighter. */
	private record Info(int forward, int backward, int[][] ranges) {
	}

	private static final int TURTLE_COMMON_START = 0x81BD4E, TURTLE_COMMON_END = 0x81BE52;

	private static final Map<Fighter, Info> INFO = new EnumMap<>(Fighter.class);

	static {
		int[] common = {TURTLE_COMMON_START, TURTLE_COMMON_END};
		INFO.put(Fighter.LEONARDO, new Info(0x81C095, 0x81C075, new int[][]{common}));
		INFO.put(Fighter.MICHELANGELO, new Info(0x81C09D, 0x81C07D, new int[][]{common, {0x81DD25, 0x81DD7F}}));
		INFO.put(Fighter.DONATELLO, new Info(0x81C0A5, 0x81C085, new int[][]{common, {0x81DD6B, 0x81DD6B}, {0x81DE3D, 0x81DEDD}}));
		INFO.put(Fighter.RAPHAEL, new Info(0x81C0AD, 0x81C08D, new int[][]{common, {0x81DB55, 0x81DB9B}}));
		INFO.put(Fighter.WAR, new Info(0x81B958, 0x81B950, new int[][]{{0x81DFB5, 0x81E055}}));
		INFO.put(Fighter.ASKA, new Info(0x81E662, 0x81E66A, new int[][]{{0x81F193, 0x81F251}}));
		INFO.put(Fighter.WINGNUT, new Info(0x81B7E0, 0x81B7D0, new int[][]{{0x81B6D6, 0x81B7BC}}));
		INFO.put(Fighter.ARMAGGON, new Info(0x81E447, 0x81E44F, new int[][]{{0x81F0AD, 0x81F143}}));
		INFO.put(Fighter.CHROME_DOME, new Info(0x81C784, 0x81C774, new int[][]{{0x81C644, 0x81C75C}}));
		INFO.put(Fighter.SHREDDER, new Info(0x81ED33, 0x81ED3B, new int[][]{{0x81EFD1, 0x81F0A3}}));
		INFO.put(Fighter.RAT_KING, new Info(0x81EAEF, 0x81EAF7, new int[][]{{0x81F25B, 0x81F305}}));
		INFO.put(Fighter.KARAI, new Info(0x81BAB1, 0x81BAA1, new int[][]{{0x81BB91, 0x81BC9F}}));
	}

	/**
	 * Records not seen in use while tracing, though they sit inside a block (a fighter may still use them in moves the
	 * test didn't reach).
	 */
	private static final Set<Integer> UNSEEN = Set.of(
			0x81B73A, 0x81B744, 0x81B758, 0x81B76C, 0x81B780, 0x81B78A, 0x81B7B2, 0x81BBB9,
			0x81BC27, 0x81BC31, 0x81BC3B, 0x81BC45, 0x81BC4F, 0x81BC59, 0x81BC63, 0x81BC6D,
			0x81BC77, 0x81BC81, 0x81BDA8, 0x81BDB2, 0x81BDDA, 0x81BE16, 0x81BE2A, 0x81BE34,
			0x81C68A, 0x81C6BC, 0x81C6DA, 0x81C6F8, 0x81C702, 0x81DB69, 0x81DB73, 0x81DB91,
			0x81DD4D, 0x81DD57, 0x81DD61, 0x81DE65, 0x81DE6F, 0x81DE8D, 0x81DEA1, 0x81DEAB,
			0x81DEB5, 0x81DEBF, 0x81EFEF, 0x81F03F, 0x81F049, 0x81F067, 0x81F071, 0x81F07B,
			0x81F085, 0x81F08F, 0x81F0D5, 0x81F0E9, 0x81F0FD, 0x81F111, 0x81F125, 0x81F12F,
			0x81F21F, 0x81F23D, 0x81F2B5, 0x81F2C9, 0x81F2D3, 0x81F2F1);

	/**
	 * The frame each fighter was showing while each of its attack boxes was out, traced in Mesen (the most-seen frame
	 * per record; bank $82 frame record addresses). Used to draw the box over the right pose.
	 */
	private static final Map<Fighter, String> FRAMES = new EnumMap<>(Fighter.class);

	static {
		FRAMES.put(Fighter.LEONARDO, "BD4E:9BA1 BD58:9BAF BD62:9BC1 BD6C:9BF3 BD94:9C92 BD9E:9C84 BDBC:9C15 BDC6:9C2E "
				+ " BDE4:9CF8 BDF8:9CEA BE02:9D54 BE0C:9D1A BE20:9DBC BE3E:9F98 BE48:9FA2");
		FRAMES.put(Fighter.MICHELANGELO, "BD62:D05F BD6C:D08D BD76:D08D BD94:D11B DD25:D1A3 DD2F:D1E3 DD39:D16D DD43:D17B "
				+ " DD6B:D0C5 DD75:D287 DD7F:D2B9");
		FRAMES.put(Fighter.DONATELLO, "BD62:D8DF BD6C:D911 BD76:D911 BD94:D9A7 BD9E:D999 BDD0:D93F BDE4:D9F5 DD6B:D951 "
				+ " DE3D:D9D5 DE47:D9E3 DE51:DA4B DE5B:DA1F DE79:DA85 DE83:DAB7 DE97:DC87");
		FRAMES.put(Fighter.RAPHAEL, "BD4E:C820 BD58:C82E BD62:C840 BD80:C892 BD8A:C8A0 BD9E:C920 BDC6:C8CA BDD0:C8CA "
				+ " DB55:C98A DB5F:C954 DB7D:CA38 DB87:CA08 DB9B:CAAC");
		FRAMES.put(Fighter.WAR, "DFB5:E3D3 DFBF:E3A7 DFC9:E13D DFD3:E12F DFDD:E227 DFE7:E227 DFF1:E0E1 DFFB:E0E6 "
				+ " E005:E1A9 E00F:E2E3 E019:E2FB E023:E166 E02D:E2ED E037:E1D3 E041:E1D3 E04B:E1B7 "
				+ " E055:E171");
		FRAMES.put(Fighter.ASKA, "F193:ECE7 F19D:ED0B F1A7:EC8B F1B1:EF4B F1BB:EF7D F1C5:ECC9 F1CF:ECEC F1D9:EC56 "
				+ " F1ED:ED57 F1F7:EE7D F201:EE35 F20B:ED61 F215:EE2B F233:EC8B F251:EC56");
		FRAMES.put(Fighter.WINGNUT, "B6D6:8214 B6E0:8214 B6EA:81EE B6F4:81FC B6FE:81D2 B712:858E B71C:8362 B726:82CC "
				+ " B730:82E8 B74E:825C B762:8406 B76C:83F8 B776:8406 B794:8442 B79E:81D7");
		FRAMES.put(Fighter.ARMAGGON, "F0AD:C1B6 F0B7:C099 F0C1:C14C F0CB:C12A F0DF:C0CE F0F3:C1F6 F107:C18A F11B:C264 "
				+ " F139:C1E4 F143:C29A");
		FRAMES.put(Fighter.CHROME_DOME, "C644:B2B0 C64E:B2D1 C658:B2C6 C66C:B31A C676:B380 C680:B35E C694:B3F8 C69E:B3E5 "
				+ " C6A8:B422 C6B2:B444 C6C6:B4A2 C6D0:B4D4 C6E4:B52C C6EE:B510 C70C:B2BB C716:B34D "
				+ " C720:B3DA C72A:B433 C734:B497 C73E:B502 C75C:B36F");
		FRAMES.put(Fighter.SHREDDER, "EFE5:ACF8 F003:AC80 F00D:AC6E F017:AC8E F021:AD0D F02B:AC03 F035:ACD8 F053:AC46 "
				+ " F099:ACF8 F0A3:AD08");
		FRAMES.put(Fighter.RAT_KING, "F25B:F8FD F265:F913 F26F:F87D F279:F947 F283:F959 F28D:FA2D F297:FA63 F2A1:FA7D "
				+ " F2AB:F88D F2BF:FA13 F2E7:F88D F2FB:F895 F305:F987");
		FRAMES.put(Fighter.KARAI, "BB91:8F70 BB9B:90ED BBA5:8FA0 BBAF:90B3 BBC3:9139 BBCD:92C1 BBD7:928D BBE1:928D "
				+ " BBEB:91A1 BBF5:9105 BBFF:9105 BC09:922D BC13:91F9 BC8B:9515 BC9F:9543");
	}

	private static final Map<Fighter, Map<Integer, Integer>> PARSED_FRAMES = new EnumMap<>(Fighter.class);

	/** The frame (16-bit address in bank $82) shown while the record's box was out, or -1 if it wasn't traced. */
	public static int tracedFrame(Fighter f, int address) {
		return PARSED_FRAMES.computeIfAbsent(f, k -> HurtBoxes.parsePairs(FRAMES.get(k))).getOrDefault(address & 0xFFFF, -1);
	}

	private FighterStats() {
	}

	/** File offset of walking speed {@code setting} (0-3), forward or backward. */
	public static int speedOffset(Fighter f, boolean forward, int setting) {
		Info i = INFO.get(f);
		return Rom.fileOffset(forward ? i.forward() : i.backward()) + setting * 2;
	}

	/** Walking speed in pixels per frame (always positive). */
	public static double speed(Rom rom, Fighter f, boolean forward, int setting) {
		return Math.abs((short) rom.u16(speedOffset(f, forward, setting))) / 256.0;
	}

	/** Stores a walking speed, keeping the sign the table already uses. */
	public static void setSpeed(Rom rom, Fighter f, boolean forward, int setting, double pixelsPerFrame) {
		int off = speedOffset(f, forward, setting);
		boolean negative = (short) rom.u16(off) < 0;
		int v = (int) Math.round(Math.max(0, Math.min(127, pixelsPerFrame)) * 256);
		rom.put16(off, negative ? -v & 0xFFFF : v);
	}

	/** One attack box record. */
	public record Attack(int address, boolean seen, Set<Fighter> users) {
		public int fileOffset() {
			return Rom.fileOffset(address);
		}

		public String label() {
			return Rom.hex24(address);
		}
	}

	/** The fighter's attack records, in ROM order. */
	public static List<Attack> attacks(Fighter f) {
		List<Attack> out = new ArrayList<>();
		for (int[] r : INFO.get(f).ranges()) {
			for (int a = r[0]; a <= r[1]; a += RECORD_SIZE) {
				out.add(new Attack(a, !UNSEEN.contains(a), users(a)));
			}
		}
		return out;
	}

	private static Set<Fighter> users(int address) {
		Set<Fighter> out = EnumSet.noneOf(Fighter.class);
		INFO.forEach((f, i) -> {
			for (int[] r : i.ranges()) {
				if (address >= r[0] && address <= r[1] && (address - r[0]) % RECORD_SIZE == 0) {
					out.add(f);
				}
			}
		});
		return out;
	}
}
