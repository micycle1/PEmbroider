package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.awt.Font;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import processing.core.PConstants;
import processing.core.PFont;
import processing.core.PShape;
import processing.core.PVector;
import processing.embroider.Isolated.Scenario;

/**
 * State kept by PEmbroiderGraphics: the design, its metadata, transforms and settings.
 * Section numbers refer to the code review that reported each bug.
 */
class PEmbroiderGraphicsTest {

	private PEmbroiderGraphics e;

	@BeforeEach
	void setUp() {
		e = embroidery();
	}

	private void assertListsInSync() {
		assertEquals(e.polylines.size(), e.colors.size(), "colors");
		assertEquals(e.polylines.size(), e.cullGroups.size(), "cullGroups");
	}

	private void rawLine() {
		e.beginRawStitches();
		for (int x = 10; x <= 60; x += 10) {
			e.rawStitch(x, 50);
		}
		e.endRawStitches();
	}

	// ---- 1.2 color optimization

	@Test
	void colorOptimizationOfOneColorTerminates() throws Exception {
		Isolated.assertCompletes(Scenario.COLOR_OPTIMIZE_ONE_COLOR);
	}

	@Test
	void colorOptimizationOfDistinctColorsTerminates() throws Exception {
		Isolated.assertCompletes(Scenario.COLOR_OPTIMIZE_DISTINCT_COLORS);
	}

	/** Draws horizontal lines in alternating colors, each at its own height. */
	private void alternatingLines(int... ys) {
		for (int i = 0; i < ys.length; i++) {
			e.stroke(i % 2 == 0 ? 0 : 200);
			e.line(10, ys[i], 15, ys[i]);
		}
	}

	private Map<Float, Integer> cullGroupByHeight() {
		Map<Float, Integer> groups = new HashMap<>();
		for (int i = 0; i < e.polylines.size(); i++) {
			groups.put(e.polylines.get(i).get(0).y, e.cullGroups.get(i));
		}
		return groups;
	}

	@Test
	void colorOptimizationDoesNotSaveDebugImages() {
		e.beginOptimize(1, 5, 999);
		alternatingLines(10, 50, 90);
		e.endOptimize();
		assertEquals(list(), appletOf(e).savedImages);
	}

	// ---- 2.3 optimization and cull groups

	@Test
	void colorOptimizationMovesCullGroupsWithTheirPaths() {
		e.beginOptimize(1, 5, 999);
		alternatingLines(10, 50, 90);
		Map<Float, Integer> before = cullGroupByHeight();
		e.endOptimize();
		assertEquals(before, cullGroupByHeight());
	}

	@Test
	void optimizeMovesCullGroupsWithTheirPaths() {
		for (int y : new int[] { 10, 190, 30, 100 }) {
			e.line(10, y, 15, y);
		}
		Map<Float, Integer> before = cullGroupByHeight();
		e.optimize();
		assertEquals(before, cullGroupByHeight());
	}

	@Test
	void endOptimizeMovesCullGroupsWithTheirPaths() {
		e.beginOptimize();
		for (int y : new int[] { 10, 190, 30, 100 }) {
			e.line(10, y, 15, y);
		}
		Map<Float, Integer> before = cullGroupByHeight();
		e.endOptimize();
		assertEquals(before, cullGroupByHeight());
	}

	// ---- 1.7 optimization and empty paths

	@Test
	void optimizeWithEmptyPathKeepsTheDesignAndItsColors() {
		e.line(10, 10, 15, 10);
		e.pushPolyline(new ArrayList<>(), e.currentStroke);
		e.line(10, 90, 15, 90);
		e.optimize();
		assertEquals(2, e.polylines.stream().filter(p -> !p.isEmpty()).count());
		assertListsInSync();
	}

	@Test
	void optimizeWithNoTrialsKeepsTheDesign() {
		alternatingLines(10);
		alternatingLines(50);
		alternatingLines(90);
		e.optimize(0, 999);
		assertEquals(3, e.polylines.size());
	}

	// ---- 2.2 raw stitches

	@Test
	void rawStitchesKeepListsInSync() {
		rawLine();
		assertListsInSync();
	}

	@Test
	void rawStitchesCanBeErased() {
		rawLine();
		assertDoesNotThrow(() -> e.eraser(30, 50, 1));
	}

