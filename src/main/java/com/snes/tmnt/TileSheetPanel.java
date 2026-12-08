package com.snes.tmnt;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Supplier;

/**
 * Raw tiles at any ROM offset (uncompressed graphics only; most of the game's graphics are compressed, see the
 * Graphics streams tab). Paint with the left button, pick a colour with the right one.
 */
public final class TileSheetPanel extends JPanel {

	private static final int COLS = 16, ROWS = 32;

	private final Supplier<ByteStore> source;
	private final EditorModel model;
	private final JTextField offsetField = new JTextField("$90:8000", 9);
	private final JComboBox<Integer> bpp = new JComboBox<>(new Integer[]{4, 2});
	private final JComboBox<Object> paletteBox = new JComboBox<>();
	private final JSpinner zoom = new JSpinner(new SpinnerNumberModel(3, 1, 8, 1));
	/** Which CGRAM palette (0-15) of a palette set or stage to draw with. */
	private final JSpinner paletteNumber = new JSpinner(new SpinnerNumberModel(0, 0, 15, 1));
	private final Swatches swatches = new Swatches();
	private Rom romShown;

	/** A stage's colours as the game has them in a fight. */
	record StageColours(int stage) {
		@Override
		public String toString() {
			return "Stage " + stage + " colours";
		}
	}
	private final JLabel info = new JLabel(" ");
	private final Sheet sheet = new Sheet();
	private int offset;
	private int colour = 1;
	private boolean stroking;

	/** A sheet over the ROM. */
	public TileSheetPanel(EditorModel model) {
		this(model, () -> model.graphics() == null ? null : model.graphics().romStore(), true);
	}

	/**
	 * A sheet over any store. {@code addresses}: whether offsets are ROM addresses (else plain offsets into the store).
	 */
	TileSheetPanel(EditorModel model, Supplier<ByteStore> source, boolean addresses) {
		super(new BorderLayout());
		this.model = model;
		this.source = source;
		this.addresses = addresses;
		offset = addresses ? Rom.fileOffset(0x908000) : 0;
		offsetField.setText(addresses ? "$90:8000" : "0");

		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		bar.add(new JLabel(addresses ? "Address " : "Offset "));
		offsetField.setMaximumSize(offsetField.getPreferredSize());
		bar.add(offsetField);
		JButton go = new JButton("Go");
		bar.add(go);
		JButton up = new JButton("Page up"), down = new JButton("Page down"), back = new JButton("-1 byte"), fwd = new JButton("+1 byte");
		bar.add(up);
		bar.add(down);
		bar.add(back);
		bar.add(fwd);
		bar.addSeparator();
		bar.add(new JLabel("Bits per pixel "));
		bpp.setMaximumSize(bpp.getPreferredSize());
		bar.add(bpp);
		bar.add(new JLabel(" Colours "));
		paletteBox.addItem("Greyscale");
		for (Fighter f : Fighter.values()) {
			paletteBox.addItem(f);
		}
		paletteBox.setMaximumSize(new Dimension(230, 30));
		bar.add(paletteBox);
		bar.add(new JLabel(" Palette "));
		paletteNumber.setMaximumSize(new Dimension(50, 30));
		paletteNumber.setToolTipText("CGRAM palette 0-15 of the chosen palette set or stage (backgrounds use 0-7)");
		bar.add(paletteNumber);
		bar.add(new JLabel(" Zoom "));
		zoom.setMaximumSize(new Dimension(60, 30));
		bar.add(zoom);
		add(bar, BorderLayout.NORTH);
		add(new JScrollPane(sheet), BorderLayout.CENTER);
		JPanel south = new JPanel(new BorderLayout());
		south.add(swatches, BorderLayout.NORTH);
		south.add(info, BorderLayout.SOUTH);
		add(south, BorderLayout.SOUTH);

		go.addActionListener(e -> parseOffset());
		offsetField.addActionListener(e -> parseOffset());
		up.addActionListener(e -> move(-page()));
		down.addActionListener(e -> move(page()));
		back.addActionListener(e -> move(-1));
		fwd.addActionListener(e -> move(1));
		bpp.addActionListener(e -> sheet.refresh());
		paletteBox.addActionListener(e -> {
			sheet.repaint();
			swatches.repaint();
		});
		paletteNumber.addChangeListener(e -> {
			sheet.repaint();
			swatches.repaint();
		});
		zoom.addChangeListener(e -> sheet.refresh());
		model.addListener(this::modelChanged);
		modelChanged();
		sheet.refresh();
	}

	private final boolean addresses;

	private int bytesPerTile() {
		return TileCodec.bytesPerTile((Integer) bpp.getSelectedItem());
	}

	private int page() {
		return COLS * ROWS * bytesPerTile();
	}

