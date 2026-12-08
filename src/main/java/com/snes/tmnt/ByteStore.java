package com.snes.tmnt;

/**
 * Somewhere tile bytes live: the ROM itself (uncompressed tiles) or the decompressed contents of a compressed stream.
 * Edits go to {@link #bytes()}; {@link #touched()} records that the store must be written back.
 */
public interface ByteStore {

	byte[] bytes();

	void touched();

	/** Short description for the info line, e.g. "stream $92:8000" or "ROM". */
	String describe();
}
