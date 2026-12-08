package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Every compressed graphics stream the game loads (fighters, title, menus, select screen, stages, portraits), shown
 * decompressed as tiles. Edits are recompressed when the ROM is saved, in place if they fit, otherwise moved to the
 * expanded ROM with every load list that names them repointed.
 */
public final class StreamsPanel extends JPanel {

	private final EditorModel model;
	private final List<Graphics.Stream> rows = new ArrayList<>();
	private final Table tableModel = new Table();
	private final JTable table = new JTable(tableModel);
	private final JLabel detail = new JLabel(" ");
	private Graphics.Stream selected;
	private final TileSheetPanel sheet;
	private Graphics shown;

	public StreamsPanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;
		sheet = new TileSheetPanel(model, () -> selected, false);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.setAutoCreateRowSorter(true);
		table.getColumnModel().getColumn(0).setPreferredWidth(80);
		table.getColumnModel().getColumn(4).setPreferredWidth(220);
		table.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				select();
			}
		});
		JScrollPane list = new JScrollPane(table);
		list.setPreferredSize(new Dimension(470, 400));
		JPanel right = new JPanel(new BorderLayout());
		detail.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
		right.add(detail, BorderLayout.NORTH);
		right.add(sheet, BorderLayout.CENTER);
		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, list, right);
		split.setDividerLocation(470);
		add(split, BorderLayout.CENTER);
		add(new JLabel("<html>Each row is one compressed stream named by a load list in bank $87. Fighter streams are "
				+ "chains of chunks (a 2-byte size, then tiles), so their tiles may start 2 bytes off a multiple of 32: use "
				+ "+1 byte to line them up. Changes are recompressed on save.</html>"), BorderLayout.SOUTH);
		model.addListener(this::refresh);
		refresh();
	}

	private void refresh() {
		Graphics g = model.graphics();
		if (g != shown) {
			shown = g;
			rows.clear();
			if (g != null) {
				rows.addAll(g.streams());
			}
			selected = null;
			tableModel.fireTableDataChanged();
			detail.setText(" ");
		} else if (!rows.isEmpty()) {
			tableModel.fireTableRowsUpdated(0, rows.size() - 1);
		}
		sheet.repaint();
	}

	private void select() {
		int v = table.getSelectedRow();
		selected = v < 0 ? null : rows.get(table.convertRowIndexToModel(v));
		if (selected != null) {
			detail.setText("<html>" + selected.describe() + ": " + selected.length() + " bytes decompressed, "
					+ selected.capacity() + " compressed. Loaded to " + selected.entries().stream()
					.map(e -> destination(e.dest())).distinct().collect(Collectors.joining(", "))
					+ " by the list entries at " + selected.entries().stream()
					.map(e -> Rom.snesAddress(e.fileOffset())).collect(Collectors.joining(", ")) + "."
					+ (selected.isPlanar() ? " Stored plane-split (header bit 15); shown as the game puts it in video memory." : "")
					+ "</html>");
			int stage = Stage.stageLoading(model.rom(), selected.address());
			if (stage >= 0) {
				sheet.chooseColours(stage, 0);
			} else if (!selected.users().isEmpty()) {
				sheet.chooseColours(selected.users().iterator().next(), 0);
			}
		}
		sheet.showOffset(0);
	}

	/** WRAM for 7-byte entries; video memory lists' 6-byte entries put the VRAM word in the last two of these bytes. */
	private static String destination(int dest) {
		int bank = dest >> 16;
		if (bank == 0x7E || bank == 0x7F) {
			return "WRAM " + Rom.hex24(dest);
		}
		return String.format("video memory (word $%04X)", dest >> 8 & 0xFFFF);
	}

	private final class Table extends AbstractTableModel {
		private final String[] names = {"Stream", "Size", "Packed", "Lists", "Used by"};

		@Override
		public int getRowCount() {
			return rows.size();
		}

		@Override
		public int getColumnCount() {
			return names.length;
		}

		@Override
		public String getColumnName(int c) {
			return names[c];
		}

		@Override
		public Class<?> getColumnClass(int c) {
			return c == 1 || c == 2 || c == 3 ? Integer.class : String.class;
		}

		@Override
		public Object getValueAt(int r, int c) {
			Graphics.Stream s = rows.get(r);
			return switch (c) {
				case 0 -> Rom.hex24(s.address()) + (s.isDirty() ? " *" : "");
				case 1 -> s.length();
				case 2 -> s.capacity();
				case 3 -> s.entries().size();
				default -> s.users().isEmpty() ? "" : s.users().stream().map(Fighter::toString).collect(Collectors.joining(", "));
			};
		}
	}
}
