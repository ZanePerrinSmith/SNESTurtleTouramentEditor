package com.snes.tmnt;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws a stage as the game would: mode 1, BG2 behind BG1, then the high-priority tiles of BG2 and BG1 on top
 * (tilemap word bit 13). Colour 0 of each tile is transparent; the backdrop is CGRAM colour 0.
 */
public final class StageImage {

	private StageImage() {
	}

	public static BufferedImage render(Stage stage, boolean showBg1, boolean showBg2) {
		int w = 0;
		for (Stage.Layer l : stage.layers()) {
			w = Math.max(w, l.widthTiles());
		}
		w = Math.max(w, 32);
		BufferedImage img = new BufferedImage(w * 8, 256, BufferedImage.TYPE_INT_RGB);
		int[] rgb = new int[256];
		for (int i = 0; i < 256; i++) {
			rgb[i] = Palette.bgrToRgb(stage.cgram().bgr(i));
		}
		int[] out = new int[w * 8 * 256];
		java.util.Arrays.fill(out, rgb[0]);
		Map<Integer, int[]> tiles = new HashMap<>();
		Stage.Layer bg1 = stage.layers().get(0), bg2 = stage.layers().get(1);
		for (int pri = 0; pri < 2; pri++) {
			if (showBg2) {
				draw(stage, bg2, pri, out, w * 8, rgb, tiles);
			}
			if (showBg1) {
				draw(stage, bg1, pri, out, w * 8, rgb, tiles);
			}
		}
		img.setRGB(0, 0, w * 8, 256, out, 0, w * 8);
		return img;
	}

	private static void draw(Stage stage, Stage.Layer l, int pri, int[] out, int stride, int[] rgb, Map<Integer, int[]> cache) {
		for (int cy = 0; cy < 32; cy++) {
			for (int cx = 0; cx < l.widthTiles(); cx++) {
				int e = l.entry(cx, cy);
				if ((e >> 13 & 1) != pri) {
					continue;
				}
				int[] px = cache.computeIfAbsent(e & 0x3FF, t -> {
					int[] p = new int[64];
					stage.tile(t, p);
					return p;
				});
				int pal = (e >> 10 & 7) * 16;
				boolean hf = (e & 0x4000) != 0, vf = (e & 0x8000) != 0;
				for (int y = 0; y < 8; y++) {
					int row = (cy * 8 + y) * stride + cx * 8;
					int sy = vf ? 7 - y : y;
					for (int x = 0; x < 8; x++) {
						int v = px[sy * 8 + (hf ? 7 - x : x)];
						if (v != 0) {
							out[row + x] = rgb[pal + v];
						}
					}
				}
			}
		}
	}

	/** One tile in palette {@code pal} (0-7), for pickers; colour 0 drawn as the backdrop. */
	public static void drawTile(Stage stage, int t, int pal, int[] out, int stride, int x0, int y0) {
		int[] px = new int[64];
		stage.tile(t, px);
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				int v = px[y * 8 + x];
				out[(y0 + y) * stride + x0 + x] = Palette.bgrToRgb(stage.cgram().bgr(v == 0 ? 0 : pal * 16 + v));
			}
		}
	}
}
