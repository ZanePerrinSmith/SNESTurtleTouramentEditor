package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** The stats tab: a fighter's walking speeds and attack boxes (damage). */
public final class StatsPanel extends JPanel {

	/** The game speed option (RAM $194A), numbered as on the Animations tab. */
	private static final String[] SETTINGS = {"Game speed 0 (default)", "Game speed 1", "Game speed 2", "Game speed 3"};
	private static final String[] ATTACK_COLUMNS = {"Record", "Damage", "Width", "Height", "X offset", "Y offset",
			"Byte 4", "Byte 5", "Byte 7", "Byte 8", "Byte 9", "Notes"};
	/** Column to record byte. */
	private static final int[] BYTE_OF_COLUMN = {-1, 6, 0, 1, 2, 3, 4, 5, 7, 8, 9, -1};

	private final EditorModel model;
	private final JComboBox<Fighter> fighterBox = new JComboBox<>(Fighter.values());
	private final SpeedModel speeds = new SpeedModel();
	private final AttackModel attacks = new AttackModel();
	private List<FighterStats.Attack> list = List.of();
	private final JTable attackTable = new JTable(attacks);
	private final HitBoxPreview preview;

	public StatsPanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;

		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		bar.add(new JLabel("Fighter "));
		fighterBox.setMaximumSize(fighterBox.getPreferredSize());
		bar.add(fighterBox);
		add(bar, BorderLayout.NORTH);

		JTable speedTable = new JTable(speeds);
		speedTable.setRowHeight(22);
		JPanel top = new JPanel(new BorderLayout());
		top.setBorder(BorderFactory.createTitledBorder("Walking speed (pixels per frame)"));
		JScrollPane ss = new JScrollPane(speedTable);
		ss.setPreferredSize(new Dimension(600, 3 * 22 + 6));
		top.add(ss, BorderLayout.CENTER);
		top.add(new JLabel("<html>Four values per direction, one for each game speed setting in the options. "
				+ "The game's own values are multiples of 1/256.</html>"), BorderLayout.SOUTH);

