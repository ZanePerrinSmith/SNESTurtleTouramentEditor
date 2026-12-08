package com.snes.tmnt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Shared editor state: the ROM, the decompressed fighter graphics, the frame catalogs, the drawing colour and the undo
 * history.
 * <p>
 * Undo works on byte ranges of a {@link ByteStore}: before an edit, the editor snapshots the ranges it may change;
 * undo puts the old bytes back (and keeps the newer ones for redo).
 */
public final class EditorModel {

	/** Saved bytes of one range. */
	public record Range(ByteStore store, int offset, byte[] bytes) {
	}

	private record UndoEntry(List<Range> ranges) {
	}

	private final List<Runnable> listeners = new ArrayList<>();
	private final Deque<UndoEntry> undo = new ArrayDeque<>();
	private final Deque<UndoEntry> redo = new ArrayDeque<>();
	private final Map<Fighter, FrameCatalog> catalogs = new EnumMap<>(Fighter.class);

	private Rom rom;
	private Graphics graphics;
	private int currentColor = 1;

	public void addListener(Runnable r) {
		listeners.add(r);
	}

	public void fireChanged() {
		listeners.forEach(Runnable::run);
	}

	public Rom rom() {
		return rom;
	}

	public Graphics graphics() {
		return graphics;
	}

	public void setRom(Rom rom) {
		this.rom = rom;
		this.graphics = rom == null ? null : new Graphics(rom);
		catalogs.clear();
		undo.clear();
		redo.clear();
		fireChanged();
	}

	/** The fighter's frames. The first call builds every fighter's catalog (about a second). */
	public FrameCatalog catalog(Fighter f) {
		if (catalogs.isEmpty()) {
			catalogs.putAll(FrameCatalog.buildAll(graphics));
		}
		return catalogs.get(f);
	}

	public boolean isDirty() {
		return rom != null && (rom.isDirty() || graphics.hasUnsavedStreams());
	}

	public int currentColor() {
		return currentColor;
	}

	public void setCurrentColor(int c) {
		currentColor = c & 15;
		fireChanged();
	}

	// --- undo --------------------------------------------------------------------------------------------------

	public static Range range(ByteStore store, int offset, int length) {
		byte[] d = store.bytes();
		return new Range(store, offset, java.util.Arrays.copyOfRange(d, offset, offset + length));
	}

	/** Records the current contents of {@code ranges} as one undo step. */
	public void snapshot(Collection<Range> ranges) {
		undo.push(new UndoEntry(List.copyOf(ranges)));
		redo.clear();
		while (undo.size() > 200) {
			undo.removeLast();
		}
	}

	public boolean canUndo() {
		return !undo.isEmpty();
	}

	public boolean canRedo() {
		return !redo.isEmpty();
	}

	public void undo() {
		if (!undo.isEmpty()) {
			redo.push(swap(undo.pop()));
			fireChanged();
		}
	}

	public void redo() {
		if (!redo.isEmpty()) {
			undo.push(swap(redo.pop()));
			fireChanged();
		}
	}

	private static UndoEntry swap(UndoEntry e) {
		List<Range> now = new ArrayList<>();
		for (Range r : e.ranges()) {
			now.add(range(r.store(), r.offset(), r.bytes().length));
			System.arraycopy(r.bytes(), 0, r.store().bytes(), r.offset(), r.bytes().length);
			r.store().touched();
		}
		return new UndoEntry(now);
	}
}
