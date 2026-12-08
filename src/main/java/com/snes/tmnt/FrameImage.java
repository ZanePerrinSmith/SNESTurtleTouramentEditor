package com.snes.tmnt;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A frame assembled the way the game draws it, plus, for every pixel, which stored tile pixel it comes from so edits
 * can be written back (into a decompressed stream or into the ROM).
 * <p>
 * Pixel values: -1 = no piece here, otherwise the colour index. When pieces overlap, the topmost piece with a visible
 * pixel wins; if all are transparent there, the topmost piece owns the pixel.
 */
public final class FrameImage {

	public static final int EMPTY = -1;

	public final FrameCatalog.Frame frame;
	public final int originX, originY, width, height;
	public final int[] color;
	public final int[] palette;
	public final int[] pieceIndex;
	public final ByteStore[] srcStore;
	public final int[] srcOffset;
	public final int[] srcPixel;
	/** True where the tile was uploaded by an earlier frame of the animation, not by this one. */
	public final boolean[] carried;

	private FrameImage(FrameCatalog.Frame frame, int originX, int originY, int width, int height) {
		this.frame = frame;
		this.originX = originX;
		this.originY = originY;
		this.width = width;
		this.height = height;
		int n = width * height;
		color = new int[n];
		palette = new int[n];
		pieceIndex = new int[n];
		srcStore = new ByteStore[n];
		srcOffset = new int[n];
		srcPixel = new int[n];
		carried = new boolean[n];
		Arrays.fill(color, EMPTY);
		Arrays.fill(pieceIndex, -1);
		Arrays.fill(srcOffset, -1);
	}

	/** Where each of the frame's tiles is stored, and whether it is carried over from an earlier frame. */
	public record TileSource(Graphics.Loc loc, boolean carried) {
	}

	public static Map<Integer, TileSource> tileSources(Graphics g, Fighter f, FrameCatalog.Frame frame) {
		Map<Integer, TileSource> out = new HashMap<>();
		frame.carried().forEach((t, c) -> {
			Graphics.Chunk ch = g.chunk(f, c.upload().pointer(), c.upload().bank());
			if (ch != null) {
				int k = t - c.upload().tile();
				out.put(t, new TileSource(new Graphics.Loc(ch.tiles().store(), ch.tiles().offset() + k * 32), true));
			}
		});
		for (FrameRecord.Upload u : frame.record().uploads()) {
			Graphics.Chunk ch = g.chunk(f, u.pointer(), u.bank());
			if (ch == null) {
				continue;
			}
			for (int k = 0; k < ch.size() / 32; k++) {
				out.put(u.tile() + k, new TileSource(new Graphics.Loc(ch.tiles().store(), ch.tiles().offset() + k * 32), false));
			}
		}
		return out;
	}

	public static FrameImage compose(Graphics g, Fighter f, FrameCatalog.Frame frame) {
		int minX = 0, minY = 0, maxX = 1, maxY = 1;
		for (Layout.Piece p : frame.layout().pieces()) {
			minX = Math.min(minX, p.x());
			minY = Math.min(minY, p.y());
			maxX = Math.max(maxX, p.x() + p.size());
			maxY = Math.max(maxY, p.y() + p.size());
		}
		FrameImage img = new FrameImage(frame, -minX, -minY, maxX - minX, maxY - minY);
		Map<Integer, TileSource> src = tileSources(g, f, frame);
		boolean[] decided = new boolean[img.width * img.height];
		Map<TileSource, int[]> decoded = new HashMap<>();
		for (int k = 0; k < frame.layout().pieces().size(); k++) {
			Layout.Piece p = frame.layout().pieces().get(k);
			int s = p.size();
			for (int py = 0; py < s; py++) {
				for (int px = 0; px < s; px++) {
					int sx = p.hFlip() ? s - 1 - px : px;
					int sy = p.vFlip() ? s - 1 - py : py;
					int i = (p.y() + py + img.originY) * img.width + (p.x() + px + img.originX);
					if (decided[i]) {
						continue;
					}
					TileSource ts = src.get(p.tileAt(sx / 8, sy / 8));
					int pix = (sy & 7) * 8 + (sx & 7);
					int v = ts == null ? 0 : decoded.computeIfAbsent(ts, t -> {
						int[] px64 = new int[64];
						TileCodec.decode(t.loc().store().bytes(), t.loc().offset(), 4, px64);
						return px64;
					})[pix];
					if (v != 0) {
						img.set(i, v, p.palette(), k, ts, pix);
						decided[i] = true;
					} else if (img.pieceIndex[i] < 0) {
						img.set(i, 0, p.palette(), k, ts, pix);
					}
				}
			}
		}
		return img;
	}

	private void set(int i, int c, int pal, int piece, TileSource ts, int pix) {
		color[i] = c;
		palette[i] = pal;
		pieceIndex[i] = piece;
		srcStore[i] = ts == null ? null : ts.loc().store();
		srcOffset[i] = ts == null ? -1 : ts.loc().offset();
		srcPixel[i] = pix;
		carried[i] = ts != null && ts.carried();
	}

	public boolean editable(int x, int y) {
		return x >= 0 && y >= 0 && x < width && y < height && srcOffset[y * width + x] >= 0;
	}

	/** Writes colour {@code v} into the stored tile pixel behind (x,y). */
	public void write(int x, int y, int v) {
		int i = y * width + x;
		if (srcOffset[i] < 0) {
			return;
		}
		byte[] d = srcStore[i].bytes();
		int[] px = new int[64];
		TileCodec.decode(d, srcOffset[i], 4, px);
		px[srcPixel[i]] = v & 15;
		TileCodec.encode(px, 4, d, srcOffset[i]);
		srcStore[i].touched();
		color[i] = v & 15;
	}

	/** Every tile this frame draws from, for undo snapshots. */
	public Set<Graphics.Loc> tiles() {
		Set<Graphics.Loc> out = new LinkedHashSet<>();
		for (int i = 0; i < srcOffset.length; i++) {
			if (srcOffset[i] >= 0) {
				out.add(new Graphics.Loc(srcStore[i], srcOffset[i]));
			}
		}
		return out;
	}

	/** The stores this frame's pixels come from. */
	public Set<ByteStore> stores() {
		Set<ByteStore> out = new LinkedHashSet<>();
		for (ByteStore s : srcStore) {
			if (s != null) {
				out.add(s);
			}
		}
		return out;
	}

	public boolean hasCarried() {
		for (boolean c : carried) {
			if (c) {
				return true;
			}
		}
		return false;
	}
}