		preview = new HitBoxPreview(model, this::fighter, () -> {
			if (!list.isEmpty()) {
				attacks.fireTableRowsUpdated(0, list.size() - 1);
			}
		});
		attackTable.setRowHeight(20);
		attackTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		attackTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				showSelected();
			}
		});
		attackTable.getColumnModel().getColumn(0).setPreferredWidth(80);
		attackTable.getColumnModel().getColumn(0).setMinWidth(76);
		attackTable.getColumnModel().getColumn(ATTACK_COLUMNS.length - 1).setPreferredWidth(320);
		// Grey for records not seen in use, the damage column in red-brown. Integer columns get their own renderer from
		// JTable, so the same one is installed for both classes (numbers right-aligned).
		DefaultTableCellRenderer rowColours = new DefaultTableCellRenderer() {
			@Override
			public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
				Component c = super.getTableCellRendererComponent(t, v, sel, focus, row, col);
				setHorizontalAlignment(v instanceof Number ? RIGHT : LEFT);
				if (!sel) {
					FighterStats.Attack a = list.get(t.convertRowIndexToModel(row));
					c.setForeground(!a.seen() ? Color.GRAY : col == 1 ? new Color(0xB0, 0x30, 0x00) : t.getForeground());
				}
				return c;
			}
		};
		attackTable.setDefaultRenderer(Object.class, rowColours);
		attackTable.setDefaultRenderer(Integer.class, rowColours);
		JPanel mid = new JPanel(new BorderLayout());
		mid.setBorder(BorderFactory.createTitledBorder("Attack boxes"));
		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(attackTable), preview);
		split.setResizeWeight(0.6);
		split.setDividerLocation(700);
		mid.add(split, BorderLayout.CENTER);
		mid.add(new JLabel("<html>Each row is one hit box an attack creates. Damage comes off the victim's health "
				+ "(96 at the start of a round; damage is halved when the victim is below 24). A box that stays out "
				+ "decays toward half its damage. Width and height are half sizes: the box reaches that far to each "
				+ "side of its centre, which sits X offset pixels in front of the fighter and Y offset pixels up. Pick a row "
				+ "to see the box (red) over the frame the game showed with it, with that frame's hurt boxes (green, "
				+ "where it can be hit), and drag any of them to change it. Bytes 4, 5, 7-9 aren't decoded yet (5 picks hit-stun/pushback by game speed). Grey rows sit in "
				+ "the fighter's block but weren't seen in use while testing.</html>"), BorderLayout.SOUTH);

		JPanel center = new JPanel(new BorderLayout());
		center.add(top, BorderLayout.NORTH);
		center.add(mid, BorderLayout.CENTER);
		add(center, BorderLayout.CENTER);

		fighterBox.addActionListener(e -> reload());
		reload();
		model.addListener(this::refresh);
	}

	private Fighter fighter() {
		return (Fighter) fighterBox.getSelectedItem();
	}

	private void reload() {
		list = FighterStats.attacks(fighter());
		speeds.fireTableDataChanged();
		attacks.fireTableDataChanged();
		showSelected();
	}

	private void showSelected() {
		int v = attackTable.getSelectedRow();
		preview.show(v < 0 || model.rom() == null ? null : list.get(v));
	}

	private Rom shown;

	private void refresh() {
		if (model.rom() != shown) {
			shown = model.rom();
			reload();
			return;
		}
		speeds.fireTableRowsUpdated(0, 1);
		if (!list.isEmpty()) {
			attacks.fireTableRowsUpdated(0, list.size() - 1);
		}
		preview.refresh();
	}

	/** Writes one byte with an undo step, then tells everyone. */
	private void writeByte(int off, int v) {
		Rom rom = model.rom();
		if ((rom.u8(off)) == (v & 0xFF)) {
			return;
		}
		model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), off, 1)));
		rom.put8(off, v);
		model.fireChanged();
	}

	private final class SpeedModel extends AbstractTableModel {
		@Override
		public int getRowCount() {
			return model.rom() == null ? 0 : 2;
		}

		@Override
		public int getColumnCount() {
			return 1 + FighterStats.SPEED_SETTINGS;
		}

		@Override
		public String getColumnName(int c) {
			return c == 0 ? "" : SETTINGS[c - 1];
		}

		@Override
		public Class<?> getColumnClass(int c) {
			return c == 0 ? String.class : Double.class;
		}

		@Override
		public boolean isCellEditable(int r, int c) {
			return c > 0;
		}

		@Override
		public Object getValueAt(int r, int c) {
			if (c == 0) {
				return r == 0 ? "Forward" : "Backward";
			}
			return FighterStats.speed(model.rom(), fighter(), r == 0, c - 1);
		}

		@Override
		public void setValueAt(Object v, int r, int c) {
			if (!(v instanceof Double d) || d < 0 || d > 16) {
				return;
			}
			int off = FighterStats.speedOffset(fighter(), r == 0, c - 1);
			EditorModel.Range before = EditorModel.range(model.graphics().romStore(), off, 2);
			FighterStats.setSpeed(model.rom(), fighter(), r == 0, c - 1, d);
			if (model.rom().u16(off) != (before.bytes()[0] & 0xFF | (before.bytes()[1] & 0xFF) << 8)) {
				model.snapshot(List.of(before));
				model.fireChanged();
			}
		}
	}

	private final class AttackModel extends AbstractTableModel {
		@Override
		public int getRowCount() {
			return model.rom() == null ? 0 : list.size();
		}

		@Override
		public int getColumnCount() {
			return ATTACK_COLUMNS.length;
		}

		@Override
		public String getColumnName(int c) {
			return ATTACK_COLUMNS[c];
		}

		@Override
		public Class<?> getColumnClass(int c) {
			return c == 0 || c == ATTACK_COLUMNS.length - 1 ? String.class : Integer.class;
		}

		@Override
		public boolean isCellEditable(int r, int c) {
			return BYTE_OF_COLUMN[c] >= 0;
		}

		@Override
		public Object getValueAt(int r, int c) {
			FighterStats.Attack a = list.get(r);
			if (c == 0) {
				return a.label();
			}
			if (c == ATTACK_COLUMNS.length - 1) {
				Set<Fighter> others = a.users().stream().filter(f -> f != fighter()).collect(Collectors.toSet());
				String s = others.isEmpty() ? "" : "Also used by " + others.stream().sorted().map(Fighter::label).collect(Collectors.joining(", ")) + ". ";
				return s + (a.seen() ? "" : "Not seen in use.");
			}
			int v = model.rom().u8(a.fileOffset() + BYTE_OF_COLUMN[c]);
			return BYTE_OF_COLUMN[c] == 2 ? (int) (byte) v : v;
		}

		@Override
		public void setValueAt(Object v, int r, int c) {
			if (!(v instanceof Integer i)) {
				return;
			}
			int b = BYTE_OF_COLUMN[c];
			int min = b == 2 ? -128 : 0, max = b == 2 ? 127 : 255;
			if (b == 6) {
				min = 0;
				max = 96;
			}
			if (i < min || i > max) {
				return;
			}
			writeByte(list.get(r).fileOffset() + b, i);
		}
	}
}
