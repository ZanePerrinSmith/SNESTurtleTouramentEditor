package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;

/** The game's text, edited in place (a string can get shorter or stay the same length, not longer). */
public final class TextPanel extends JPanel {

	private final EditorModel model;
	private List<Texts.Text> texts = List.of();
	private Rom shown;
	private final Rows rows = new Rows();
	private final JTable table = new JTable(rows);
	private final TableRowSorter<Rows> sorter = new TableRowSorter<>(rows);
	private final JTextField filter = new JTextField(20);
	private final JTextArea editor = new JTextArea(5, 40);
	private final JLabel room = new JLabel(" ");
	private final JButton apply = new JButton("Apply");

	public TextPanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;
		table.setRowSorter(sorter);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.getColumnModel().getColumn(0).setPreferredWidth(80);
		table.getColumnModel().getColumn(1).setPreferredWidth(70);
		table.getColumnModel().getColumn(2).setPreferredWidth(60);
		table.getColumnModel().getColumn(3).setPreferredWidth(700);
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
		top.add(new JLabel("Find "));
		top.add(filter);
		top.add(new JLabel("  Letters, digits, space , . ? ! ' and new lines; other codes as {XX}."));
		add(top, BorderLayout.NORTH);
		editor.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
		JPanel bottom = new JPanel(new BorderLayout());
		bottom.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
		bottom.add(new JScrollPane(editor), BorderLayout.CENTER);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
		buttons.add(apply);
		buttons.add(room);
		bottom.add(buttons, BorderLayout.SOUTH);
		JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), bottom);
		split.setResizeWeight(0.75);
		add(split, BorderLayout.CENTER);

		filter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
			public void insertUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
			public void removeUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
			public void changedUpdate(javax.swing.event.DocumentEvent e) { applyFilter(); }
		});
		table.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				load();
			}
		});
		editor.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
			public void insertUpdate(javax.swing.event.DocumentEvent e) { count(); }
			public void removeUpdate(javax.swing.event.DocumentEvent e) { count(); }
			public void changedUpdate(javax.swing.event.DocumentEvent e) { count(); }
		});
		apply.addActionListener(e -> applyEdit());
		model.addListener(this::refresh);
		refresh();
	}

	private void applyFilter() {
		String f = filter.getText().trim().toUpperCase();
		sorter.setRowFilter(f.isEmpty() ? null : new RowFilter<>() {
			@Override
			public boolean include(Entry<? extends Rows, ? extends Integer> e) {
				return e.getStringValue(3).toUpperCase().contains(f) || e.getStringValue(0).toUpperCase().contains(f);
			}
		});
	}

	private Texts.Text selected() {
		int v = table.getSelectedRow();
		return v < 0 ? null : texts.get(table.convertRowIndexToModel(v));
	}

	private void refresh() {
		if (model.rom() != shown) {
			shown = model.rom();
			texts = shown == null ? List.of() : Texts.scan(shown);
			rows.fireTableDataChanged();
			load();
		} else if (!texts.isEmpty()) {
			rows.fireTableRowsUpdated(0, texts.size() - 1);
		}
	}

	private void load() {
		Texts.Text t = selected();
		editor.setText(t == null ? "" : Texts.text(model.rom(), t));
		editor.setEnabled(t != null);
		apply.setEnabled(t != null);
		count();
	}

	private void count() {
		Texts.Text t = selected();
		if (t == null) {
			room.setText(" ");
			return;
		}
		try {
			int n = Texts.encode(editor.getText()).length;
			room.setText(n + " of " + t.room() + " bytes" + (n > t.room() ? " - too long" : ""));
		} catch (IllegalArgumentException ex) {
			room.setText(ex.getMessage());
		}
	}

	private void applyEdit() {
		Texts.Text t = selected();
		if (t == null) {
			return;
		}
		try {
			if (Texts.text(model.rom(), t).equals(editor.getText().replace("\r", "").toUpperCase())) {
				return;
			}
			Texts.encode(editor.getText());
			model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), t.offset(), t.room() + 1)));
			Texts.write(model.rom(), t, editor.getText());
			model.fireChanged();
		} catch (IllegalArgumentException ex) {
			room.setText(ex.getMessage());
		}
	}

	private final class Rows extends AbstractTableModel {
		private final String[] names = {"Address", "Position", "Room", "Text"};

		@Override
		public int getRowCount() {
			return texts.size();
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
			return c == 2 ? Integer.class : String.class;
		}

		@Override
		public Object getValueAt(int r, int c) {
			Texts.Text t = texts.get(r);
			return switch (c) {
				case 0 -> Rom.snesAddress(t.offset());
				case 1 -> t.hasPosition() ? String.format("$%04X", t.position()) : "";
				case 2 -> t.room();
				default -> Texts.text(model.rom(), t).replace("\n", " / ");
			};
		}
	}
}
