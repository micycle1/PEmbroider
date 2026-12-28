package processing.embroider;

import java.io.File;
import java.util.ArrayList;

import processing.core.PApplet;
import processing.core.PVector;

/**
 * Interactive demo of PEmbroider's hatch modes, run from plain Java rather than
 * the Processing editor.
 * <ul>
 * <li>UP / DOWN: hatch spacing</li>
 * <li>LEFT / RIGHT: hatch angle</li>
 * <li>T: switch between the thread path and an impression of the sewn thread</li>
 * <li>S: show or hide individual stitches</li>
 * <li>R: show or hide travel moves between runs of stitches</li>
 * <li>O: optimize the stitch path (slow)</li>
 * <li>E: optimize, then export to PEmbroiderDemo.dst</li>
 * </ul>
 */
public class PEmbroiderDemo extends PApplet {

	private static final int CANVAS_WIDTH = 1600;
	private static final int CANVAS_HEIGHT = 900;
	private static final int FOOTER = 40;
	private static final int COLUMNS = 3;
	private static final int ROWS = 2;
	private static final float CELL_WIDTH = CANVAS_WIDTH / (float) COLUMNS;
	private static final float CELL_HEIGHT = (CANVAS_HEIGHT - FOOTER) / (float) ROWS;
	private static final float LABEL_HEIGHT = 30;
	private static final float DIAMETER = min(CELL_WIDTH, CELL_HEIGHT - LABEL_HEIGHT) - 40;
	/** Typical (40 wt) embroidery thread is about 0.4mm wide; one unit is 0.1mm. */
	private static final float THREAD_WIDTH = 4;

	private static final String[] NAMES = { "PARALLEL", "CROSS", "CONCENTRIC", "SPIRAL", "PERLIN", "SATIN" };
	private static final int[] MODES = { PEmbroiderGraphics.PARALLEL, PEmbroiderGraphics.CROSS, PEmbroiderGraphics.CONCENTRIC,
			PEmbroiderGraphics.SPIRAL, PEmbroiderGraphics.PERLIN, PEmbroiderGraphics.SATIN };
	private static final int[][] COLORS = { { 200, 40, 60 }, { 230, 120, 20 }, { 40, 140, 80 }, { 30, 100, 190 }, { 120, 60, 170 },
			{ 20, 20, 20 } };

	private PEmbroiderGraphics embroidery;
	private float spacing = 6;
	private float angle = 45;
	private boolean threadView = false;
	private boolean showStitches = false;
	private boolean showTravel = false;
	private String status = "";
	private boolean changed = true; // the display is out of date
	private boolean needsStitching = true; // the design is out of date

	public static void main(String[] args) {
		System.setProperty("sun.java2d.uiScale", "1");
		PApplet.main(PEmbroiderDemo.class);
	}

	@Override
	public void settings() {
		size(CANVAS_WIDTH, CANVAS_HEIGHT);
		pixelDensity(1);
	}

	@Override
	public void setup() {
		windowTitle("PEmbroider demo");
		textAlign(CENTER, CENTER);
		embroidery = new PEmbroiderGraphics(this, width, height);
	}

	/** Rebuilds the design if the settings have changed since it was last built. */
	private void stitch() {
		if (!needsStitching) {
			return;
		}
		needsStitching = false;
		embroidery.beginDraw();
		embroidery.clear();
		embroidery.noStroke();
		embroidery.hatchSpacing(spacing);
		embroidery.hatchAngleDeg(angle);
		for (int i = 0; i < MODES.length; i++) {
			embroidery.fill(COLORS[i][0], COLORS[i][1], COLORS[i][2]);
			embroidery.hatchMode(MODES[i]);
			embroidery.circle(cellX(i), cellY(i), DIAMETER);
		}
		status = "";
	}

	@Override
	public void draw() {
		if (!changed) {
			return;
		}
		changed = false;
		stitch();

		if (threadView) {
			background(236, 230, 218); // fabric
			drawThread();
		} else {
			background(255);
			embroidery.visualize(true, showStitches, showTravel);
		}

		noStroke();
		fill(0);
		textSize(14);
		for (int i = 0; i < NAMES.length; i++) {
			text(NAMES[i], cellX(i), cellY(i) + DIAMETER / 2 + 15);
		}
		textSize(12);
		text(String.format("spacing %.1f mm (up/down)   angle %.0f (left/right)   %s", spacing / 10, angle, status), width / 2f, height - 30);
		text("thread view (T)   stitches (S)   travel moves (R)   optimize (O)   export (E)", width / 2f, height - 12);
	}

	/**
	 * Draws every stitch at the width of real thread, in sewing order, shaded to
	 * look rounded. It doesn't model how the fabric stretches or puckers.
	 */
	private void drawThread() {
		for (int i = 0; i < embroidery.polylines.size(); i++) {
			ArrayList<PVector> run = embroidery.polylines.get(i);
			int color = embroidery.colors.get(i);
			int shadow = lerpColor(color, color(0), 0.45f);
			int highlight = lerpColor(color, color(255), 0.45f);
			for (int j = 1; j < run.size(); j++) {
				PVector a = run.get(j - 1);
				PVector b = run.get(j);
				threadLine(a, b, shadow, THREAD_WIDTH);
				threadLine(a, b, color, THREAD_WIDTH * 0.7f);
				threadLine(a, b, highlight, THREAD_WIDTH * 0.2f);
			}
		}
		if (showTravel) {
			PVector end = null;
			for (ArrayList<PVector> run : embroidery.polylines) {
				if (run.isEmpty()) {
					continue;
				}
				if (end != null) {
					threadLine(end, run.get(0), color(255, 0, 0), 1);
				}
				end = run.get(run.size() - 1);
			}
		}
		if (showStitches) {
			noStroke();
			fill(0);
			for (ArrayList<PVector> run : embroidery.polylines) {
				for (PVector needle : run) {
					rect(needle.x - 1, needle.y - 1, 2, 2);
				}
			}
		}
	}

	private void threadLine(PVector a, PVector b, int color, float weight) {
		stroke(color);
		strokeWeight(weight);
		line(a.x, a.y, b.x, b.y);
	}

	@Override
	public void keyPressed() {
		if (key == CODED) {
			switch (keyCode) {
				case UP :
					spacing = min(spacing + 1, 20);
					break;
				case DOWN :
					spacing = max(spacing - 1, 3);
					break;
				case RIGHT :
					angle = (angle + 15) % 180;
					break;
				case LEFT :
					angle = (angle + 165) % 180;
					break;
				default :
					return;
			}
			needsStitching = true; // rebuilt in draw(), so holding a key doesn't cause a backlog
		} else if (key == 't' || key == 'T') {
			threadView = !threadView;
		} else if (key == 's' || key == 'S') {
			showStitches = !showStitches;
		} else if (key == 'r' || key == 'R') {
			showTravel = !showTravel;
		} else if (key == 'o' || key == 'O') {
			stitch();
			embroidery.optimize();
			status = "optimized";
		} else if (key == 'e' || key == 'E') {
			String path = sketchPath("PEmbroiderDemo.dst");
			stitch();
			embroidery.setPath(path);
			embroidery.optimize();
			embroidery.endDraw();
			status = "saved " + new File(path).getName();
			println("Saved " + path);
		}
		changed = true;
	}

	private static float cellX(int i) {
		return (i % COLUMNS + 0.5f) * CELL_WIDTH;
	}

	private static float cellY(int i) {
		return (i / COLUMNS + 0.5f) * CELL_HEIGHT - LABEL_HEIGHT / 2;
	}
}