	/** Without a cull group, the raw stitches drawn before beginCull() are culled as well. */
	@Test
	void rawStitchesOutsideACullBlockAreLeftAlone() {
		rawLine();
		e.beginCull();
		e.stitchLength(5);
		e.line(35, 10, 35, 90);
		e.line(150, 10, 150, 90);
		e.endCull();
		assertEquals(6, e.polylines.get(0).size());
		assertListsInSync();
	}

	// ---- 2.4 out of bounds stitches

	@Test
	void abortingOutOfBoundsDesignWritesNoFile() throws Exception {
		Path file = output("abort.tsv");
		e.setPath(file.toString());
		e.setOutOfBoundsHandler(PEmbroiderGraphics.ABORT);
		e.line(-50, 10, 50, 10);
		e.endDraw();
		assertFalse(Files.exists(file));
	}

	@Test
	void nonFiniteStitchesAreOutOfBounds() {
		e.NO_RESAMPLE = true;
		e.line(10, 10, Float.NaN, 10);
		boolean inBounds;
		try {
			inBounds = e.checkOutOfBounds(PEmbroiderGraphics.IGNORE);
		} catch (IllegalArgumentException rejected) {
			return;
		}
		assertFalse(inBounds);
	}

	@Test
	void croppingKeepsNearbyStitchesThatAreInBounds() {
		e.NO_RESAMPLE = true;
		e.pushPolyline(poly(100, 50, 120, 50, 140, 50, 160, 50, 199.8f, 50, 200.5f, 50), 0);
		e.checkOutOfBounds(PEmbroiderGraphics.CROP);
		assertTrue(e.polylines.get(0).contains(new PVector(199.8f, 50)), "cropped to " + e.polylines);
	}

	@Test
	void croppingLeavesNoEmptyPaths() {
		e.line(-50, 10, -20, 10);
		e.line(10, 10, 20, 10);
		e.checkOutOfBounds(PEmbroiderGraphics.CROP);
		assertTrue(e.polylines.stream().noneMatch(List::isEmpty), "cropped to " + e.polylines);
	}

	// ---- 2.9 transforms

	@Test
	void currentScaleMatchesHowShapesAreDrawn() {
		e.NO_RESAMPLE = true;
		e.scale(2, 1);
		e.pushMatrix();
		e.rotate(PConstants.HALF_PI);
		e.line(0, 0, 1, 0);
		List<PVector> drawn = e.polylines.get(0);
		assertEquals(drawn.get(0).dist(drawn.get(1)), e.getCurrentScale(0), 0.001f);
	}

	@Test
	void surplusPopMatrixDoesNotBreakTransforms() {
		try {
			e.popMatrix();
		} catch (RuntimeException rejected) {
			// rejecting it is fine
		}
		assertDoesNotThrow(() -> e.translate(10, 10));
	}

	// ---- 4.9, 4.10 and 5: erasing, merging and culling

	@Test
	void erasingManyStitchesDoesNotOverflowTheStack() {
		List<PVector> dense = new ArrayList<>();
		for (int i = 0; i < 50_000; i++) {
			dense.add(new PVector(50, 50));
		}
		e.NO_RESAMPLE = true;
		e.pushPolyline(dense, 0);
		assertDoesNotThrow(() -> e.eraser(50, 50, 5));
	}

	@Test
	void mergingManyPathsDoesNotOverflowTheStack() {
		for (int i = 0; i < 50_000; i++) {
			e.pushPolyline(poly(50, 50), 0);
		}
		assertDoesNotThrow(() -> e.mergePolylinesByColor(0, e.polylines.size() - 1));
		assertEquals(1, e.polylines.size());
	}

	private static int rastersToCull(int shapes) {
		PEmbroiderGraphics e = embroidery();
		e.beginCull();
		for (int i = 0; i < shapes; i++) {
			e.line(10, i * 5, 60, i * 5);
		}
		e.endCull();
		return appletOf(e).rasters.size();
	}

	@Test
	void cullingDoesNotAllocateACanvasPerShape() {
		assertEquals(rastersToCull(5), rastersToCull(30));
	}

	// ---- 5 repeated ends

