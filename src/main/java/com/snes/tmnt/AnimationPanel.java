package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A fighter's animation scripts: which frame each entry shows and for how long, at each game speed. Play runs the
 * script with the game's timing.
 */
public final class AnimationPanel extends JPanel {

	private static final Color BACKGROUND = new Color(0x40, 0x60, 0x40);

	private final EditorModel model;
	private final JComboBox<Fighter> fighterBox = new JComboBox<>(Fighter.values());
	private final JComboBox<String> speedBox = new JComboBox<>(new String[]{"Game speed 0 (default)", "Game speed 1", "Game speed 2", "Game speed 3"});
	private final JComboBox<String> headerBox = new JComboBox<>();
	private final JButton play = new JButton("Play");
	private final JSpinner zoom = new JSpinner(new SpinnerNumberModel(3, 1, 6, 1));
	private final JSpinner fixedIndex = new JSpinner(new SpinnerNumberModel(0, 0, 255, 1));
	private final JLabel fixedLabel = new JLabel();
	private final DefaultListModel<Integer> scriptModel = new DefaultListModel<>();
	private final JList<Integer> scripts = new JList<>(scriptModel);
	private final Entries entries = new Entries();
	private final JTable table = new JTable(entries);
	private final JLabel info = new JLabel(" ");
	private final Preview preview = new Preview();
	private final Timer timer = new Timer(1000 / 60, e -> tick());

	private Map<Integer, List<Integer>> headers = Map.of();
	private Map<Integer, List<Integer>> fixed = Map.of();
	private Map<Integer, List<Integer>> direct = Map.of();
	private Map<Integer, Integer> traced = Map.of();
	private Rom shownRom;
	private int script = -1;
	private int playEntry, playLeft;
	private boolean updating;

	public AnimationPanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;
		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		bar.add(new JLabel("Fighter "));
		fighterBox.setMaximumSize(fighterBox.getPreferredSize());
		bar.add(fighterBox);
		bar.addSeparator();
		speedBox.setMaximumSize(speedBox.getPreferredSize());
		bar.add(speedBox);
		bar.addSeparator();
		bar.add(play);
		bar.add(new JLabel(" Zoom "));
		zoom.setMaximumSize(new Dimension(60, 30));
		bar.add(zoom);
		add(bar, BorderLayout.NORTH);

