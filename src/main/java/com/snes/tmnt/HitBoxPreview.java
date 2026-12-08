package com.snes.tmnt;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToolBar;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Supplier;

/**
 * Draws one attack box (red) and the hurt boxes traced with the frame (green) over a fighter frame, the way the game
 * places them: a box is centred at the fighter's origin plus (x offset forward, y offset up) and reaches half width /
 * half height to each side ($85:E2EA places both kinds, $84:86BA tests overlap). Every box is 4 ROM bytes (half width,
 * half height, x offset, y offset). Drag inside a box to move it, drag its edge (or right-drag on it) to resize.
 */
final class HitBoxPreview extends JPanel {

	private static final int SCALE = 2;
	private static final int EDGE = 5;

	private final EditorModel model;
	private final Supplier<Fighter> fighter;
	private final Runnable edited;
	private final JComboBox<FrameChoice> frameBox = new JComboBox<>();
	private final JCheckBox faceLeft = new JCheckBox("Facing left");
	private final JCheckBox showHurt = new JCheckBox("Hurt boxes", true);
	private final JLabel info = new JLabel(" ");
	private final Canvas canvas = new Canvas();
	private FighterStats.Attack attack;
	private boolean filling;

	/** A frame in the chooser; {@code traced} marks the one the game showed with this box. */
	private record FrameChoice(FrameCatalog.Frame frame, boolean traced) {
		@Override
		public String toString() {
			return String.format("Frame $%04X", frame.address() & 0xFFFF) + (traced ? " (shown with this box)" : "");
		}
	}

	HitBoxPreview(EditorModel model, Supplier<Fighter> fighter, Runnable edited) {
		super(new BorderLayout());
		this.model = model;
		this.fighter = fighter;
		this.edited = edited;
		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		frameBox.setMaximumSize(new Dimension(260, 28));
		bar.add(frameBox);
		bar.add(faceLeft);
		bar.add(showHurt);
		add(bar, BorderLayout.NORTH);
		add(canvas, BorderLayout.CENTER);
		add(info, BorderLayout.SOUTH);
		frameBox.addActionListener(e -> {
			if (!filling) {
				canvas.image = null;
				canvas.repaint();
			}
		});
		faceLeft.addActionListener(e -> canvas.repaint());
		showHurt.addActionListener(e -> canvas.repaint());
	}

	/** Shows {@code a} (or nothing), switching to the frame traced with it if there is one. */
	void show(FighterStats.Attack a) {
		attack = a;
		filling = true;
		try {
			FrameChoice keep = (FrameChoice) frameBox.getSelectedItem();
			frameBox.removeAllItems();
			FrameCatalog cat = model.graphics() == null ? null : model.catalog(fighter.get());
			if (cat != null) {
				int traced = a == null ? -1 : FighterStats.tracedFrame(fighter.get(), a.address());
				FrameChoice tracedChoice = null, kept = null;
				for (FrameCatalog.Frame f : cat.frames()) {
					FrameChoice c = new FrameChoice(f, (f.address() & 0xFFFF) == traced);
					frameBox.addItem(c);
					if (c.traced()) {
						tracedChoice = c;
					}
					if (keep != null && keep.frame().address() == f.address()) {
						kept = c;
					}
				}
				FrameChoice pick = tracedChoice != null ? tracedChoice : kept;
				if (pick != null) {
					frameBox.setSelectedItem(pick);
				}
			}
		} finally {
			filling = false;
		}
		canvas.image = null;
		canvas.repaint();
	}

	/** The ROM or graphics changed: redraw from them. */
	void refresh() {
		canvas.image = null;
		canvas.repaint();
	}

	/** The traced hurt-box list (16-bit, bank $82) of the frame shown, or -1. */
	private int hurtList() {
		FrameChoice c = (FrameChoice) frameBox.getSelectedItem();
		return c == null ? -1 : HurtBoxes.tracedList(fighter.get(), c.frame().address());
	}

	/** File offsets of the boxes drawn, the attack box first. */
	private List<Integer> targets() {
		List<Integer> out = new java.util.ArrayList<>();
		if (model.rom() == null) {
			return out;
		}
		if (attack != null) {
			out.add(attack.fileOffset());
		}
		int list = hurtList();
		if (showHurt.isSelected() && list >= 0) {
			for (HurtBoxes.Box b : HurtBoxes.boxes(model.rom(), list)) {
				out.add(b.fileOffset());
			}
		}
		return out;
	}