	private void move(int delta) {
		ByteStore s = source.get();
		if (s == null) {
			return;
		}
		offset = Math.max(0, Math.min(s.bytes().length - 1, offset + delta));
		offsetField.setText(addresses ? Rom.snesAddress(offset) : Integer.toString(offset));
		sheet.repaint();
	}

	private void parseOffset() {
		String t = offsetField.getText().trim().replace("$", "").replace(":", "");
		try {
			int v = Integer.parseInt(t, addresses ? 16 : 10);
			move((addresses && v >= 0x800000 ? Rom.fileOffset(v) : v) - offset);
		} catch (NumberFormatException ex) {
			info.setText("Type an address like $90:8000" + (addresses ? " or a file offset in hex" : ""));
		}
	}

	/** Sets the start offset (for the Graphics streams tab). */
	void showOffset(int off) {
		offset = 0;
		move(off);
	}

	private void modelChanged() {
		Rom rom = model.rom();
		if (rom != romShown) {
			romShown = rom;
			Object keep = paletteBox.getSelectedItem();
			while (paletteBox.getItemCount() > 1 + Fighter.values().length) {
				paletteBox.removeItemAt(paletteBox.getItemCount() - 1);
			}
			if (rom != null) {
				for (int n = 0; n < Stage.COUNT; n++) {
					paletteBox.addItem(new StageColours(n));
				}
				for (PaletteSets.Set set : PaletteSets.all(rom)) {
					paletteBox.addItem(set);
				}
			}
			if (keep instanceof String || keep instanceof Fighter) {
				paletteBox.setSelectedItem(keep);
			}
		}
		sheet.repaint();
		swatches.repaint();
	}

	/** Chooses the colours to draw with: a {@link Fighter}, a stage number's colours, or "Greyscale". */
	void chooseColours(Object what, int palette) {
		if (what instanceof Integer stage) {
			for (int i = 0; i < paletteBox.getItemCount(); i++) {
				if (paletteBox.getItemAt(i) instanceof StageColours sc && sc.stage() == stage) {
					paletteBox.setSelectedIndex(i);
				}
			}
		} else {
			paletteBox.setSelectedItem(what);
		}
		paletteNumber.setValue(palette);
	}

	/** The CGRAM the chosen palette set or stage builds, or null for greyscale and fighters. */
	private PaletteSets.Cgram cgram() {
		Object p = paletteBox.getSelectedItem();
		Rom rom = model.rom();
		if (rom == null) {
			return null;
		}
		if (p instanceof StageColours sc) {
			return PaletteSets.build(rom, Stage.definition(sc.stage()).paletteCommands());
		}
		if (p instanceof PaletteSets.Set set) {
			return PaletteSets.build(rom, set.commands());
		}
		return null;
	}

	private Palette palette() {
		Object p = paletteBox.getSelectedItem();
		if (p instanceof Fighter f && model.rom() != null) {
			return f.palette(model.rom());
		}
		PaletteSets.Cgram c = cgram();
		return c != null ? c.palette((Integer) paletteNumber.getValue()) : Palette.grayscale();
	}

	/** The 16 colours in use; click picks the paint colour, double-click edits a colour of a palette set or stage. */
	private final class Swatches extends JComponent {
		private static final int S = 18;

