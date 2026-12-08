package com.snes.tmnt;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The fighter sprites tab: a fighter's frames as thumbnails, the selected frame assembled as the game draws it and
 * editable pixel by pixel, and the fighter's palette.
 */
public final class SpritePanel extends JPanel {

	private enum Tool { PENCIL, FILL, PICKER, PIECES }

	private static final int THUMB = 72;
	private static final int MARGIN = 8;
	private static final Color BACKGROUND = new Color(0x40, 0x60, 0x40);
	private static final Color OUTSIDE = new Color(0x30, 0x30, 0x30);

	private final EditorModel model;
	private final JComboBox<Fighter> fighterBox = new JComboBox<>(Fighter.values());
	private final DefaultListModel<FrameCatalog.Frame> frameModel = new DefaultListModel<>();
	private final JList<FrameCatalog.Frame> frameList = new JList<>(frameModel);
	private final Canvas canvas = new Canvas();
	private final JLabel info = new JLabel(" ");
	private final JLabel hover = new JLabel(" ");
	private final JSpinner zoom = new JSpinner(new SpinnerNumberModel(4, 1, 12, 1));
	private final JCheckBox outlines = new JCheckBox("Piece outlines");
	private final JCheckBox markCarried = new JCheckBox("Mark tiles from earlier frames");
	private final JButton play = new JButton("Play");
	private final Swatches swatches = new Swatches();
	private final Map<Integer, ImageIcon> thumbs = new HashMap<>();
	private final Timer timer;

	private Tool tool = Tool.PENCIL;
	private final JPanel pieceTools = new JPanel(new BorderLayout());
	private final JLabel pieceInfo = new JLabel(" ");
	/** Selected piece (Pieces tool), or -1. */
	private int piece = -1;
	private int dragX, dragY;
	private FrameImage image;
	private Palette[] palettes;
	private List<Integer> playing = List.of();
	private int playIndex;
	/** True while a stroke is under way (its undo snapshot is already taken). */
	private boolean stroking;

	public SpritePanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;

		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		bar.add(new JLabel("Fighter "));
		fighterBox.setMaximumSize(fighterBox.getPreferredSize());
		bar.add(fighterBox);
		bar.addSeparator();
		ButtonGroup tools = new ButtonGroup();
		for (Tool t : Tool.values()) {
			JToggleButton b = new JToggleButton(t == Tool.PENCIL ? "Pencil" : t == Tool.FILL ? "Fill" : t == Tool.PICKER ? "Picker" : "Pieces", t == tool);
			b.addActionListener(e -> {
				tool = t;
				pieceTools.setVisible(t == Tool.PIECES);
				canvas.repaint();
			});
			tools.add(b);
			bar.add(b);
		}
		bar.addSeparator();
		bar.add(new JLabel("Zoom "));
		zoom.setMaximumSize(new Dimension(60, 30));
		bar.add(zoom);
		bar.add(outlines);
		bar.add(markCarried);
		bar.addSeparator();
		bar.add(play);
		JButton export = new JButton("Export PNG...");
		JButton imp = new JButton("Import PNG...");
		bar.add(export);
		bar.add(imp);
		add(bar, BorderLayout.NORTH);

		frameList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		frameList.setLayoutOrientation(JList.HORIZONTAL_WRAP);
		frameList.setVisibleRowCount(-1);
		frameList.setFixedCellWidth(THUMB + 8);
		frameList.setFixedCellHeight(THUMB + 22);
		frameList.setCellRenderer(this::renderThumb);
		JScrollPane listScroll = new JScrollPane(frameList);
		listScroll.setPreferredSize(new Dimension(3 * (THUMB + 8) + 24, 400));
		add(listScroll, BorderLayout.WEST);

		add(new JScrollPane(canvas), BorderLayout.CENTER);