		scripts.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		scripts.setCellRenderer(new DefaultListCellRenderer() {
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
				super.getListCellRendererComponent(list, value, index, sel, focus);
				int s = (Integer) value;
				Rom rom = model.rom();
				String kind = headers.containsKey(s) ? "timed" : fixed.containsKey(s) || direct.containsKey(s) ? "even"
						: traced.containsKey(s) ? "even, seen in Mesen" : "timing unknown";
				setText(String.format("$82:%04X  %d entries  (%s)", s, rom == null ? 0 : AnimationTimings.scriptLength(rom, s), kind));
				return this;
			}
		});
		JScrollPane left = new JScrollPane(scripts);
		left.setPreferredSize(new Dimension(280, 300));

		JPanel timing = new JPanel();
		timing.setLayout(new javax.swing.BoxLayout(timing, javax.swing.BoxLayout.Y_AXIS));
		JPanel hrow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
		hrow.add(new JLabel("Timing header"));
		hrow.add(headerBox);
		hrow.add(fixedLabel);
		hrow.add(fixedIndex);
		timing.add(hrow);
		table.setRowHeight(22);
		table.getTableHeader().setReorderingAllowed(false);
		JScrollPane tableScroll = new JScrollPane(table);
		tableScroll.setPreferredSize(new Dimension(520, 220));
		timing.add(tableScroll);
		info.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
		timing.add(info);

		JPanel right = new JPanel(new BorderLayout());
		right.add(new JScrollPane(preview), BorderLayout.CENTER);
		right.add(timing, BorderLayout.SOUTH);
		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
		split.setDividerLocation(280);
		add(split, BorderLayout.CENTER);

		fighterBox.addActionListener(e -> fillScripts());
		scripts.addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				selectScript();
			}
		});
		headerBox.addActionListener(e -> {
			if (!updating) {
				entries.fireTableStructureChanged();
				describe();
			}
		});
		speedBox.addActionListener(e -> preview.repaint());
		zoom.addChangeListener(e -> preview.refresh());
		play.addActionListener(e -> togglePlay());
		table.getSelectionModel().addListSelectionListener(e -> {
			if (!timer.isRunning()) {
				preview.repaint();
			}
		});
		fixedIndex.addChangeListener(e -> setFixedIndex());
		model.addListener(this::refresh);
		refresh();
	}

	private Fighter fighter() {
		return (Fighter) fighterBox.getSelectedItem();
	}

	private void refresh() {
		Rom rom = model.rom();
		if (rom != shownRom) {
			shownRom = rom;
			headers = rom == null ? Map.of() : AnimationTimings.headers(rom);
			fixed = rom == null ? Map.of() : AnimationTimings.fixedScripts(rom);
			direct = rom == null ? Map.of() : AnimationTimings.directScripts(rom);
			traced = AnimationTimings.tracedEven();
			fillScripts();
			return;
		}
		updating = true;
		if (script >= 0 && evenSites() != null && rom != null) {
			fixedIndex.setValue(rom.u8(evenSites().get(0)));
		}
		updating = false;
		// Rows updated rather than data changed, so the selected entry (and the preview) stay put after an edit.
		if (entries.getRowCount() > 0) {
			entries.fireTableRowsUpdated(0, entries.getRowCount() - 1);
		}
		describe();
		preview.repaint();
	}

	private void fillScripts() {
		stop();
		scriptModel.clear();
		script = -1;
		if (model.rom() != null) {
			// The catalog finds scripts by scanning, so it also lists every tail of a script (each entry onwards).
			// The game starts scripts at their first entry, so tails are left out unless the game starts one there.
			java.util.Set<Integer> all = new java.util.HashSet<>();
			for (int s : model.catalog(fighter()).scripts().keySet()) {
				all.add(s & 0xFFFF);
			}
			Rom rom = model.rom();
			for (int s : new java.util.TreeSet<>(all)) {
				boolean tail = all.contains(s - 2) && (rom.u16(Rom.fileOffset(0x820000 | (s - 2))) & 0x8000) != 0;
				if (!tail || headers.containsKey(s) || fixed.containsKey(s) || direct.containsKey(s) || traced.containsKey(s)) {
					scriptModel.addElement(s);
				}
			}
		}
		if (!scriptModel.isEmpty()) {
			scripts.setSelectedIndex(0);
		} else {
			selectScript();
		}
	}

	private void selectScript() {
		stop();
		Integer s = scripts.getSelectedValue();
		script = s == null ? -1 : s;
		updating = true;
		headerBox.removeAllItems();
		List<Integer> hs = script < 0 ? List.of() : headers.getOrDefault(script, List.of());
		for (int h : hs) {
			headerBox.addItem(String.format("$82:%04X", h));
		}
		headerBox.setVisible(!hs.isEmpty());
		boolean even = script >= 0 && hs.isEmpty() && evenSites() != null;
		fixedLabel.setVisible(even);
		fixedIndex.setVisible(even);
		if (even) {
			fixedLabel.setText(fixed.containsKey(script) ? "Row of the $81:EC77 table" : "Frames per entry");
			fixedIndex.setValue(model.rom().u8(evenSites().get(0)));
		}
		updating = false;
		entries.fireTableStructureChanged();
		if (entries.getRowCount() > 0) {
			table.setRowSelectionInterval(0, 0);
		}
		describe();
		preview.refresh();
	}

	/** Offsets of the immediates that set an even script's timing (an index if in {@link #fixed}, else frames), or null. */
	private List<Integer> evenSites() {
		if (script < 0) {
			return null;
		}
		List<Integer> l = fixed.get(script);
		return l != null ? l : direct.get(script);
	}

	private int header() {
		int i = headerBox.getSelectedIndex();
		List<Integer> hs = headers.getOrDefault(script, List.of());
		return i < 0 || i >= hs.size() ? -1 : hs.get(i);
	}

	private int length() {
		return script < 0 || model.rom() == null ? 0 : AnimationTimings.scriptLength(model.rom(), script);
	}

	private int entryOffset(int i) {
		return Rom.fileOffset(0x820000 | script) + 2 * i;
	}

	/** Record address shown by entry {@code i}. */
	private int record(int i) {
		return model.rom().u16(entryOffset(i)) | 0x8000;
	}

	/** Frames entry {@code i} lasts at game speed {@code speed}, or -1 if not known. */
	private int duration(int i, int speed) {
		Rom rom = model.rom();
		int h = header();
		if (h >= 0) {
			return rom.u8(AnimationTimings.durationOffset(rom, h, speed, i));
		}
		if (fixed.containsKey(script)) {
			return AnimationTimings.fixedFrames(rom, rom.u8(fixed.get(script).get(0)), speed);
		}
		if (direct.containsKey(script)) {
			return rom.u8(direct.get(script).get(0));
		}
		Integer t = traced.get(script);
		return t != null && speed == 0 ? t : -1;
	}

	private void describe() {
		if (script < 0) {
			info.setText(" ");
			return;
		}
		int h = header();
		String text;
		if (h >= 0) {
			List<String> also = new ArrayList<>();
			headers.forEach((s, hs) -> {
				if (s != script && hs.contains(h)) {
					also.add(String.format("$82:%04X", s));
				}
			});
			text = "Durations are in frames (60 a second); 255 holds the frame. Each game speed has its own list."
					+ (headers.get(script).size() > 1 ? " This script is started with " + headers.get(script).size()
					+ " different timing headers by different moves; pick one above." : "")
					+ (also.isEmpty() ? "" : " This header is also used by " + String.join(", ", also) + ", so they change too.");
		} else if (fixed.containsKey(script)) {
			text = "Every entry lasts the same time, and the script loops: the row of the $81:EC77 table chosen above (set at "
					+ fixed.get(script).stream().map(Rom::snesAddress).collect(Collectors.joining(", "))
					+ "). That table is shared with attack records, so only the row number is editable here.";
		} else if (direct.containsKey(script)) {
			text = "Every entry lasts the same time at every game speed, and the script loops. The number is set at "
					+ direct.get(script).stream().map(Rom::snesAddress).collect(Collectors.joining(", ")) + ".";
		} else if (traced.containsKey(script)) {
			text = "Every entry lasts the same time, and the script loops. The game works the time out in code, so it "
					+ "can't be edited here; the durations shown are what Mesen saw at game speed 0.";
		} else {
			text = "This script's timing wasn't seen in the code or in the Mesen traces, so only its frames can be edited.";
		}
		info.setText("<html><body style='width:500px'>" + text + "</body></html>");
	}

	private void setFixedIndex() {
		List<Integer> sites = evenSites();
		if (updating || sites == null || model.rom() == null) {
			return;
		}
		int v = (Integer) fixedIndex.getValue();
		if (direct.containsKey(script) && !fixed.containsKey(script) && v == 0) {
			fixedIndex.setValue(1);
			return;
		}
		if (model.rom().u8(sites.get(0)) == v) {
			return;
		}
		List<EditorModel.Range> ranges = new ArrayList<>();
		for (int o : sites) {
			ranges.add(EditorModel.range(model.graphics().romStore(), o, 1));
		}
		model.snapshot(ranges);
		for (int o : sites) {
			model.rom().put8(o, v);
		}
		model.fireChanged();
	}

	private void togglePlay() {
		if (timer.isRunning()) {
			stop();
			return;
		}
		if (length() == 0) {
			return;
		}
		playEntry = 0;
		playLeft = Math.max(1, duration(0, speedBox.getSelectedIndex()));
		play.setText("Stop");
		timer.start();
		preview.repaint();
	}

	private void stop() {
		timer.stop();
		play.setText("Play");
		preview.repaint();
	}

	private void tick() {
		if (--playLeft > 0) {
			return;
		}
		int n = length();
		playEntry = (playEntry + 1) % Math.max(1, n);
		int d = duration(playEntry, speedBox.getSelectedIndex());
		playLeft = d <= 0 ? 8 : Math.min(d, 120);
		preview.repaint();
	}

	private final class Entries extends AbstractTableModel {
		@Override
		public int getRowCount() {
			return length();
		}

		private boolean timed() {
			return header() >= 0;
		}

		@Override
		public int getColumnCount() {
			return 2 + AnimationTimings.SPEEDS;
		}

		@Override
		public String getColumnName(int c) {
			return c == 0 ? "#" : c == 1 ? "Frame" : "Speed " + (c - 2);
		}

		@Override
		public Class<?> getColumnClass(int c) {
			return c == 1 ? String.class : Integer.class;
		}

		@Override
		public boolean isCellEditable(int r, int c) {
			return c == 1 || c >= 2 && timed();
		}

		@Override
		public Object getValueAt(int r, int c) {
			if (c == 0) {
				return r;
			}
			if (c == 1) {
				return String.format("$82:%04X", record(r));
			}
			int d = duration(r, c - 2);
			return d < 0 ? null : d;
		}

		@Override
		public void setValueAt(Object v, int r, int c) {
			Rom rom = model.rom();
			if (c == 1) {
				int a;
				try {
					a = Integer.parseInt(v.toString().replace("$82:", "").replace("$", "").trim(), 16);
				} catch (NumberFormatException ex) {
					return;
				}
				if (model.catalog(fighter()).frame(a | 0x8000) == null) {
					info.setText("$82:" + String.format("%04X", a) + " isn't one of " + fighter() + "'s frames.");
					return;
				}
				int o = entryOffset(r);
				boolean last = (rom.u16(o) & 0x8000) == 0;
				int nv = last ? a & 0x7FFF : a | 0x8000;
				if (rom.u16(o) == nv) {
					return;
				}
				model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), o, 2)));
				rom.put16(o, nv);
				model.fireChanged();
				return;
			}
			if (!(v instanceof Integer n) || n < 1 || n > 255) {
				return;
			}
			int o = AnimationTimings.durationOffset(rom, header(), c - 2, r);
			if (rom.u8(o) == n) {
				return;
			}
			model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), o, 1)));
			rom.put8(o, n);
			model.fireChanged();
		}
	}

	/** Frame choices for the Frame column: the fighter's frames. */
	private void installFrameEditor() {
		JComboBox<String> box = new JComboBox<>();
		box.setEditable(true);
		if (model.rom() != null) {
			for (FrameCatalog.Frame f : model.catalog(fighter()).frames()) {
				box.addItem(String.format("$82:%04X", f.address() & 0xFFFF));
			}
		}
		table.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(box));
	}

	@Override
	public void addNotify() {
		super.addNotify();
		entries.addTableModelListener(e -> {
			if (e.getFirstRow() == javax.swing.event.TableModelEvent.HEADER_ROW) {
				installFrameEditor();
			}
		});
		installFrameEditor();
	}

	private final class Preview extends JComponent {
		private int boxW = 160, boxH = 160, originX = 80, originY = 140;

		/** Sizes the canvas to hold every frame of the script with their origins lined up. */
		void refresh() {
			int left = 16, right = 16, up = 16, down = 8;
			if (script >= 0 && model.rom() != null) {
				for (int i = 0; i < length(); i++) {
					FrameImage img = image(i);
					if (img != null) {
						left = Math.max(left, img.originX);
						right = Math.max(right, img.width - img.originX);
						up = Math.max(up, img.originY);
						down = Math.max(down, img.height - img.originY);
					}
				}
			}
			originX = left + 8;
			originY = up + 8;
			boxW = left + right + 16;
			boxH = up + down + 16;
			int z = (Integer) zoom.getValue();
			setPreferredSize(new Dimension(boxW * z, boxH * z));
			revalidate();
			repaint();
		}

		private FrameImage image(int i) {
			FrameCatalog.Frame fr = model.catalog(fighter()).frame(record(i));
			return fr == null ? null : FrameImage.compose(model.graphics(), fighter(), fr.refreshed(model.rom()));
		}

		@Override
		protected void paintComponent(Graphics g) {
			int z = (Integer) zoom.getValue();
			g.setColor(BACKGROUND);
			g.fillRect(0, 0, getWidth(), getHeight());
			if (script < 0 || model.rom() == null || length() == 0) {
				return;
			}
			int i = Math.min(timer.isRunning() ? playEntry : Math.max(0, table.getSelectedRow()), length() - 1);
			FrameImage img = image(i);
			if (img == null) {
				g.setColor(Color.WHITE);
				g.drawString(String.format("$82:%04X isn't a frame the editor can draw", record(i)), 8, 20);
				return;
			}
			BufferedImage out = new BufferedImage(Math.max(1, img.width), Math.max(1, img.height), BufferedImage.TYPE_INT_ARGB);
			Palette[] pals = new Palette[8];
			for (int p = 0; p < 8; p++) {
				pals[p] = fighter().piecePalette(model.rom(), p);
			}
			for (int y = 0; y < img.height; y++) {
				for (int x = 0; x < img.width; x++) {
					int k = y * img.width + x, v = img.color[k];
					out.setRGB(x, y, v <= 0 ? 0 : 0xFF000000 | pals[img.palette[k] & 7].rgb(v));
				}
			}
			g.drawImage(out, (originX - img.originX) * z, (originY - img.originY) * z, img.width * z, img.height * z, null);
			g.setColor(new Color(255, 255, 255, 90));
			g.drawLine(0, originY * z, getWidth(), originY * z);
			g.setColor(Color.WHITE);
			int d = duration(i, speedBox.getSelectedIndex());
			g.drawString(String.format("Entry %d: $82:%04X, %s", i, record(i), d < 0 ? "duration unknown" : d + " frames"), 8, 16);
		}
	}
}
