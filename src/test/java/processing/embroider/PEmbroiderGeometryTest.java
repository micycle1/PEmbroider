package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.util.ArrayList;
import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import processing.core.PConstants;
import processing.core.PImage;
import processing.core.PVector;
import processing.embroider.Isolated.CountedPoint;
import processing.embroider.Isolated.Scenario;

/**
 * Curves, resampling, hatching and other pure geometry in PEmbroiderGraphics.
 * Section numbers refer to the code review that reported each bug.
 */
class PEmbroiderGeometryTest {

	private PEmbroiderGraphics e;

	@BeforeEach
	void setUp() {
		e = embroidery();
	}

	private static void assertFinite(ArrayList<PVector> poly) {
		for (PVector p : poly) {
			assertTrue(Float.isFinite(p.x) && Float.isFinite(p.y), "non-finite point in " + poly);
		}
	}

	private static void assertPoint(float x, float y, PVector actual) {
		assertEquals(x, actual.x, 0.01f, () -> "x of " + actual);
		assertEquals(y, actual.y, 0.01f, () -> "y of " + actual);
	}

	// ---- 1.1 higher-order Bezier curves

	@Test
	void highBezierVertexLeavesControlPointsAlone() {
		e.bezierDetail(5);
		ArrayList<PVector> controls = poly(0, 100, 100, 100, 100, 0, 200, 0);
		e.beginShape();
		e.vertex(0, 0);
		e.highBezierVertex(controls);
		assertEquals(4, controls.size());
	}

	@Test
	void quarticVertexFollowsTheCurve() {
		e.bezierDetail(5);
		e.beginShape();
		e.vertex(0, 0);
		e.quarticVertex(0, 100, 100, 100, 100, 0, 200, 0);
		// at t = 0.5 the weights are 1, 4, 6, 4, 1 (over 16)
		assertPoint((6 * 100 + 4 * 100 + 200) / 16f, (4 * 100 + 6 * 100) / 16f, e.polyBuff.get(0).get(2));
	}

	@Test
	void quarticVertexIsNotExponential() {
		int[] budget = { 1_000_000 };
		ArrayList<PVector> controls = new ArrayList<>();
		for (PVector p : poly(0, 100, 100, 100, 100, 0, 200, 0)) {
			controls.add(new CountedPoint(p.x, p.y, budget));
		}
		e.beginShape();
		e.polyBuff.get(0).add(new CountedPoint(0, 0, budget));
		e.highBezierVertex(controls); // with the default detail
	}

	// ---- 2.1 centroid of several polygons

	@Test
	void centerpointOfPolygonsIsTheMeanVertex() {
		assertPoint(150, 150, e.centerpoint(list(squareAt(100, 100, 100)), 0));
	}

	@Test
	void boundingCircleOfPolygonsIsTight() {
		assertEquals(70.71f, e.new BCircle(list(squareAt(100, 100, 100)), 0).r, 0.1f);
	}

	// ---- 5 hatching

	@Test
	void parallelHatchOfSmallShapeIsFinite() {
		// spacing exceeds the shape's size, so there is a single hatch line
		ArrayList<ArrayList<PVector>> hatch = e.hatchParallel(squareAt(10, 10, 10), 0.3f, 100);
		assertFalse(hatch.isEmpty());
		hatch.forEach(PEmbroiderGeometryTest::assertFinite);
	}

	@Test
	void complexParallelHatchOfSmallShapeIsFinite() {
		// centred on the origin, so that this doesn't depend on the centroid bug
		ArrayList<ArrayList<PVector>> hatch = e.hatchParallelComplex(list(squareAt(-5, -5, 10)), 0.3f, 100);
		assertFalse(hatch.isEmpty());
		hatch.forEach(PEmbroiderGeometryTest::assertFinite);
	}

	@Test
	void spiralHatchObeysMaxIter() {
		ArrayList<PVector> shape = squareAt(10, 10, 100);
		int few = e.hatchSpiral_v3(shape, 5, 3, true, false).get(0).size();
		int many = e.hatchSpiral_v3(shape, 5, 9999, true, false).get(0).size();
		assertTrue(few < many, few + " points with maxIter = 3, " + many + " with 9999");
	}

	/** 4.8: the raster should depend on the size of the shape, not on where it is. */
	@Test
	void spiralHatchRasterIsTheSizeOfTheShape() {
		e.hatchSpiral_v3(squareAt(1000, 1000, 50), 5, 9999, true, false);
		int[] raster = appletOf(e).rasters.get(0);
		assertTrue(raster[0] < 100 && raster[1] < 100, raster[0] + "x" + raster[1] + " raster for a 50x50 shape");
	}

