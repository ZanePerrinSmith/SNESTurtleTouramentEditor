package com.snes.tmnt;

import java.awt.Color;

/**
 * 16 SNES colours. Each colour is a 15-bit little-endian word, 0BBBBBGG GGGRRRRR
 * (SNESdev wiki, "Palettes"). Index 0 is transparent for sprites.
 */
public final class Palette {

	private final int[] bgr = new int[16];

	public static Palette grayscale() {
		Palette p = new Palette();
		for (int i = 0; i < 16; i++) {
			int v = i * 31 / 15;
			p.bgr[i] = v | v << 5 | v << 10;
		}
		return p;
	}

	public int bgr(int i) {
		return bgr[i];
	}

	public void setBgr(int i, int value) {
		bgr[i] = value & 0x7FFF;
	}

	public int rgb(int i) {
		return bgrToRgb(bgr[i]);
	}

	public Color color(int i) {
		return new Color(rgb(i));
	}

	public static int bgrToRgb(int c) {
		int r = c & 31, g = (c >> 5) & 31, b = (c >> 10) & 31;
		return (r << 3 | r >> 2) << 16 | (g << 3 | g >> 2) << 8 | (b << 3 | b >> 2);
	}

	public static int rgbToBgr(int rgb) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return (r >> 3) | (g >> 3) << 5 | (b >> 3) << 10;
	}
}