		Swatches() {
			setPreferredSize(new Dimension(16 * S + 300, S + 2));
			addMouseListener(new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent e) {
					int i = e.getX() / S;
					if (i < 0 || i > 15) {
						return;
					}
					if (e.getClickCount() >= 2) {
						edit(i);
					} else {
						colour = i;
						repaint();
						sheet.repaint();
					}
				}
			});
		}

		private void edit(int i) {
			PaletteSets.Cgram c = cgram();
			Rom rom = model.rom();
			if (c == null || rom == null) {
				javax.swing.JOptionPane.showMessageDialog(this, "Choose a stage or a palette set to edit its colours here "
						+ "(fighter colours are edited on the Fighter sprites tab).");
				return;
			}
			int idx = (Integer) paletteNumber.getValue() * 16 + i;
			int src = c.source(idx);
			if (src < 0) {
				javax.swing.JOptionPane.showMessageDialog(this, "That colour isn't loaded from a palette record by this set.");
				return;
			}
			java.awt.Color now = new java.awt.Color(Palette.bgrToRgb(c.bgr(idx)));
			java.awt.Color col = javax.swing.JColorChooser.showDialog(this, "Colour " + i + " (ROM " + Rom.snesAddress(src) + ")", now);
			if (col == null) {
				return;
			}
			model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), src, 2)));
			rom.put16(src, Palette.rgbToBgr(col.getRGB() & 0xFFFFFF));
			model.fireChanged();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Palette p = palette();
			for (int i = 0; i < 16; i++) {
				g.setColor(p.color(i));
				g.fillRect(i * S, 1, S - 1, S - 1);
			}
			g.setColor(Color.CYAN);
			g.drawRect(colour * S, 1, S - 2, S - 2);
			g.setColor(getForeground());
			g.drawString(cgram() != null ? "Double-click a colour to edit it" : "", 16 * S + 8, S - 4);
		}
	}

	private final class Sheet extends JComponent {
		Sheet() {
			MouseAdapter m = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					edit(e);
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					edit(e);
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					if (stroking) {
						stroking = false;
						model.fireChanged();
					}
				}

				@Override
				public void mouseMoved(MouseEvent e) {
					int[] at = at(e);
					info.setText(at == null ? " " : String.format("Tile at %s, pixel (%d, %d). Left: paint colour %d. Right: pick a colour.",
							addresses ? Rom.snesAddress(at[0]) : "offset " + at[0], at[1] % 8, at[2] % 8, colour));
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		void refresh() {
			int z = (Integer) zoom.getValue();
			setPreferredSize(new Dimension(COLS * 8 * z, ROWS * 8 * z));
			revalidate();
			repaint();
		}

		/** {tile offset, x, y} under the mouse, or null. */
		private int[] at(MouseEvent e) {
			ByteStore s = source.get();
			int z = (Integer) zoom.getValue();
			int x = e.getX() / z, y = e.getY() / z;
			if (s == null || x < 0 || y < 0 || x >= COLS * 8 || y >= ROWS * 8) {
				return null;
			}
			int tile = offset + ((y / 8) * COLS + x / 8) * bytesPerTile();
			return tile + bytesPerTile() <= s.bytes().length ? new int[]{tile, x, y} : null;
		}

		private void edit(MouseEvent e) {
			int[] at = at(e);
			if (at == null) {
				return;
			}
			ByteStore s = source.get();
			int b = (Integer) bpp.getSelectedItem();
			int[] px = new int[64];
			TileCodec.decode(s.bytes(), at[0], b, px);
			int i = (at[2] % 8) * 8 + at[1] % 8;
			if (SwingUtilities.isRightMouseButton(e)) {
				if (colour != px[i]) {
					colour = px[i];
					swatches.repaint();
					repaint();
				}
				return;
			}
			int c = colour & ((1 << b) - 1);
			if (px[i] == c) {
				return;
			}
			if (!stroking) {
				stroking = true;
				model.snapshot(List.of(EditorModel.range(s, offset, Math.min(page(), s.bytes().length - offset))));
			}
			px[i] = c;
			TileCodec.encode(px, b, s.bytes(), at[0]);
			s.touched();
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			g.setColor(new Color(0x303030));
			g.fillRect(0, 0, getWidth(), getHeight());
			ByteStore s = source.get();
			if (s == null) {
				return;
			}
			int z = (Integer) zoom.getValue(), b = (Integer) bpp.getSelectedItem(), bpt = bytesPerTile();
			Palette p = palette();
			// Greyscale 2bpp spreads its 4 values over the whole range; otherwise colours 0-3 of the chosen palette.
			int[] rgb = new int[16];
			for (int i = 0; i < 16; i++) {
				rgb[i] = b == 2 && "Greyscale".equals(paletteBox.getSelectedItem()) ? Palette.grayscale().rgb(Math.min(15, i * 5)) : p.rgb(i);
			}
			byte[] d = s.bytes();
			int[] px = new int[64];
			int w = COLS * 8, h = ROWS * 8;
			int[] out = new int[w * h];
			java.util.Arrays.fill(out, 0x303030);
			// Pixels in the paint colour get a dotted outline (colour 0 is transparent: not outlined).
			int cur = colour & ((1 << b) - 1);
			boolean[] match = cur != 0 ? new boolean[w * h] : null;
			for (int t = 0; t < COLS * ROWS; t++) {
				int o = offset + t * bpt;
				if (o + bpt > d.length) {
					break;
				}
				TileCodec.decode(d, o, b, px);
				int tx = (t % COLS) * 8, ty = (t / COLS) * 8;
				for (int k = 0; k < 64; k++) {
					int i = (ty + k / 8) * w + tx + k % 8;
					out[i] = rgb[px[k]];
					if (match != null) {
						match[i] = px[k] == cur;
					}
				}
			}
			java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
			img.setRGB(0, 0, w, h, out, 0, w);
			g.drawImage(img, 0, 0, w * z, h * z, null);
			if (match != null) {
				ColourOutline.draw(g, 0, 0, COLS * 8, ROWS * 8, z, (x, y) -> match[y * COLS * 8 + x]);
			}
		}
	}
}