		JPanel side = new JPanel(new BorderLayout());
		side.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
		side.add(swatches, BorderLayout.NORTH);
		JLabel help = new JLabel("<html><body style='width:170px'>Click a colour to draw with it; double-click to edit it "
				+ "(colours 1-15 of palette 0). Right-click the frame picks a colour.<br><br>Palettes 1 and 2 are "
				+ "shown for the pieces that use them; they're shared more widely and aren't edited here.</body></html>");
		side.add(help, BorderLayout.CENTER);
		side.add(buildPieceTools(), BorderLayout.SOUTH);
		pieceTools.setVisible(false);
		add(side, BorderLayout.EAST);

		JPanel south = new JPanel(new GridLayout(2, 1));
		south.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
		south.add(info);
		south.add(hover);
		add(south, BorderLayout.SOUTH);

		timer = new Timer(100, e -> stepAnimation());
		fighterBox.addActionListener(e -> loadFighter());
		frameList.addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				recompose();
			}
		});
		zoom.addChangeListener(e -> canvas.refreshSize());
		outlines.addActionListener(e -> canvas.repaint());
		markCarried.addActionListener(e -> canvas.repaint());
		play.addActionListener(e -> togglePlay());
		export.addActionListener(e -> exportPng());
		imp.addActionListener(e -> importPng());
		model.addListener(this::modelChanged);
	}

	// --- state ---------------------------------------------------------------------------------------------------

	private Fighter fighter() {
		return (Fighter) fighterBox.getSelectedItem();
	}

	private Rom rom;

	private void modelChanged() {
		if (model.rom() != rom) {
			rom = model.rom();
			loadFighter();
			return;
		}
		palettes = null;
		thumbs.clear();
		frameList.repaint();
		recompose();
	}

	private void loadFighter() {
		stopPlay();
		palettes = null;
		thumbs.clear();
		frameModel.clear();
		if (model.rom() == null) {
			image = null;
			canvas.refreshSize();
			return;
		}
		FrameCatalog cat = model.catalog(fighter());
		cat.frames().forEach(frameModel::addElement);
		if (!frameModel.isEmpty()) {
			frameList.setSelectedIndex(0);
		}
		recompose();
	}

	private void recompose() {
		FrameCatalog.Frame fr = frameList.getSelectedValue();
		if (model.rom() == null || fr == null) {
			image = null;
		} else {
			image = FrameImage.compose(model.graphics(), fighter(), fr.refreshed(model.rom()));
			if (piece >= image.frame.layout().pieces().size()) {
				piece = -1;
			}
			palettes = null;
		}
		swatches.repaint();
		updateInfo();
		canvas.refreshSize();
	}

	private void updateInfo() {
		if (image == null) {
			info.setText(model.rom() == null ? "Open a Tournament Fighters (USA) ROM (File > Open)." : " ");
			return;
		}
		FrameCatalog cat = model.catalog(fighter());
		FrameCatalog.Frame fr = image.frame;
		StringBuilder sb = new StringBuilder("<html>");
		sb.append(fighter().label()).append(" frame ").append(frameList.getSelectedIndex()).append(" of ").append(frameModel.size())
				.append(": record ").append(fr.record().label()).append(", layout ").append(Rom.hex24(fr.layout().bank() << 16 | fr.layout().address()))
				.append(", ").append(fr.layout().pieces().size()).append(" pieces. Tiles from: ");
		List<String> stores = new ArrayList<>();
		boolean shared = false;
		for (ByteStore s : image.stores()) {
			if (s instanceof Graphics.Stream st && st.users().size() > 1) {
				shared = true;
				stores.add(s.describe() + " (loaded by " + st.users().stream().map(Fighter::label).collect(Collectors.joining(", ")) + ")");
			} else {
				stores.add(s.describe().equals("ROM") ? "uncompressed ROM tiles" : s.describe());
			}
		}
		sb.append(String.join("; ", stores)).append('.');
		Set<Fighter> others = cat.sharedWith(fr.address());
		if (!others.isEmpty() || shared) {
			sb.append(" <font color='#c06000'>Painting here also changes ");
			sb.append(others.isEmpty() ? "other fighters' frames" : "this frame for " + others.stream().map(Fighter::label).collect(Collectors.joining(", ")));
			sb.append(".</font>");
		}
		if (image.hasCarried()) {
			sb.append(" Some tiles come from an earlier frame of the animation.");
		}
		info.setText(sb.append("</html>").toString());
	}

	// --- thumbnails ------------------------------------------------------------------------------------------------

	private Component renderThumb(JList<? extends FrameCatalog.Frame> list, FrameCatalog.Frame fr, int index, boolean selected, boolean focus) {
		JLabel l = new JLabel(String.format("%d  %04X", index, fr.address()), thumb(fr), JLabel.CENTER);
		l.setVerticalTextPosition(JLabel.BOTTOM);
		l.setHorizontalTextPosition(JLabel.CENTER);
		l.setOpaque(true);
		l.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
		l.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
		return l;
	}

	private ImageIcon thumb(FrameCatalog.Frame fr) {
		return thumbs.computeIfAbsent(fr.address(), a -> {
			FrameImage img = FrameImage.compose(model.graphics(), fighter(), fr.refreshed(model.rom()));
			BufferedImage full = toImage(img, false);
			BufferedImage t = new BufferedImage(THUMB, THUMB, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = t.createGraphics();
			g.setColor(BACKGROUND);
			g.fillRect(0, 0, THUMB, THUMB);
			double s = Math.min(1.0, Math.min((double) THUMB / full.getWidth(), (double) THUMB / full.getHeight()));
			int w = (int) (full.getWidth() * s), h = (int) (full.getHeight() * s);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(full, (THUMB - w) / 2, THUMB - h, w, h, null);
			g.dispose();
			return new ImageIcon(t);
		});
	}

	/** The frame in its real colours; transparent pixels are the background colour. */
	private BufferedImage toImage(FrameImage img, boolean markCarriedTiles) {
		Palette[] pals = palettes();
		BufferedImage out = new BufferedImage(Math.max(1, img.width), Math.max(1, img.height), BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < img.height; y++) {
			for (int x = 0; x < img.width; x++) {
				int i = y * img.width + x;
				int v = img.color[i];
				int rgb = v <= 0 ? BACKGROUND.getRGB() : pals[img.palette[i] & 7].rgb(v);
				if (markCarriedTiles && img.carried[i]) {
					rgb = blend(rgb, 0xFF00FF);
				}
				out.setRGB(x, y, rgb);
			}
		}
		return out;
	}

	private Palette[] palettes() {
		if (palettes == null) {
			palettes = new Palette[8];
			for (int i = 0; i < 8; i++) {
				palettes[i] = fighter().piecePalette(model.rom(), i);
			}
		}
		return palettes;
	}

	private static int blend(int a, int b) {
		int r = ((a >> 16 & 0xFF) + (b >> 16 & 0xFF)) / 2, g = ((a >> 8 & 0xFF) + (b >> 8 & 0xFF)) / 2, bl = ((a & 0xFF) + (b & 0xFF)) / 2;
		return r << 16 | g << 8 | bl;
	}

	// --- animation -------------------------------------------------------------------------------------------------

	private void togglePlay() {
		if (timer.isRunning()) {
			stopPlay();
			return;
		}
		FrameCatalog.Frame fr = frameList.getSelectedValue();
		if (fr == null || fr.scripts().isEmpty()) {
			return;
		}
		FrameCatalog cat = model.catalog(fighter());
		// The longest script this frame is in: the scan also finds every script's tail as a script of its own.
		List<Integer> best = List.of();
		for (int s : fr.scripts()) {
			List<Integer> recs = cat.scripts().get(s);
			if (recs != null && recs.size() > best.size()) {
				best = recs;
			}
		}
		playing = best.stream().filter(a -> cat.frame(a) != null).toList();
		if (playing.isEmpty()) {
			return;
		}
		playIndex = Math.max(0, playing.indexOf(fr.address()));
		play.setText("Stop");
		timer.start();
	}

	private void stopPlay() {
		timer.stop();
		play.setText("Play");
	}

	private void stepAnimation() {
		if (playing.isEmpty()) {
			stopPlay();
			return;
		}
		playIndex = (playIndex + 1) % playing.size();
		FrameCatalog.Frame target = model.catalog(fighter()).frame(playing.get(playIndex));
		int idx = frameModel.indexOf(target);
		if (idx >= 0) {
			frameList.setSelectedIndex(idx);
			frameList.ensureIndexIsVisible(idx);
		}
	}

	// --- editing ---------------------------------------------------------------------------------------------------

	/** Takes the undo snapshot of every tile the frame draws from (once per stroke). */
	private void beginEdit() {
		if (stroking || image == null) {
			return;
		}
		stopPlay();
		List<EditorModel.Range> ranges = new ArrayList<>();
		for (Graphics.Loc loc : image.tiles()) {
			ranges.add(EditorModel.range(loc.store(), loc.offset(), 32));
		}
		model.snapshot(ranges);
		stroking = true;
	}

	private void endEdit() {
		if (stroking) {
			stroking = false;
			model.fireChanged();
		}
	}

	private void paintPixel(int x, int y) {
		if (image == null || !image.editable(x, y)) {
			return;
		}
		int c = model.currentColor();
		if (image.color[y * image.width + x] == c) {
			return;
		}
		beginEdit();
		image.write(x, y, c);
		// The same stored tile can be drawn more than once in a frame: recompose so every copy shows the change.
		image = FrameImage.compose(model.graphics(), fighter(), image.frame);
		canvas.repaint();
	}

	private void fill(int x, int y) {
		if (image == null || !image.editable(x, y)) {
			return;
		}
		int from = image.color[y * image.width + x], to = model.currentColor();
		if (from == to) {
			return;
		}
		beginEdit();
		boolean[] seen = new boolean[image.width * image.height];
		Deque<int[]> todo = new ArrayDeque<>();
		todo.add(new int[]{x, y});
		List<int[]> region = new ArrayList<>();
		while (!todo.isEmpty()) {
			int[] p = todo.poll();
			if (!image.editable(p[0], p[1])) {
				continue;
			}
			int i = p[1] * image.width + p[0];
			if (seen[i] || image.color[i] != from) {
				continue;
			}
			seen[i] = true;
			region.add(p);
			todo.add(new int[]{p[0] + 1, p[1]});
			todo.add(new int[]{p[0] - 1, p[1]});
			todo.add(new int[]{p[0], p[1] + 1});
			todo.add(new int[]{p[0], p[1] - 1});
		}
		for (int[] p : region) {
			image.write(p[0], p[1], to);
		}
		endEdit();
	}

	private void pick(int x, int y) {
		if (image != null && x >= 0 && y >= 0 && x < image.width && y < image.height) {
			int v = image.color[y * image.width + x];
			if (v >= 0) {
				model.setCurrentColor(v);
			}
		}
	}

	private void editPaletteColour(int index) {
		if (model.rom() == null || index < 1 || index > 15) {
			return;
		}
		Palette p = fighter().palette(model.rom());
		Color c = JColorChooser.showDialog(this, fighter().label() + " colour " + index, p.color(index));
		if (c == null) {
			return;
		}
		int off = fighter().paletteOffset() + (index - 1) * 2;
		model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), off, 2)));
		model.rom().put16(off, Palette.rgbToBgr(c.getRGB() & 0xFFFFFF));
		palettes = null;
		model.fireChanged();
	}

	// --- PNG -------------------------------------------------------------------------------------------------------

	private void exportPng() {
		if (image == null) {
			return;
		}
		JFileChooser fc = new JFileChooser();
		fc.setSelectedFile(new File(String.format("%s_%04X.png", fighter().name().toLowerCase(), image.frame.address())));
		if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
			return;
		}
		Palette p = fighter().palette(model.rom());
		byte[] r = new byte[16], g = new byte[16], b = new byte[16];
		for (int i = 0; i < 16; i++) {
			int rgb = i == 0 ? BACKGROUND.getRGB() : p.rgb(i);
			r[i] = (byte) (rgb >> 16);
			g[i] = (byte) (rgb >> 8);
			b[i] = (byte) rgb;
		}
		IndexColorModel cm = new IndexColorModel(4, 16, r, g, b, 0);
		BufferedImage out = new BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_BINARY, cm);
		for (int y = 0; y < image.height; y++) {
			for (int x = 0; x < image.width; x++) {
				out.getRaster().setSample(x, y, 0, Math.max(0, image.color[y * image.width + x]));
			}
		}
		try {
			ImageIO.write(out, "png", fc.getSelectedFile());
		} catch (IOException ex) {
			JOptionPane.showMessageDialog(this, "Couldn't write the PNG: " + ex, "Export PNG", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void importPng() {
		if (image == null) {
			return;
		}
		JFileChooser fc = new JFileChooser();
		fc.setFileFilter(new FileNameExtensionFilter("PNG image", "png"));
		if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
			return;
		}
		BufferedImage in;
		try {
			in = ImageIO.read(fc.getSelectedFile());
		} catch (IOException ex) {
			in = null;
		}
		if (in == null) {
			JOptionPane.showMessageDialog(this, "Couldn't read that image.", "Import PNG", JOptionPane.ERROR_MESSAGE);
			return;
		}
		if (in.getWidth() != image.width || in.getHeight() != image.height) {
			JOptionPane.showMessageDialog(this, "The image must be " + image.width + "x" + image.height + " (the frame's size, as exported).",
					"Import PNG", JOptionPane.ERROR_MESSAGE);
			return;
		}
		Palette p = fighter().palette(model.rom());
		boolean indexed = in.getColorModel() instanceof IndexColorModel icm && icm.getMapSize() <= 16;
		int changed = 0;
		beginEdit();
		for (int y = 0; y < image.height; y++) {
			for (int x = 0; x < image.width; x++) {
				if (!image.editable(x, y)) {
					continue;
				}
				int v = indexed ? in.getRaster().getSample(x, y, 0) : nearest(in.getRGB(x, y), p);
				if (image.color[y * image.width + x] != v) {
					image.write(x, y, v);
					changed++;
				}
			}
		}
		endEdit();
		hover.setText("Imported: " + changed + " pixels changed.");
	}

	/** Nearest colour of palette 0 (index 0 for transparent or background-coloured pixels). */
	private static int nearest(int argb, Palette p) {
		if ((argb >>> 24) < 128 || (argb & 0xFFFFFF) == (BACKGROUND.getRGB() & 0xFFFFFF)) {
			return 0;
		}
		int best = 1;
		long bestD = Long.MAX_VALUE;
		for (int i = 1; i < 16; i++) {
			int c = p.rgb(i);
			long dr = (c >> 16 & 0xFF) - (argb >> 16 & 0xFF), dg = (c >> 8 & 0xFF) - (argb >> 8 & 0xFF), db = (c & 0xFF) - (argb & 0xFF);
			long d = dr * dr + dg * dg + db * db;
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	// --- components ------------------------------------------------------------------------------------------------

	/** The frame, zoomed, with the pixel tools. */
	// --- piece tools -------------------------------------------------------------------------------------------

	private JPanel buildPieceTools() {
		JPanel buttons = new JPanel(new GridLayout(0, 3, 2, 2));
		JButton left = new JButton("\u2190"), right = new JButton("\u2192"), up = new JButton("\u2191"), down = new JButton("\u2193");
		JButton hf = new JButton("Flip H"), vf = new JButton("Flip V");
		buttons.add(hf);
		buttons.add(up);
		buttons.add(vf);
		buttons.add(left);
		buttons.add(down);
		buttons.add(right);
		left.addActionListener(e -> movePiece(-1, 0, true));
		right.addActionListener(e -> movePiece(1, 0, true));
		up.addActionListener(e -> movePiece(0, -1, true));
		down.addActionListener(e -> movePiece(0, 1, true));
		hf.addActionListener(e -> flipPiece(0x40));
		vf.addActionListener(e -> flipPiece(0x80));
		pieceTools.setBorder(BorderFactory.createTitledBorder("Piece"));
		pieceTools.add(buttons, BorderLayout.NORTH);
		pieceTools.add(pieceInfo, BorderLayout.CENTER);
		return pieceTools;
	}

	private void selectPiece(int x, int y) {
		if (image == null) {
			return;
		}
		piece = -1;
		if (x >= 0 && y >= 0 && x < image.width && y < image.height) {
			piece = image.pieceIndex[y * image.width + x];
		}
		if (piece < 0) {
			// a click on a transparent pixel: take the topmost piece whose square holds it
			List<Layout.Piece> ps = image.frame.layout().pieces();
			for (int i = 0; i < ps.size() && piece < 0; i++) {
				Layout.Piece p = ps.get(i);
				int px = x - image.originX, py = y - image.originY;
				if (px >= p.x() && px < p.x() + p.size() && py >= p.y() && py < p.y() + p.size()) {
					piece = i;
				}
			}
		}
		describePiece();
		canvas.repaint();
	}

	/** Frames of every fighter that use this frame's layout (they all change together). */
	private int layoutUsers() {
		Layout l = image.frame.layout();
		int n = 0;
		for (Fighter f : Fighter.values()) {
			for (FrameCatalog.Frame fr : model.catalog(f).frames()) {
				if (fr.layout().bank() == l.bank() && fr.layout().address() == l.address()) {
					n++;
				}
			}
		}
		return n;
	}

	private void describePiece() {
		if (image == null || piece < 0) {
			pieceInfo.setText("<html><body style='width:170px'>Click a piece to select it. Drag it, or use the arrows "
					+ "or arrow keys, to move it a pixel at a time.</body></html>");
			return;
		}
		Layout.Piece p = image.frame.layout().pieces().get(piece);
		int users = layoutUsers();
		pieceInfo.setText(String.format("<html><body style='width:170px'>Piece %d: %dx%d at (%d, %d) from the feet, tile $%03X%s%s.%s</body></html>",
				piece, p.size(), p.size(), p.x(), p.y(), p.tile() | (p.attr() & 1) << 8, p.hFlip() ? ", flipped H" : "", p.vFlip() ? ", flipped V" : "",
				users > 1 ? " <font color='#c06000'>Layout " + Rom.hex24(image.frame.layout().bank() << 16 | image.frame.layout().address())
						+ " is used by " + users + " frames; they all change.</font>" : ""));
	}

	private int pieceOffset() {
		Layout l = image.frame.layout();
		return Rom.fileOffset(l.bank() << 16 | l.address()) + 1 + piece * 4;
	}

	private void movePiece(int dx, int dy, boolean snapshot) {
		if (image == null || piece < 0 || dx == 0 && dy == 0) {
			return;
		}
		Layout.Piece p = image.frame.layout().pieces().get(piece);
		int nx = Math.max(-128, Math.min(127, p.x() + dx)), ny = Math.max(-256, Math.min(255, p.y() + dy));
		if (nx == p.x() && ny == p.y()) {
			return;
		}
		Rom rom = model.rom();
		int o = pieceOffset();
		if (snapshot) {
			model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), o, 4)));
		}
		rom.put8(o, ny & 0xFF);
		rom.put8(o + 1, nx & 0xFF);
		rom.put8(o + 3, ny < 0 ? rom.u8(o + 3) | 0x20 : rom.u8(o + 3) & ~0x20);
		model.fireChanged();
		describePiece();
	}

	private void flipPiece(int bit) {
		if (image == null || piece < 0) {
			return;
		}
		int o = pieceOffset();
		model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), o, 4)));
		model.rom().put8(o + 3, model.rom().u8(o + 3) ^ bit);
		model.fireChanged();
		describePiece();
	}

	private final class Canvas extends JComponent {

		Canvas() {
			MouseAdapter m = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					int x = px(e.getX()), y = px(e.getY());
					if (tool == Tool.PIECES) {
						selectPiece(x, y);
						dragX = Math.floorDiv(e.getX(), z());
						dragY = Math.floorDiv(e.getY(), z());
						requestFocusInWindow();
						return;
					}
					if (SwingUtilities.isRightMouseButton(e) || tool == Tool.PICKER) {
						pick(x, y);
					} else if (tool == Tool.FILL) {
						fill(x, y);
					} else {
						paintPixel(x, y);
					}
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					if (tool == Tool.PIECES && piece >= 0) {
						int nx = Math.floorDiv(e.getX(), z()), ny = Math.floorDiv(e.getY(), z());
						if (nx != dragX || ny != dragY) {
							movePiece(nx - dragX, ny - dragY, !stroking);
							stroking = true;
							dragX = nx;
							dragY = ny;
						}
						return;
					}
					if (tool == Tool.PENCIL && SwingUtilities.isLeftMouseButton(e)) {
						paintPixel(px(e.getX()), px(e.getY()));
					}
					showHover(e);
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					if (tool == Tool.PIECES) {
						stroking = false;
						return;
					}
					endEdit();
				}

				@Override
				public void mouseMoved(MouseEvent e) {
					showHover(e);
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
			setFocusable(true);
			addKeyListener(new java.awt.event.KeyAdapter() {
				@Override
				public void keyPressed(java.awt.event.KeyEvent e) {
					if (tool != Tool.PIECES || piece < 0) {
						return;
					}
					switch (e.getKeyCode()) {
						case java.awt.event.KeyEvent.VK_LEFT -> movePiece(-1, 0, true);
						case java.awt.event.KeyEvent.VK_RIGHT -> movePiece(1, 0, true);
						case java.awt.event.KeyEvent.VK_UP -> movePiece(0, -1, true);
						case java.awt.event.KeyEvent.VK_DOWN -> movePiece(0, 1, true);
						default -> {
							return;
						}
					}
					e.consume();
				}
			});
		}

		private int z() {
			return (Integer) zoom.getValue();
		}

		private int px(int screen) {
			return Math.floorDiv(screen, z()) - MARGIN;
		}

		void refreshSize() {
			int w = image == null ? 64 : image.width + 2 * MARGIN, h = image == null ? 64 : image.height + 2 * MARGIN;
			setPreferredSize(new Dimension(w * z(), h * z()));
			revalidate();
			repaint();
		}

		private void showHover(MouseEvent e) {
			if (image == null) {
				return;
			}
			int x = px(e.getX()), y = px(e.getY());
			if (x < 0 || y < 0 || x >= image.width || y >= image.height || image.color[y * image.width + x] < 0) {
				hover.setText(" ");
				return;
			}
			int i = y * image.width + x;
			Layout.Piece p = image.frame.layout().pieces().get(image.pieceIndex[i]);
			hover.setText(String.format("x %d, y %d (from the feet: %d, %d)   colour %d   piece %d (%dx%d, tile $%03X, palette %d)%s",
					x, y, x - image.originX, y - image.originY, image.color[i], image.pieceIndex[i], p.size(), p.size(),
					p.tile() | (p.attr() & 1) << 8, p.palette(),
					image.editable(x, y) ? image.carried[i] ? "   tile uploaded by an earlier frame" : "" : "   no tile data: not editable"));
		}

		@Override
		protected void paintComponent(java.awt.Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			g.setColor(OUTSIDE);
			g.fillRect(0, 0, getWidth(), getHeight());
			if (image == null) {
				return;
			}
			int z = z();
			int ox = MARGIN * z, oy = MARGIN * z;
			g.setColor(BACKGROUND);
			g.fillRect(ox, oy, image.width * z, image.height * z);
			g.drawImage(toImage(image, markCarried.isSelected()), ox, oy, image.width * z, image.height * z, null);
			// Pixels drawn in the selected colour of palette 0 (colour 0 is transparent: not outlined).
			int cur = model.currentColor();
			if (cur != 0) {
				FrameImage img = image;
				ColourOutline.draw(g, ox, oy, img.width, img.height, z, (x, y) -> {
					int i = y * img.width + x;
					return img.color[i] == cur && (img.palette[i] & 7) == 0;
				});
			}
			// The fighter's position (its feet).
			g.setColor(new Color(255, 255, 255, 90));
			g.drawLine(ox + image.originX * z, oy, ox + image.originX * z, oy + image.height * z);
			g.drawLine(ox, oy + image.originY * z, ox + image.width * z, oy + image.originY * z);
			if (tool == Tool.PIECES && piece >= 0 && piece < image.frame.layout().pieces().size()) {
				Layout.Piece p = image.frame.layout().pieces().get(piece);
				g.setColor(Color.CYAN);
				g.drawRect(ox + (p.x() + image.originX) * z - 1, oy + (p.y() + image.originY) * z - 1, p.size() * z + 1, p.size() * z + 1);
			}
			if (outlines.isSelected()) {
				g.setColor(new Color(255, 255, 0, 160));
				for (Layout.Piece p : image.frame.layout().pieces()) {
					g.drawRect(ox + (p.x() + image.originX) * z, oy + (p.y() + image.originY) * z, p.size() * z - 1, p.size() * z - 1);
				}
			}
		}
	}

	/** Palette 0 (editable) and palettes 1 and 2 of the fighter. */
	private final class Swatches extends JComponent {
		private static final int S = 22;

		Swatches() {
			setPreferredSize(new Dimension(8 * S + 2, 3 * (2 * S + 18) + 2));
			addMouseListener(new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent e) {
					int row = e.getY() / (2 * S + 18);
					int inRow = e.getY() % (2 * S + 18) - 16;
					if (row != 0 || inRow < 0 || model.rom() == null) {
						return;
					}
					int idx = inRow / S * 8 + e.getX() / S;
					if (idx > 15) {
						return;
					}
					model.setCurrentColor(idx);
					if (e.getClickCount() == 2) {
						editPaletteColour(idx);
					}
				}
			});
		}

		@Override
		protected void paintComponent(java.awt.Graphics g) {
			if (model.rom() == null) {
				return;
			}
			Palette[] pals = palettes();
			Set<Integer> used = new LinkedHashSet<>();
			if (image != null) {
				for (Layout.Piece p : image.frame.layout().pieces()) {
					used.add(p.palette());
				}
			}
			for (int row = 0; row < 3; row++) {
				int y0 = row * (2 * S + 18);
				g.setColor(getForeground());
				g.drawString("Palette " + row + (row == 0 ? " (drawing)" : "") + (used.contains(row) ? "  - used here" : ""), 0, y0 + 12);
				for (int i = 0; i < 16; i++) {
					int x = i % 8 * S, y = y0 + 16 + i / 8 * S;
					g.setColor(i == 0 ? BACKGROUND : pals[row].color(i));
					g.fillRect(x + 1, y + 1, S - 2, S - 2);
					if (row == 0 && i == model.currentColor()) {
						g.setColor(Color.WHITE);
						g.drawRect(x, y, S - 1, S - 1);
						g.setColor(Color.BLACK);
						g.drawRect(x + 1, y + 1, S - 3, S - 3);
					}
				}
			}
		}
	}
}
