package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The fight stages: draws each stage from the ROM as the game builds it and edits its layout (which tile or block goes
 * where), its tiles' pixels and its colours. See {@link Stage} for how stages are stored.
 */
public final class StagePanel extends JPanel {

	private enum Mode {
		TILES("Tiles"), BLOCKS("Blocks"), PIXELS("Pixels");
		final String label;

		Mode(String label) {
			this.label = label;
		}
	}

	private final EditorModel model;
	private final JComboBox<String> stageBox = new JComboBox<>();
	private final JComboBox<String> layerBox = new JComboBox<>(new String[]{"BG1 (front)", "BG2 (back)"});
	private final JCheckBox showBg1 = new JCheckBox("Show BG1", true);
	private final JCheckBox showBg2 = new JCheckBox("Show BG2", true);
	private final JCheckBox grid = new JCheckBox("Grid", false);
	private final JSpinner zoom = new JSpinner(new SpinnerNumberModel(2, 1, 4, 1));
	private final Map<Mode, JToggleButton> modeButtons = new LinkedHashMap<>();
	private Mode mode = Mode.TILES;

	private final JSpinner tileSpin = new JSpinner(new SpinnerNumberModel(0, 0, 1023, 1));
	private final JSpinner palSpin = new JSpinner(new SpinnerNumberModel(0, 0, 7, 1));
	private final JCheckBox hFlip = new JCheckBox("Flip H");
	private final JCheckBox vFlip = new JCheckBox("Flip V");
	private final JCheckBox priority = new JCheckBox("In front of sprites");
	private final JSpinner blockSpin = new JSpinner(new SpinnerNumberModel(0, 0, 255, 1));
	private final JLabel brushLabel = new JLabel(" ");
	private final JLabel info = new JLabel(" ");
	private final JLabel layerInfo = new JLabel(" ");
	private final Canvas canvas = new Canvas();
	private final TilePicker picker = new TilePicker();
	private final Swatches swatches = new Swatches();

	private Graphics graphicsShown;
	private final Map<Integer, Stage> stages = new java.util.HashMap<>();
	private BufferedImage image;
	private int colour = 1;
	/** Bytes of each stream before the current stroke, taken the first time the stroke touches it. */
	private final Map<ByteStore, EditorModel.Range> stroke = new LinkedHashMap<>();
	private boolean refreshing;

	public StagePanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;

		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		bar.add(new JLabel("Stage "));
		stageBox.setMaximumSize(new Dimension(260, 30));
		bar.add(stageBox);
		bar.addSeparator();
		bar.add(new JLabel("Edit "));
		layerBox.setMaximumSize(new Dimension(120, 30));
		bar.add(layerBox);
		bar.addSeparator();
		ButtonGroup g = new ButtonGroup();
		for (Mode m : Mode.values()) {
			JToggleButton b = new JToggleButton(m.label, m == mode);
			b.addActionListener(e -> {
				mode = m;
				updateInfo();
			});
			g.add(b);
			bar.add(b);
			modeButtons.put(m, b);
		}
		bar.addSeparator();
		bar.add(showBg1);
		bar.add(showBg2);
		bar.add(grid);
		bar.add(new JLabel(" Zoom "));
		zoom.setMaximumSize(new Dimension(50, 30));
		bar.add(zoom);
		add(bar, BorderLayout.NORTH);

