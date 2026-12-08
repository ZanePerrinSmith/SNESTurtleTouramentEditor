package com.snes.tmnt;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;

/** Game-wide settings: starting health and code patches such as the bosses in VS mode. */
public final class GamePanel extends JPanel {

	private final EditorModel model;
	private final JCheckBox bosses = new JCheckBox("Rat King and Karai selectable in VS mode");
	private final JLabel bossNote = new JLabel();
	private final javax.swing.JSpinner health = new javax.swing.JSpinner(new javax.swing.SpinnerNumberModel(96, 1, 255, 1));
	private boolean updating;

	public GamePanel(EditorModel model) {
		super(new BorderLayout());
		this.model = model;
		JPanel box = new JPanel();
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		JPanel patches = new JPanel();
		patches.setLayout(new BoxLayout(patches, BoxLayout.Y_AXIS));
		patches.setBorder(BorderFactory.createTitledBorder("Patches"));
		patches.add(bosses);
		patches.add(new JLabel("<html><body style='width:520px'>The same as entering the code on controller 2 (X, Up, Y, Left, B, "
				+ "Down, A, Right, X, Up), but on from power-on: on the VS select screen, press Left from Leonardo to reach "
				+ "Karai and Rat King. Changes 2 bytes ($83:B40D and $86:A19C).</body></html>"));
		patches.add(bossNote);
		for (Component c : patches.getComponents()) {
			((javax.swing.JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
		}
		patches.setAlignmentX(Component.LEFT_ALIGNMENT);
		box.add(patches);
		JPanel fighters = new JPanel();
		fighters.setLayout(new BoxLayout(fighters, BoxLayout.Y_AXIS));
		fighters.setBorder(BorderFactory.createTitledBorder("Fighters"));
		JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT));
		row.add(new JLabel("Starting health (every fighter):"));
		row.add(health);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		fighters.add(row);
		JLabel hnote = new JLabel("<html><body style='width:520px'>The game uses 96. The health bar is 96 units long: less starts "
				+ "partly empty, more shows full until health drops below 96. Damage is halved below 24. Walking speeds and "
				+ "attack damage are on the Stats tab.</body></html>");
		hnote.setAlignmentX(Component.LEFT_ALIGNMENT);
		fighters.add(hnote);
		fighters.setAlignmentX(Component.LEFT_ALIGNMENT);
		box.add(fighters);
		box.add(Box.createVerticalGlue());
		add(box, BorderLayout.NORTH);

		bosses.addActionListener(e -> {
			if (updating || model.rom() == null) {
				return;
			}
			List<EditorModel.Range> ranges = new ArrayList<>();
			for (int o : GamePatches.bossPatchOffsets()) {
				ranges.add(EditorModel.range(model.graphics().romStore(), o, 1));
			}
			model.snapshot(ranges);
			GamePatches.setBossesUnlocked(model.rom(), bosses.isSelected());
			model.fireChanged();
		});
		health.addChangeListener(e -> {
			if (updating || model.rom() == null || GamePatches.startHealth(model.rom()) < 0) {
				return;
			}
			int v = (Integer) health.getValue();
			if (v == GamePatches.startHealth(model.rom())) {
				return;
			}
			model.snapshot(List.of(EditorModel.range(model.graphics().romStore(), GamePatches.startHealthOffset(), 1)));
			GamePatches.setStartHealth(model.rom(), v);
			model.fireChanged();
		});
		model.addListener(this::refresh);
		refresh();
	}

	private void refresh() {
		updating = true;
		Boolean on = model.rom() == null ? null : GamePatches.bossesUnlocked(model.rom());
		bosses.setEnabled(on != null);
		bosses.setSelected(Boolean.TRUE.equals(on));
		int h = model.rom() == null ? -1 : GamePatches.startHealth(model.rom());
		health.setEnabled(h > 0);
		if (h > 0) {
			health.setValue(h);
		}
		bossNote.setText(model.rom() != null && on == null ? "These bytes differ from the USA ROM, so the patch is off-limits." : " ");
		updating = false;
	}
}
