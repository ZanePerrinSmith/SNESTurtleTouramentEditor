package com.snes.tmnt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/**
 * A LoROM SNES ROM image held in memory.
 * <p>
 * LoROM mapping (SNESdev wiki, "Memory map"): each 32 KiB bank of the file appears at CPU $8000-$FFFF, so
 * file offset = (bank &amp; $7F) * $8000 + (addr - $8000). The internal header sits at file $7FC0.
 * Tournament Fighters (USA) is a 2 MiB FastROM LoROM ("T.M.N.T.5"), running from banks $80-$BF. The editor can
 * grow it to 4 MiB, whose upper half appears at banks $C0-$FF (checked in Mesen).
 */
public final class Rom {

	private static final int HEADER = 0x7FC0;
	private static final int COPIER_HEADER = 512;

	private Path path;
	private final byte[] copierHeader;
	private byte[] data;
	private boolean dirty;

	private Rom(Path path, byte[] copierHeader, byte[] data) {
		this.path = path;
		this.copierHeader = copierHeader;
		this.data = data;
	}

	public static Rom load(Path path) throws IOException {
		byte[] all = Files.readAllBytes(path);
		if (all.length % 0x8000 == COPIER_HEADER) {
			return new Rom(path, Arrays.copyOf(all, COPIER_HEADER), Arrays.copyOfRange(all, COPIER_HEADER, all.length));
		}
		return new Rom(path, new byte[0], all);
	}

	/** A ROM image that is not backed by a file (used by tests). */
	public static Rom of(byte[] data) {
		return new Rom(null, new byte[0], data);
	}

	public byte[] data() {
		return data;
	}

	/** Grows the ROM to {@code size} bytes, filling the new space with {@code fill}. */
	public void resize(int size, byte fill) {
		if (size <= data.length) {
			return;
		}
		byte[] bigger = Arrays.copyOf(data, size);
		Arrays.fill(bigger, data.length, size, fill);
		data = bigger;
		dirty = true;
	}

	public int length() {
		return data.length;
	}

	public Path path() {
		return path;
	}

	public boolean isDirty() {
		return dirty;
	}

	public void markDirty() {
		dirty = true;
	}

	public String internalTitle() {
		if (data.length < HEADER + 21) {
			return "";
		}
		return new String(data, HEADER, 21, StandardCharsets.US_ASCII).trim();
	}

	/** File offset to FastROM LoROM CPU address, e.g. 0x050000 -> "$8A:8000". */
	public static String snesAddress(int fileOffset) {
		return String.format("$%02X:%04X", 0x80 | (fileOffset >> 15), 0x8000 | (fileOffset & 0x7FFF));
	}

	/** The 24-bit CPU address of a file offset (FastROM banks, $80 and up). */
	public static int cpuAddress(int fileOffset) {
		return (0x80 | (fileOffset >> 15)) << 16 | 0x8000 | (fileOffset & 0x7FFF);
	}

	/** LoROM CPU address (24-bit) to file offset. */
	public static int fileOffset(int snesAddress) {
		int bank = (snesAddress >> 16) & 0x7F;
		return bank * 0x8000 + (snesAddress & 0x7FFF);
	}

	public static String hex24(int snesAddress) {
		return String.format("$%02X:%04X", snesAddress >> 16 & 0xFF, snesAddress & 0xFFFF);
	}

	public int u8(int off) {
		return data[off] & 0xFF;
	}

	public int u16(int off) {
		return (data[off] & 0xFF) | (data[off + 1] & 0xFF) << 8;
	}

	public int u24(int off) {
		return u16(off) | (data[off + 2] & 0xFF) << 16;
	}

	public void put8(int off, int v) {
		data[off] = (byte) v;
		dirty = true;
	}

	public void put16(int off, int v) {
		data[off] = (byte) v;
		data[off + 1] = (byte) (v >> 8);
		dirty = true;
	}

	public void put24(int off, int v) {
		put16(off, v);
		data[off + 2] = (byte) (v >> 16);
	}

	public int storedChecksum() {
		return u16(HEADER + 0x1E);
	}

	public int computeChecksum() {
		int sum = 0;
		for (int i = 0; i < data.length; i++) {
			// The complement/checksum pair always contributes $1FE when consistent.
			if (i >= HEADER + 0x1C && i < HEADER + 0x20) {
				continue;
			}
			sum += data[i] & 0xFF;
		}
		return (sum + 0x1FE) & 0xFFFF;
	}

	public boolean checksumValid() {
		return storedChecksum() == computeChecksum();
	}

	public void fixChecksum() {
		int sum = computeChecksum();
		int comp = sum ^ 0xFFFF;
		data[HEADER + 0x1C] = (byte) comp;
		data[HEADER + 0x1D] = (byte) (comp >> 8);
		data[HEADER + 0x1E] = (byte) sum;
		data[HEADER + 0x1F] = (byte) (sum >> 8);
	}

	/**
	 * Writes the ROM, fixing the header checksum. The first time a file is overwritten a ".bak" copy of the original
	 * is kept next to it.
	 */
	public void save(Path target) throws IOException {
		if (data.length >= 0x8000) {
			fixChecksum();
		}
		if (Files.exists(target)) {
			Path backup = target.resolveSibling(target.getFileName() + ".bak");
			if (!Files.exists(backup)) {
				Files.copy(target, backup, StandardCopyOption.COPY_ATTRIBUTES);
			}
		}
		byte[] out = new byte[copierHeader.length + data.length];
		System.arraycopy(copierHeader, 0, out, 0, copierHeader.length);
		System.arraycopy(data, 0, out, copierHeader.length, data.length);
		Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
		Files.write(tmp, out);
		Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		path = target;
		dirty = false;
	}
}
