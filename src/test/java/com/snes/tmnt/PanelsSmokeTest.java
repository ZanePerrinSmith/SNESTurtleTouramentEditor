package com.snes.tmnt;

import org.junit.jupiter.api.Test;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Builds every tab on the real ROM (headless, no window), walks through fighters and selections, paints everything and
 * makes and undoes an edit, so exceptions in the panel code show up. Needs -Dtmnt.rom like {@link RomDataTest}.
 */
class PanelsSmokeTest {

	@Test
	void everyTabBuildsPaintsAndEdits() throws Exception {
		String p = System.getProperty("tmnt.rom");
		assumeTrue(p != null && Files.isRegularFile(Path.of(p)), "set -Dtmnt.rom to the Tournament Fighters (USA) ROM");
		System.setProperty("java.awt.headless", "true");
		Throwable[] failure = new Throwable[1];
		SwingUtilities.invokeAndWait(() -> {
			try {
				run(Rom.of(java.util.Arrays.copyOf(Files.readAllBytes(Path.of(p)), 0x200000)));
			} catch (Throwable t) {
				failure[0] = t;
			}
		});
		if (failure[0] != null) {
			throw new AssertionError(failure[0]);
		}
	}

	private static void run(Rom rom) {
		EditorModel model = new EditorModel();
		List<JComponent> tabs = List.of(new SpritePanel(model), new AnimationPanel(model), new StatsPanel(model),
				new GamePanel(model), new TextPanel(model), new StagePanel(model), new StreamsPanel(model),
				new TileSheetPanel(model));
		model.setRom(rom);
		for (JComponent tab : tabs) {
			tab.setSize(1280, 800);
			layout(tab);
			paint(tab);
			// every fighter / stage in the first combo box, the first rows of every list and table
			for (JComboBox<?> box : all(tab, JComboBox.class)) {
				for (int i = 0; i < Math.min(box.getItemCount(), 12); i++) {
					box.setSelectedIndex(i);
				}
			}
			for (JList<?> list : all(tab, JList.class)) {
				if (list.getModel().getSize() > 0) {
					list.setSelectedIndex(Math.min(3, list.getModel().getSize() - 1));
				}
			}
			for (JTable t : all(tab, JTable.class)) {
				if (t.getRowCount() > 0) {
					t.setRowSelectionInterval(0, 0);
				}
			}
			layout(tab);
			paint(tab);
		}
		// An edit through the Stats table (damage of the selected fighter's first record), then undo.
		JTable attacks = all(tabs.get(2), JTable.class).get(1);
		int before = (Integer) attacks.getValueAt(0, 1);
		attacks.setValueAt(before == 1 ? 2 : 1, 0, 1);
		assertTrue(model.canUndo());
		assertTrue(rom.isDirty());
		paint(tabs.get(2));
		model.undo();
		assertEquals(before, attacks.getValueAt(0, 1));
		// A speed edit to the same value makes no undo step. It used to take one and undo it, which replaced the redo
		// history with a step that changed nothing.
		JTable speeds = all(tabs.get(2), JTable.class).get(0);
		speeds.setValueAt(speeds.getValueAt(0, 1), 0, 1);
		assertFalse(model.canUndo());
		model.redo();
		assertEquals(before == 1 ? 2 : 1, attacks.getValueAt(0, 1), "redo still brings the damage edit back");
		for (JComponent tab : tabs) {
			paint(tab);
		}
	}

	private static void layout(Container c) {
		c.doLayout();
		for (Component k : c.getComponents()) {
			if (k instanceof Container kc) {
				layout(kc);
			}
		}
	}

	private static void paint(JComponent c) {
		BufferedImage img = new BufferedImage(1280, 800, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = img.createGraphics();
		c.paint(g);
		g.dispose();
	}

	private static <T> List<T> all(Container c, Class<T> type) {
		List<T> out = new ArrayList<>();
		for (Component k : c.getComponents()) {
			if (type.isInstance(k)) {
				out.add(type.cast(k));
			}
			if (k instanceof Container kc) {
				out.addAll(all(kc, type));
			}
		}
		return out;
	}
}