		JPanel side = new JPanel();
		side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
		JPanel brush = new JPanel(new FlowLayout(FlowLayout.LEFT));
		brush.setBorder(BorderFactory.createTitledBorder("Brush (Tiles mode)"));
		brush.add(new JLabel("Tile"));
		brush.add(tileSpin);
		brush.add(new JLabel("Palette"));
		brush.add(palSpin);
		brush.add(hFlip);
		brush.add(vFlip);
		brush.add(priority);
		brush.add(brushLabel);
		brush.setPreferredSize(new Dimension(300, 120));
		brush.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
		side.add(brush);
		JPanel blk = new JPanel(new FlowLayout(FlowLayout.LEFT));
		blk.setBorder(BorderFactory.createTitledBorder("Block (Blocks mode)"));
		blk.add(new JLabel("Block"));
		blk.add(blockSpin);
		blk.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
		side.add(blk);
		JPanel tilesBox = new JPanel(new BorderLayout());
		tilesBox.setBorder(BorderFactory.createTitledBorder("Background tiles (click to pick, in the brush palette)"));
		tilesBox.add(new JScrollPane(picker), BorderLayout.CENTER);
		side.add(tilesBox);
		JPanel palBox = new JPanel(new BorderLayout());
		palBox.setBorder(BorderFactory.createTitledBorder("Colours (click: palette and paint colour; double-click: edit)"));
		palBox.add(swatches, BorderLayout.CENTER);
		palBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8 * 18 + 30));
		side.add(palBox);
		side.add(layerInfo);

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(canvas), side);
		split.setResizeWeight(1);
		split.setDividerLocation(860);
		add(split, BorderLayout.CENTER);
		add(info, BorderLayout.SOUTH);

		stageBox.addActionListener(e -> {
			if (!refreshing) {
				rerender();
			}
		});
		layerBox.addActionListener(e -> updateInfo());
		showBg1.addActionListener(e -> rerender());
		showBg2.addActionListener(e -> rerender());
		grid.addActionListener(e -> canvas.repaint());
		zoom.addChangeListener(e -> canvas.resize());
		javax.swing.event.ChangeListener brushChanged = e -> {
			brushLabel.setText(String.format("word $%04X", brushWord()));
			picker.repaint();
		};
		tileSpin.addChangeListener(brushChanged);
		palSpin.addChangeListener(brushChanged);
		hFlip.addActionListener(e -> brushChanged.stateChanged(null));
		vFlip.addActionListener(e -> brushChanged.stateChanged(null));
		priority.addActionListener(e -> brushChanged.stateChanged(null));
		model.addListener(this::refresh);
		refresh();
	}

	private int brushWord() {
		return (Integer) tileSpin.getValue() | (Integer) palSpin.getValue() << 10 | (priority.isSelected() ? 0x2000 : 0)
				| (hFlip.isSelected() ? 0x4000 : 0) | (vFlip.isSelected() ? 0x8000 : 0);
	}

	private void setBrush(int w) {
		tileSpin.setValue(w & 0x3FF);
		palSpin.setValue(w >> 10 & 7);
		priority.setSelected((w & 0x2000) != 0);
		hFlip.setSelected((w & 0x4000) != 0);
		vFlip.setSelected((w & 0x8000) != 0);
		brushLabel.setText(String.format("word $%04X", w));
	}

	private Stage stage() {
		Graphics g = model.graphics();
		int n = stageBox.getSelectedIndex();
		if (g == null || n < 0) {
			return null;
		}
		return stages.computeIfAbsent(n, k -> new Stage(g, Stage.definition(k)));
	}

	private Stage.Layer editLayer() {
		Stage s = stage();
		return s == null ? null : s.layers().get(layerBox.getSelectedIndex());
	}

	private void refresh() {
		Graphics g = model.graphics();
		if (g != graphicsShown) {
			graphicsShown = g;
			stages.clear();
			refreshing = true;
			stageBox.removeAllItems();
			if (g != null) {
				for (int n = 0; n < Stage.COUNT; n++) {
					List<String> homes = new ArrayList<>();
					for (Fighter f : Stage.homeOf(g.rom(), n)) {
						homes.add(f.label());
					}
					stageBox.addItem("Stage " + n + (homes.isEmpty() ? "" : " (" + String.join(", ", homes) + "'s home)"));
				}
			}
			refreshing = false;
		}
		for (Stage s : stages.values()) {
			s.cgram().refresh(g.rom());
		}
		rerender();
	}

	private void rerender() {
		Stage s = stage();
		image = s == null ? null : StageImage.render(s, showBg1.isSelected(), showBg2.isSelected());
		canvas.resize();
		picker.resize();
		swatches.repaint();
		updateInfo();
	}

	private void updateInfo() {
		Stage s = stage();
		if (s == null) {
			layerInfo.setText(" ");
			return;
		}
		StringBuilder sb = new StringBuilder("<html>");
		for (Stage.Layer l : s.layers()) {
			sb.append("<b>BG").append(l.bg()).append("</b>: ");
			if (l.usesBlocks()) {
				sb.append("blocks, screens ").append(java.util.Arrays.toString(l.screens()));
				if (l.screenListLength() > l.screens().length) {
					sb.append(" (the game's list of ").append(l.screenListLength()).append(" repeats these)");
				}
			} else {
				sb.append("tilemap at video memory word $").append(String.format("%04X", l == s.layers().get(0) ? 0x1000 : 0x2000));
			}
			sb.append("<br>");
		}
		sb.append("Palette commands: ");
		for (int c : s.def().paletteCommands()) {
			sb.append(Rom.hex24(c)).append(' ');
		}
		sb.append("<br>Lists: tiles ").append(Rom.hex24(s.def().tileList()));
		if (s.def().tilemapList() != 0) {
			sb.append(", tilemaps ").append(Rom.hex24(s.def().tilemapList()));
		}
		if (s.def().mapList() != 0) {
			sb.append(", blocks ").append(Rom.hex24(s.def().mapList()));
		}
		for (String p : s.problems()) {
			sb.append("<br><font color='red'>").append(p).append("</font>");
		}
		if (mode == Mode.BLOCKS && !editLayer().usesBlocks()) {
			sb.append("<br><font color='red'>This layer is a plain tilemap: it has no blocks. Use Tiles.</font>");
		}
		layerInfo.setText(sb.append("</html>").toString());
	}

	// --- editing -------------------------------------------------------------------------------------------------

	private void touch(List<Graphics.Stream> streams) {
		for (Graphics.Stream st : streams) {
			stroke.computeIfAbsent(st, k -> EditorModel.range(k, 0, k.bytes().length));
		}
	}

	private void endStroke() {
		if (!stroke.isEmpty()) {
			model.snapshot(new ArrayList<>(stroke.values()));
			stroke.clear();
			model.fireChanged();
		}
	}

	/** Applies the current mode at image pixel (px, py). */
	private void edit(int px, int py, boolean pick) {
		Stage s = stage();
		Stage.Layer l = editLayer();
		if (s == null || px < 0 || py < 0 || py >= 256 || px >= l.widthTiles() * 8) {
			return;
		}
		int cx = px / 8, cy = py / 8;
		switch (mode) {
			case TILES -> {
				if (pick) {
					setBrush(l.entry(cx, cy));
					return;
				}
				int w = brushWord();
				if (l.entry(cx, cy) == w) {
					return;
				}
				touch(s.mapStreams(l));
				l.setEntry(cx, cy, w);
			}
			case BLOCKS -> {
				if (!l.usesBlocks()) {
					return;
				}
				if (pick) {
					blockSpin.setValue(l.block(cx / 4, cy / 4));
					return;
				}
				int b = (Integer) blockSpin.getValue();
				if (l.block(cx / 4, cy / 4) == b) {
					return;
				}
				touch(s.mapStreams(l));
				l.setBlock(cx / 4, cy / 4, b);
			}
			case PIXELS -> {
				int e = l.entry(cx, cy);
				int x = px % 8, y = py % 8;
				if ((e & 0x4000) != 0) {
					x = 7 - x;
				}
				if ((e & 0x8000) != 0) {
					y = 7 - y;
				}
				int t = e & 0x3FF;
				if (pick) {
					colour = s.pixel(t, x, y);
					palSpin.setValue(e >> 10 & 7);
					swatches.repaint();
					return;
				}
				if (s.pixel(t, x, y) == colour) {
					return;
				}
				touch(s.tileStreams());
				s.setPixel(t, x, y, colour);
			}
		}
		rerender();
	}

	private void describe(int px, int py) {
		Stage s = stage();
		if (s == null || image == null || px < 0 || py < 0 || px >= image.getWidth() || py >= 256) {
			info.setText(" ");
			return;
		}
		Stage.Layer l = editLayer();
		int cx = px / 8, cy = py / 8;
		if (cx >= l.widthTiles()) {
			info.setText("BG" + l.bg() + " ends before here.");
			return;
		}
		int e = l.entry(cx, cy);
		StringBuilder sb = new StringBuilder(String.format("BG%d tile (%d, %d): word $%04X = tile %d, palette %d%s%s%s",
				l.bg(), cx, cy, e, e & 0x3FF, e >> 10 & 7, (e & 0x2000) != 0 ? ", in front" : "",
				(e & 0x4000) != 0 ? ", flipped H" : "", (e & 0x8000) != 0 ? ", flipped V" : ""));
		if (l.usesBlocks()) {
			int b = l.block(cx / 4, cy / 4);
			int screen = l.screens()[cx / 32];
			sb.append(String.format(". Block %d (screen %d", b, screen));
			int m = l.mirrorOf(b);
			if (m >= 0) {
				sb.append(", a flipped copy of block ").append(m);
			}
			sb.append(", used in ").append(s.blockUses(l, b)).append(" cells: Tiles edits change them all)");
		}
		Graphics.Loc at = l.entryBytes(cx, cy)[0];
		if (at != null) {
			sb.append(". In ").append(at.store().describe());
		}
		info.setText(sb.toString());
	}

	private void editColour(int index) {
		Stage s = stage();
		if (s == null) {
			return;
		}
		int src = s.cgram().source(index);
		if (src < 0) {
			JOptionPane.showMessageDialog(this, "Colour " + index + " isn't loaded from a palette record by this stage's commands.");
			return;
		}
		Color c = JColorChooser.showDialog(this, "Stage colour " + index / 16 + ":" + index % 16,
				new Color(Palette.bgrToRgb(s.cgram().bgr(index))));
		if (c == null) {
			return;
		}
		ByteStore rom = model.graphics().romStore();
		model.snapshot(List.of(EditorModel.range(rom, src, 2)));
		model.rom().put16(src, Palette.rgbToBgr(c.getRGB() & 0xFFFFFF));
		model.fireChanged();
	}

	// --- views ---------------------------------------------------------------------------------------------------

	private final class Canvas extends JComponent {
		Canvas() {
			MouseAdapter m = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					act(e);
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					act(e);
					describe(e.getX() / z(), e.getY() / z());
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					endStroke();
				}

				@Override
				public void mouseMoved(MouseEvent e) {
					describe(e.getX() / z(), e.getY() / z());
				}

				private void act(MouseEvent e) {
					edit(e.getX() / z(), e.getY() / z(), SwingUtilities.isRightMouseButton(e));
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		int z() {
			return (Integer) zoom.getValue();
		}

		void resize() {
			int w = image == null ? 256 : image.getWidth(), h = 256;
			setPreferredSize(new Dimension(w * z(), h * z()));
			revalidate();
			repaint();
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			g.setColor(new Color(0x303030));
			g.fillRect(0, 0, getWidth(), getHeight());
			if (image == null) {
				return;
			}
			int z = z();
			g.drawImage(image, 0, 0, image.getWidth() * z, 256 * z, null);
			if (grid.isSelected()) {
				Graphics2D g2 = (Graphics2D) g;
				int step = mode == Mode.BLOCKS || editLayer() != null && editLayer().usesBlocks() && mode != Mode.PIXELS ? 32 : 8;
				g2.setColor(new Color(255, 255, 255, 60));
				for (int x = 0; x <= image.getWidth(); x += step) {
					g2.drawLine(x * z, 0, x * z, 256 * z);
				}
				for (int y = 0; y <= 256; y += step) {
					g2.drawLine(0, y * z, image.getWidth() * z, y * z);
				}
				Stage.Layer l = editLayer();
				if (l != null && l.usesBlocks()) {
					g2.setColor(new Color(255, 255, 0, 120));
					for (int x = 0; x <= l.widthTiles() * 8; x += 256) {
						g2.drawLine(x * z, 0, x * z, 256 * z);
					}
				}
			}
		}
	}

	private final class TilePicker extends JComponent {
		private static final int COLS = 16, Z = 2;
		/** The 1024 tiles in palette {@link #sheetPalette}; dropped when the stage or its tiles change. */
		private BufferedImage sheet;
		private int sheetPalette = -1;

		TilePicker() {
			addMouseListener(new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					int t = (e.getY() / (8 * Z)) * COLS + e.getX() / (8 * Z);
					if (t >= 0 && t < 1024 && e.getX() < COLS * 8 * Z) {
						tileSpin.setValue(t);
						if (mode == Mode.BLOCKS) {
							modeButtons.get(Mode.TILES).doClick();
						}
					}
				}
			});
			setPreferredSize(new Dimension(COLS * 8 * Z, 1024 / COLS * 8 * Z));
		}

		void resize() {
			sheet = null;
			repaint();
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			g.setColor(new Color(0x303030));
			g.fillRect(0, 0, getWidth(), getHeight());
			Stage s = stage();
			if (s == null) {
				return;
			}
			int pal = (Integer) palSpin.getValue();
			int w = COLS * 8, h = 1024 / COLS * 8;
			if (sheet == null || sheetPalette != pal) {
				int[] px = new int[w * h];
				for (int t = 0; t < 1024; t++) {
					StageImage.drawTile(s, t, pal, px, w, (t % COLS) * 8, (t / COLS) * 8);
				}
				sheet = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
				sheet.setRGB(0, 0, w, h, px, 0, w);
				sheetPalette = pal;
			}
			g.drawImage(sheet, 0, 0, w * Z, h * Z, null);
			int t = (Integer) tileSpin.getValue();
			g.setColor(Color.CYAN);
			g.drawRect((t % COLS) * 8 * Z, (t / COLS) * 8 * Z, 8 * Z - 1, 8 * Z - 1);
		}
	}

	private final class Swatches extends JComponent {
		private static final int S = 18;

		Swatches() {
			setPreferredSize(new Dimension(16 * S, 8 * S));
			addMouseListener(new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent e) {
					int c = e.getX() / S, r = e.getY() / S;
					if (c < 0 || c > 15 || r < 0 || r > 7) {
						return;
					}
					if (e.getClickCount() >= 2) {
						editColour(r * 16 + c);
						return;
					}
					palSpin.setValue(r);
					colour = c;
					repaint();
				}
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			Stage s = stage();
			if (s == null) {
				return;
			}
			int pal = (Integer) palSpin.getValue();
			for (int r = 0; r < 8; r++) {
				for (int c = 0; c < 16; c++) {
					g.setColor(new Color(Palette.bgrToRgb(s.cgram().bgr(r * 16 + c))));
					g.fillRect(c * S, r * S, S - 1, S - 1);
				}
			}
			g.setColor(Color.WHITE);
			g.drawRect(0, pal * S - 1, 16 * S - 1, S);
			g.setColor(Color.CYAN);
			g.drawRect(colour * S, pal * S, S - 2, S - 2);
		}
	}
}