	@Test
	void spiralHatchAllowsNegativeCoordinates() {
		assertFalse(e.hatchSpiral_v3(squareAt(-100, -100, 50), 5, 9999, true, false).isEmpty());
	}

	@Test
	void spiralHatchMovesWithTheShape() {
		ArrayList<PVector> spiral = e.hatchSpiral_v3(squareAt(20, 20, 50), 5, 9999, true, false).get(0);
		ArrayList<PVector> moved = e.hatchSpiral_v3(squareAt(520, -80, 50), 5, 9999, true, false).get(0);
		assertEquals(spiral.size(), moved.size());
		for (int i = 0; i < spiral.size(); i++) {
			assertPoint(spiral.get(i).x + 500, spiral.get(i).y - 100, moved.get(i));
		}
	}

	// ---- 2.5 random walk hatching

	@Test
	void drunkWalkInZeroAreaPolygonDoesNotThrow() {
		assertDoesNotThrow(() -> e.hatchDrunkWalk(poly(0, 0, 10, 0, 0, 0), 5, 10));
	}

	@Test
	void drunkWalkStaysInsideTheRaster() {
		assertDoesNotThrow(() -> e.hatchDrunkWalkRaster(image(20, 20, 400), 10, 999));
	}

	@Test
	void drunkWalkSkipsSpecks() {
		PImage speck = image(20, 20, 0);
		speck.pixels[5 * 20 + 5] = 0xFFFFFFFF;
		speck.pixels[5 * 20 + 6] = 0xFFFFFFFF;
		assertDoesNotThrow(() -> e.hatchDrunkWalkRaster(speck, 1, 10));
	}

	/** A step rarely lands in a shape much smaller than the step size. */
	@Test
	void drunkWalkGivesUpWhenItCannotStep() throws Exception {
		Isolated.assertCompletes(Scenario.DRUNK_WALK_IN_TINY_POLYGON);
	}

	// ---- 2.6 automatic hatch angle

	@Test
	void automaticAngleOfEmptyMaskDoesNotThrow() {
		assertDoesNotThrow(() -> e.calcPolygonTiltRaster(image(20, 20, 0)));
	}

	// ---- 5 resampling

	@Test
	void resampleNKeepVerticesReturnsNVertices() {
		assertEquals(10, e.resampleNKeepVertices(poly(0, 0, 50, 0, 100, 0), 10).size());
	}

	@Test
	void resampleNKeepsTheEndOfAnOpenPath() {
		ArrayList<PVector> resampled = e.resampleN(poly(0, 0, 100, 0), 8);
		assertPoint(100, 0, resampled.get(resampled.size() - 1));
	}

	@Test
	void resampleNWithNegativeCountTerminates() throws Exception {
		Isolated.assertCompletes(Scenario.RESAMPLE_TO_NEGATIVE_COUNT);
	}

	@Test
	void resampleHalfAcceptsAnEmptyPath() {
		assertTrue(assertDoesNotThrow(() -> e.resampleHalf(new ArrayList<>())).isEmpty());
	}

	@Test
	void resampleHalfKeepsBothEndsOfASegment() {
		assertEquals(2, e.resampleHalf(poly(0, 0, 10, 0)).size());
	}

	@Test
	void resampleNeverExceedsTheMaximumStitchLength() {
		// the first segment is short enough to be merged into the second
		ArrayList<PVector> stitches = e.resample(poly(0, 0, 3, 0, 12.9f, 0, 20, 0), 4, 10, 0, 0);
		for (int i = 1; i < stitches.size(); i++) {
			float length = stitches.get(i - 1).dist(stitches.get(i));
			assertTrue(length <= 10, length + " long stitch in " + stitches);
		}
	}

	// ---- 5 other geometry

	@Test
	void offsetPolylineWithReversalIsFinite() {
		ArrayList<PVector> offset = e.offsetPolyline(poly(0, 0, 10, 0, 5, 0), 2);
		assertFinite(offset);
		for (PVector p : offset) {
			assertTrue(p.mag() < 100, "point flung far away: " + offset);
		}
	}

	@Test
	void splineLeavesControlPointsAlone() {
		PVector p0 = new PVector(10, 0);
		e.catmullRomSpline(p0, new PVector(10, 0), new PVector(20, 0), new PVector(30, 0), 10, 0.5f);
		assertEquals(10, p0.x);
	}

	@Test
	void splineWithRepeatedPointTerminates() throws Exception {
		Isolated.assertCompletes(Scenario.SPLINE_WITH_REPEATED_POINT);
	}