	private int u8(int off) {
		return model.rom().u8(off);
	}

	private final class Canvas extends JPanel {
		private BufferedImage image;
		private int imageOriginX, imageOriginY;
		/** Drag state: 0 none, 1 move, 2 resize; which sizes the resize changes; values at press. */
		private int mode, pressX, pressY, startXo, startYo, dragOff;
		private boolean sizeW, sizeH;
		private List<EditorModel.Range> before;

		Canvas() {
			setBackground(new Color(0x30, 0x30, 0x38));
			setPreferredSize(new Dimension(360, 300));
			MouseAdapter m = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					press(e);
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					drag(e);
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					release();
				}

				@Override
				public void mouseMoved(MouseEvent e) {
					int[] hit = hit(e.getX(), e.getY());
					setCursor(Cursor.getPredefinedCursor(hit == null ? Cursor.DEFAULT_CURSOR
							: hit[0] == 1 ? Cursor.MOVE_CURSOR : hit[1] == 1 && hit[2] == 1 ? Cursor.SE_RESIZE_CURSOR
							: hit[1] == 1 ? Cursor.E_RESIZE_CURSOR : Cursor.S_RESIZE_CURSOR));
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		private int originX() {
			return getWidth() / 2;
		}

		private int originY() {
			return getHeight() - 40;
		}

		private int facing() {
			return faceLeft.isSelected() ? -1 : 1;
		}

		/** The box whose bytes start at {@code off}, on screen: centre x, centre y, half width, half height. */
		private int[] box(int off) {
			int xo = (byte) u8(off + 2), yo = u8(off + 3);
			return new int[]{originX() + facing() * xo * SCALE, originY() - yo * SCALE, u8(off) * SCALE, u8(off + 1) * SCALE};
		}

		/**
		 * The box under (x, y): {1,0,0,off} inside, {2,w,h,off} on an edge (which sizes it changes), or null. Edges win
		 * over insides, and the attack box over hurt boxes.
		 */
		private int[] hit(int x, int y) {
			int[] inside = null;
			for (int off : targets()) {
				int[] b = box(off);
				int dx = Math.abs(x - b[0]), dy = Math.abs(y - b[1]);
				boolean nearW = Math.abs(dx - b[2]) <= EDGE && dy <= b[3] + EDGE;
				boolean nearH = Math.abs(dy - b[3]) <= EDGE && dx <= b[2] + EDGE;
				if (nearW || nearH) {
					return new int[]{2, nearW ? 1 : 0, nearH ? 1 : 0, off};
				}
				if (inside == null && dx < b[2] && dy < b[3]) {
					inside = new int[]{1, 0, 0, off};
				}
			}
			return inside;
		}

		private void press(MouseEvent e) {
			int[] h = hit(e.getX(), e.getY());
			if (javax.swing.SwingUtilities.isRightMouseButton(e)) {
				int off = h != null ? h[3] : attack != null && model.rom() != null ? attack.fileOffset() : -1;
				h = off < 0 ? null : new int[]{2, 1, 1, off};
			}
			if (h == null) {
				return;
			}
			mode = h[0];
			sizeW = h[1] == 1;
			sizeH = h[2] == 1;
			dragOff = h[3];
			pressX = e.getX();
			pressY = e.getY();
			startXo = (byte) u8(dragOff + 2);
			startYo = u8(dragOff + 3);
			before = List.of(EditorModel.range(model.graphics().romStore(), dragOff, 4));
			drag(e);
		}

		private void drag(MouseEvent e) {
			if (mode == 0) {
				return;
			}
			Rom rom = model.rom();
			int off = dragOff;
			if (mode == 1) {
				int xo = clamp(startXo + Math.round((float) (e.getX() - pressX) * facing() / SCALE), -128, 127);
				int yo = clamp(startYo - Math.round((float) (e.getY() - pressY) / SCALE), 0, 255);
				rom.put8(off + 2, xo);
				rom.put8(off + 3, yo);
			} else {
				int[] b = box(off);
				// a hurt box of half width 0 would end its list early, so sizes stay 1 or more
				if (sizeW) {
					rom.put8(off, clamp(Math.round((float) Math.abs(e.getX() - b[0]) / SCALE), 1, 255));
				}
				if (sizeH) {
					rom.put8(off + 1, clamp(Math.round((float) Math.abs(e.getY() - b[1]) / SCALE), 1, 255));
				}
			}
			edited.run();
			repaint();
		}

		private void release() {
			if (mode == 0) {
				return;
			}
			mode = 0;
			EditorModel.Range r = before.get(0);
			byte[] now = java.util.Arrays.copyOfRange(r.store().bytes(), r.offset(), r.offset() + 4);
			if (!java.util.Arrays.equals(now, r.bytes())) {
				model.snapshot(before);
				model.fireChanged();
			}
		}

		private static int clamp(int v, int lo, int hi) {
			return Math.max(lo, Math.min(hi, v));
		}

		private void compose() {
			FrameChoice c = (FrameChoice) frameBox.getSelectedItem();
			if (c == null || model.graphics() == null) {
				image = null;
				return;
			}
			Fighter f = fighter.get();
			// refreshed: pieces moved on the Fighter sprites tab show here too
			FrameImage im = FrameImage.compose(model.graphics(), f, c.frame().refreshed(model.rom()));
			image = new BufferedImage(Math.max(1, im.width), Math.max(1, im.height), BufferedImage.TYPE_INT_ARGB);
			Palette[] pals = new Palette[8];
			for (int y = 0; y < im.height; y++) {
				for (int x = 0; x < im.width; x++) {
					int k = y * im.width + x;
					if (im.color[k] > 0) {
						int p = im.palette[k] & 7;
						if (pals[p] == null) {
							pals[p] = f.piecePalette(model.rom(), p);
						}
						image.setRGB(x, y, 0xFF000000 | pals[p].rgb(im.color[k]));
					}
				}
			}
			imageOriginX = im.originX;
			imageOriginY = im.originY;
		}

		private void drawBox(Graphics2D g, int off, Color c) {
			int[] b = box(off);
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
			g.fillRect(b[0] - b[2], b[1] - b[3], b[2] * 2, b[3] * 2);
			g.setColor(c);
			g.setStroke(new BasicStroke(2));
			g.drawRect(b[0] - b[2], b[1] - b[3], b[2] * 2, b[3] * 2);
			g.fillOval(b[0] - 3, b[1] - 3, 7, 7);
		}

		@Override
		protected void paintComponent(java.awt.Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0;
			if (model.rom() == null) {
				return;
			}
			if (image == null) {
				compose();
			}
			int ox = originX(), oy = originY();
			g.setColor(new Color(0x50, 0x50, 0x58));
			g.drawLine(0, oy, getWidth(), oy);
			if (image != null) {
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				int w = image.getWidth() * SCALE, h = image.getHeight() * SCALE;
				int x = ox - imageOriginX * SCALE * facing(), y = oy - imageOriginY * SCALE;
				// a destination drawn right to left mirrors the frame
				g.drawImage(image, x, y, x + w * facing(), y + h, 0, 0, image.getWidth(), image.getHeight(), null);
			}
			g.setColor(Color.YELLOW);
			g.fillRect(ox - 2, oy - 2, 5, 5);
			int list = hurtList();
			String hurt;
			if (list < 0) {
				hurt = "No hurt boxes were traced with this frame.";
			} else {
				List<Integer> t = targets();
				for (int k = attack == null ? 0 : 1; k < t.size(); k++) {
					drawBox(g, t.get(k), new Color(60, 220, 90));
				}
				int n = HurtBoxes.framesUsing(fighter.get(), list);
				hurt = String.format("Hurt boxes (green): list $82:%04X, %d box%s%s.", list,
						HurtBoxes.boxes(model.rom(), list).size(), HurtBoxes.boxes(model.rom(), list).size() == 1 ? "" : "es",
						n > 1 ? ", traced with " + n + " frames of this fighter: an edit changes them all" : "");
			}
			if (attack == null) {
				info.setText("<html>Pick an attack box in the table. " + hurt + "</html>");
				return;
			}
			int a = attack.fileOffset();
			drawBox(g, a, new Color(255, 60, 60));
			info.setText(String.format("<html>%s: damage %d, box %d×%d pixels, centre %d forward and %d up from the "
							+ "fighter's origin (yellow). %s Drag inside a box to move it, drag an edge or right-drag to "
							+ "resize.</html>",
					attack.label(), u8(a + 6), u8(a) * 2, u8(a + 1) * 2, (int) (byte) u8(a + 2), u8(a + 3), hurt));
		}
	}
}