	@Test
	void repeatEndUsesTheGivenLength() {
		e.beginRepeatEnd(5);
		e.line(10, 10, 100, 10);
		e.endRepeatEnd();
		assertEquals(15, e.polylines.get(0).get(1).x, 0.01f);
	}

	@Test
	void repeatEndOfPathWithDuplicateEndpointsIsFinite() {
		e.NO_RESAMPLE = true;
		e.beginRepeatEnd(2);
		e.pushPolyline(poly(10, 10, 10, 10, 50, 10, 50, 10), 0);
		e.endRepeatEnd();
		for (PVector p : e.polylines.get(0)) {
			assertTrue(Float.isFinite(p.x) && Float.isFinite(p.y), "non-finite stitch in " + e.polylines);
		}
	}

	// ---- 5 shapes and text

	@Test
	void beginContourStartsANewSpline() {
		e.beginShape();
		e.curveVertex(0, 0);
		e.curveVertex(100, 0);
		e.curveVertex(100, 100);
		e.curveVertex(0, 100);
		e.beginContour();
		e.curveVertex(50, 50); // a spline needs four points before it can draw anything
		assertEquals(list(), e.polyBuff.get(1));
	}

	private void useTrueFont() {
		e.textFont(new PFont(new Font(Font.SANS_SERIF, Font.PLAIN, 40), true));
		e.textSize(40);
	}

	@Test
	void emptyTextDrawsNothing() {
		useTrueFont();
		assertDoesNotThrow(() -> e.text("", 50, 50));
		assertEquals(list(), e.polylines);
	}

	@Test
	void textLeavesAnOuterOptimizeBlockOpen() {
		useTrueFont();
		e.beginOptimize(0, 7, 123);
		e.line(10, 10, 15, 10);
		e.text("A", 50, 100);
		assertEquals(0, e.optBlockIdx0);
		assertEquals(7, e.optBlockTrials);
	}

	private static class StyledShape extends PShape {
		StyledShape() {
			super(PShape.GROUP);
			width = height = 50;
		}

		boolean isStyled() {
			return style;
		}
	}

	@Test
	void shapeKeepsItsOwnStyle() {
		StyledShape shape = new StyledShape();
		e.shape(shape, 10, 10);
		assertTrue(shape.isStyled());
	}

	@Test
	void visualizeStopsTheRouteAtTheStitchLimit() {
		for (int y = 10; y <= 50; y += 10) {
			e.line(10, y, 15, y);
		}
		e.app.g.beginDraw();
		e.visualize(true, false, true, 1);
		assertEquals(1, appletOf(e).linesDrawn);
	}

	// ---- 6 state that leaks

	/** 6.1: satin hatching uses the settings of whichever graphics was created last. */
	@Test
	void satinHatchUsesItsOwnGraphicsSettings() {
		String alone = satinWithStitchDirection(e);
		PEmbroiderGraphics first = embroidery();
		first.satinMode(PEmbroiderGraphics.BOUSTROPHEDON);
		embroidery(); // a second, default design
		assertEquals(alone, satin(first));
	}

	private static String satinWithStitchDirection(PEmbroiderGraphics e) {
		e.satinMode(PEmbroiderGraphics.BOUSTROPHEDON);
		return satin(e);
	}

	private static String satin(PEmbroiderGraphics e) {
		e.noStroke();
		e.fill(0);
		e.hatchMode(PEmbroiderGraphics.SATIN);
		e.rect(50, 50, 60, 40);
		assertFalse(e.polylines.isEmpty());
		return e.polylines.toString();
	}

	/** 6.2 */
	@Test
	void failedHatchDoesNotDisableResampling() {
		boolean[] failed = { false };
		PEmbroiderGraphics failing = new PEmbroiderGraphics(new TestApplet(), 200, 200) {
			@Override
			public void pushPolyline(List<PVector> poly, int color, float offset) {
				failed[0] = true;
				throw new IllegalStateException("simulated failure");
			}
		};
		failing.noStroke();
		failing.fill(0);
		assertThrows(IllegalStateException.class, () -> failing.rect(50, 50, 60, 40));
		assertTrue(failed[0]);
		assertFalse(failing.NO_RESAMPLE);
	}

	// ---- 5 spine hatching

	@Test
	void spineHatchingUsesTheNewestGraphics() {
		assertSame(e, PEmbroiderHatchSpine.G);
	}
}