	@Test
	void segmentsInDifferentPlanesDoNotIntersect() {
		assertNull(PEmbroiderGraphics.segmentIntersect3D(new PVector(-1, 0, 0), new PVector(1, 0, 0), new PVector(0, -1, 10),
				new PVector(0, 1, 10)));
	}

	/** 1.3: cos(90 degrees) is almost zero, so the projected stroke is ~10^8 long. */
	@Test
	void strokeAtRightAngleIsBounded() {
		appletOf(e).pixelReadBudget = 1_000_000;
		try {
			e.strokePolyNormalAng(poly(50, 50, 60, 50), 5, 4, PConstants.HALF_PI, false);
		} catch (IllegalArgumentException rejected) {
			// rejecting the angle is fine
		}
	}

	/** 1.3: overlaps are looked up in the raster, so it has to hold the whole of a slanted stroke. */
	@Test
	void slantedStrokeFitsInItsRaster() {
		e.toggleConnectingLines(false);
		ArrayList<ArrayList<PVector>> strokes = e.strokePolyNormalAng(poly(50, 50, 150, 50), 10, 4, 1.4f, false);
		ArrayList<PVector> points = new ArrayList<>();
		strokes.forEach(points::addAll);
		PEmbroiderGraphics.BBox bounds = e.new BBox(points);
		int[] raster = appletOf(e).rasters.get(0);
		assertTrue(bounds.w <= raster[0] && bounds.h <= raster[1],
				bounds.w + "x" + bounds.h + " strokes in a " + raster[0] + "x" + raster[1] + " raster");
	}

	// ---- 4.7 point in polygon

	@Test
	void pointInPolygonIsExact() {
		ArrayList<PVector> arrow = poly(0, 0, 40, 20, 0, 40, 15, 20);
		for (float y = -2.5f; y < 45; y++) {
			for (float x = -2.5f; x < 45; x++) {
				float slope = Math.abs(y - 20);
				boolean inside = slope < 20 && x > 15 - slope * 15 / 20 && x < 40 - slope * 40 / 20;
				assertEquals(inside, e.pointInPolygon(new PVector(x, y), arrow), x + ", " + y);
			}
		}
	}

	/** Otherwise, designs change when an unrelated shape is added. */
	@Test
	void pointInPolygonDoesNotUseRandomNumbers() {
		e.app.randomSeed(5);
		float expected = e.app.random(1);
		e.app.randomSeed(5);
		e.pointInPolygon(new PVector(5, 5), squareAt(0, 0, 10));
		assertEquals(expected, e.app.random(1));
	}

	// ---- 4.8 matching the rings of a spiral

	/** A point that counts how often a distance is measured from it. */
	@SuppressWarnings("serial")
	private static class MeasuredPoint extends PVector {
		static int distances = 0;

		MeasuredPoint(PVector p) {
			super(p.x, p.y);
		}

		@Override
		public float dist(PVector other) {
			distances++;
			return super.dist(other);
		}
	}

	private static float misalignment(ArrayList<PVector> a, ArrayList<PVector> b, int offset) {
		float sum = 0;
		for (int i = 0; i < a.size(); i++) {
			sum += PVector.dist(a.get(i), b.get((i + offset) % b.size()));
		}
		return sum;
	}

	@Test
	void ringsAreMatchedInTheBestPosition() {
		int n = 300;
		ArrayList<PVector> outer = e.resampleN(poly(0, 0, 100, 0, 100, 40, 60, 90, 0, 60), n);
		for (int shift : new int[] { 0, 1, 77, 150, 299 }) {
			ArrayList<PVector> inner = e.resampleN(poly(10, 8, 90, 9, 88, 36, 55, 78, 9, 52), n);
			Collections.rotate(inner, shift);
			float best = Float.POSITIVE_INFINITY;
			for (int d = 0; d < n; d++) {
				best = Math.min(best, misalignment(outer, inner, d));
			}
			assertEquals(best, misalignment(outer, inner, e.rotatePolygonToMatch(outer, inner)), 0.01f, "shifted by " + shift);
		}
	}

	@Test
	void matchingRingsDoesNotTryEveryPosition() {
		int n = 2000;
		ArrayList<PVector> outer = new ArrayList<>();
		for (PVector p : e.resampleN(squareAt(0, 0, 100), n)) {
			outer.add(new MeasuredPoint(p));
		}
		ArrayList<PVector> inner = e.resampleN(squareAt(5, 5, 90), n);
		Collections.rotate(inner, 900);
		MeasuredPoint.distances = 0;
		assertEquals(900, e.rotatePolygonToMatch(outer, inner), 2);
		assertTrue(MeasuredPoint.distances < n * n / 10, MeasuredPoint.distances + " distances measured for " + n + " points");
	}
}
