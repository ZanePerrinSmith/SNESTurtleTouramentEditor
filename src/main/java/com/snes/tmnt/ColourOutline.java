package com.snes.tmnt;

import java.awt.Color;
import java.awt.Graphics;

/**
 * Draws a dotted black-and-white line round the pixels of a zoomed image that use the selected colour, along every
 * edge where a matching pixel meets a non-matching one. The dots follow screen coordinates, so the edges of
 * neighbouring pixels join into one even line.
 */
final class ColourOutline {

	/** Whether the image pixel at (x, y) uses the selected colour. */
	interface Match {
		boolean at(int x, int y);
	}

	private static final int DOT = 2;

	private ColourOutline() {
	}

	/**
	 * @param ox screen position of image pixel (0, 0)
	 * @param w  image width in pixels
	 * @param h  image height in pixels
	 * @param z  zoom: screen pixels per image pixel
	 */
	static void draw(Graphics g, int ox, int oy, int w, int h, int z, Match m) {
		Color keep = g.getColor();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (!m.at(x, y)) {
					continue;
				}
				int sx = ox + x * z, sy = oy + y * z, e = z - 1;
				if (y == 0 || !m.at(x, y - 1)) {
					horizontal(g, sx, sy, z);
				}
				if (y == h - 1 || !m.at(x, y + 1)) {
					horizontal(g, sx, sy + e, z);
				}
				if (x == 0 || !m.at(x - 1, y)) {
					vertical(g, sx, sy, z);
				}
				if (x == w - 1 || !m.at(x + 1, y)) {
					vertical(g, sx + e, sy, z);
				}
			}
		}
		g.setColor(keep);
	}

	private static void horizontal(Graphics g, int x, int y, int len) {
		g.setColor(Color.BLACK);
		g.fillRect(x, y, len, 1);
		g.setColor(Color.WHITE);
		for (int i = x; i < x + len; i++) {
			if (white(i + y)) {
				g.fillRect(i, y, 1, 1);
			}
		}
	}

	private static void vertical(Graphics g, int x, int y, int len) {
		g.setColor(Color.BLACK);
		g.fillRect(x, y, 1, len);
		g.setColor(Color.WHITE);
		for (int i = y; i < y + len; i++) {
			if (white(x + i)) {
				g.fillRect(x, i, 1, 1);
			}
		}
	}

	private static boolean white(int d) {
		return Math.floorDiv(d, DOT) % 2 == 0;
	}
}
