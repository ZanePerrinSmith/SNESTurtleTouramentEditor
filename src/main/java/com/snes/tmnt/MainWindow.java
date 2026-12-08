package com.snes.tmnt;

import javax.swing.AbstractAction;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Cursor;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.prefs.Preferences;

/** The editor window: menus, opening and saving the ROM, undo. */
public final class MainWindow extends JFrame {

	/** Its own node, so it doesn't share settings with the Turtles in Time editor (same package name). */
	private final Preferences prefs = Preferences.userRoot().node("SNESTurtleTournamentEditor");
	private final EditorModel model = new EditorModel();
	private final SpritePanel sprites = new SpritePanel(model);
	private final AnimationPanel animations = new AnimationPanel(model);
	private final StatsPanel stats = new StatsPanel(model);
	private final GamePanel game = new GamePanel(model);
	private final StagePanel stagesTab = new StagePanel(model);
	private final StreamsPanel streams = new StreamsPanel(model);
	private final TextPanel text = new TextPanel(model);
	private final TileSheetPanel tiles = new TileSheetPanel(model);
	private final JMenuItem undoItem = new JMenuItem("Undo");
	private final JMenuItem redoItem = new JMenuItem("Redo");

	public MainWindow() {
		super("Tournament Fighters editor");
		setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				if (confirmDiscard()) {
					dispose();
				}
			}
		});
		JTabbedPane tabs = new JTabbedPane();
		tabs.addTab("Fighter sprites", sprites);
		tabs.addTab("Animations", animations);
		tabs.addTab("Stats", stats);
		tabs.addTab("Game", game);
		tabs.addTab("Text", text);
		tabs.addTab("Stages", stagesTab);
		tabs.addTab("Graphics streams", streams);
		tabs.addTab("Tile sheet (ROM)", tiles);
		setContentPane(tabs);
		setJMenuBar(menus());
		model.addListener(this::refreshChrome);
		refreshChrome();
		setSize(1280, 860);
		setLocationRelativeTo(null);
	}

	private JMenuBar menus() {
		JMenuBar bar = new JMenuBar();
		JMenu file = new JMenu("File");
		file.add(item("Open ROM...", KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK), this::chooseAndOpen));
		file.add(item("Save", KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK), () -> save(null)));
		file.add(item("Save As...", null, this::saveAs));
		file.addSeparator();
		file.add(item("Exit", null, () -> {
			if (confirmDiscard()) {
				dispose();
			}
		}));
		JMenu edit = new JMenu("Edit");
		undoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK));
		undoItem.addActionListener(e -> model.undo());
		redoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK));
		redoItem.addActionListener(e -> model.redo());
		edit.add(undoItem);
		edit.add(redoItem);
		bar.add(file);
		bar.add(edit);
		return bar;
	}

	private static JMenuItem item(String name, KeyStroke key, Runnable action) {
		JMenuItem it = new JMenuItem(new AbstractAction(name) {
			@Override
			public void actionPerformed(ActionEvent e) {
				action.run();
			}
		});
		if (key != null) {
			it.setAccelerator(key);
		}
		return it;
	}

	private void refreshChrome() {
		Rom rom = model.rom();
		String name = rom == null || rom.path() == null ? "" : " - " + rom.path().getFileName();
		setTitle("Tournament Fighters editor" + name + (model.isDirty() ? " *" : ""));
		undoItem.setEnabled(model.canUndo());
		redoItem.setEnabled(model.canRedo());
	}

	public Path lastRom() {
		String p = prefs.get("lastRom", null);
		return p == null ? null : Path.of(p);
	}

	private void chooseAndOpen() {
		if (!confirmDiscard()) {
			return;
		}
		JFileChooser fc = chooser();
		if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
			openRom(fc.getSelectedFile().toPath());
		}
	}

	private JFileChooser chooser() {
		Path last = lastRom();
		JFileChooser fc = new JFileChooser(last == null ? null : last.getParent().toFile());
		fc.setFileFilter(new FileNameExtensionFilter("SNES ROM (*.sfc, *.smc)", "sfc", "smc"));
		return fc;
	}

	public void openRom(Path path) {
		setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
		try {
			Rom rom = Rom.load(path);
			if (!rom.internalTitle().startsWith("T.M.N.T.5")) {
				int r = JOptionPane.showConfirmDialog(this, "This doesn't look like Tournament Fighters (USA) (internal title \""
						+ rom.internalTitle() + "\"). Open it anyway?", "Open ROM", JOptionPane.YES_NO_OPTION);
				if (r != JOptionPane.YES_OPTION) {
					return;
				}
			}
			model.setRom(rom);
			prefs.put("lastRom", path.toAbsolutePath().toString());
		} catch (IOException | RuntimeException ex) {
			JOptionPane.showMessageDialog(this, "Couldn't open " + path + ":\n" + ex, "Open ROM", JOptionPane.ERROR_MESSAGE);
		} finally {
			setCursor(Cursor.getDefaultCursor());
		}
	}

	private void saveAs() {
		if (model.rom() == null) {
			return;
		}
		JFileChooser fc = chooser();
		if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
			Path p = fc.getSelectedFile().toPath();
			if (!p.getFileName().toString().contains(".")) {
				p = p.resolveSibling(p.getFileName() + ".sfc");
			}
			save(p);
		}
	}

	/** Writes edited graphics back into the ROM and saves it to {@code target} (null = the file it came from). */
	private boolean save(Path target) {
		Rom rom = model.rom();
		if (rom == null) {
			return true;
		}
		Path to = target != null ? target : rom.path();
		try {
			Graphics.WriteReport report = model.graphics().writeBack();
			rom.save(to);
			prefs.put("lastRom", to.toAbsolutePath().toString());
			if (!report.notes().isEmpty()) {
				JOptionPane.showMessageDialog(this, "Saved. Some edited graphics no longer fit in their old space:\n"
						+ String.join("\n", report.notes()), "Save", JOptionPane.INFORMATION_MESSAGE);
			}
			model.fireChanged();
			return true;
		} catch (IOException | RuntimeException ex) {
			JOptionPane.showMessageDialog(this, "Couldn't save " + to + ":\n" + ex, "Save", JOptionPane.ERROR_MESSAGE);
			return false;
		}
	}

	/** True if it's fine to throw away the current ROM (saved, unchanged, or the user said so). */
	private boolean confirmDiscard() {
		if (!model.isDirty()) {
			return true;
		}
		int r = JOptionPane.showConfirmDialog(this, "Save changes to " + model.rom().path().getFileName() + "?", "Unsaved changes",
				JOptionPane.YES_NO_CANCEL_OPTION);
		return r == JOptionPane.NO_OPTION || r == JOptionPane.YES_OPTION && save(null);
	}
}
