package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static processing.embroider.TestApplet.*;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import processing.core.PConstants;
import processing.core.PImage;
import processing.core.PVector;

/**
 * Checks what a user would expect of a stitched design, such as fills that cover a shape
 * without leaving it. Nothing is compared with saved output, so an algorithm can be
 * changed as long as its results are still right.
 */
class DesignBehaviourTest {

	private static final int BLACK = 0xFF000000;
	private static final int RED = 0xFFFF0000;
	private static final int BLUE = 0xFF0000FF;
	private static final float SPACING = 5;

	private PEmbroiderGraphics e;

	@BeforeEach
	void setUp() {
		e = embroidery();
		e.app.noiseSeed(1);
		e.hatchSpacing(SPACING);
	}

	// ---- shapes

	enum Shape {
		SQUARE(squareAt(50, 50, 100)),
		TRIANGLE(poly(40, 160, 100, 30, 170, 150)),
		CIRCLE(circle(100, 100, 55)),
		CONCAVE(poly(40, 40, 160, 40, 160, 90, 95, 90, 95, 160, 40, 160)),
		WITH_HOLE(squareAt(30, 30, 140), poly(70, 70, 70, 130, 130, 130, 130, 70));

		final List<ArrayList<PVector>> outlines;
		private final Path2D area = new Path2D.Double(Path2D.WIND_EVEN_ODD);

		@SafeVarargs
		Shape(ArrayList<PVector>... outlines) {
			this.outlines = List.of(outlines);
			for (ArrayList<PVector> outline : outlines) {
				area.moveTo(outline.get(0).x, outline.get(0).y);
				outline.forEach(p -> area.lineTo(p.x, p.y));
				area.closePath();
			}
		}

		private static ArrayList<PVector> circle(float x, float y, float radius) {
			ArrayList<PVector> circle = new ArrayList<>();
			for (int i = 0; i < 32; i++) {
				double angle = i * Math.PI / 16;
				circle.add(new PVector(x + radius * (float) Math.cos(angle), y + radius * (float) Math.sin(angle)));
			}
			return circle;
		}

		void draw(PEmbroiderGraphics e) {
			e.beginShape();
			for (int i = 0; i < outlines.size(); i++) {
				if (i > 0) {
					e.beginContour();
				}
				outlines.get(i).forEach(p -> e.vertex(p.x, p.y));
				if (i > 0) {
					e.endContour();
				}
			}
			e.endShape(true);
		}

		/** How far outside the shape a point is, or a negative distance if it is inside. */
		double distanceOutside(PVector p) {
			double distance = Double.MAX_VALUE;
			for (ArrayList<PVector> outline : outlines) {
				for (int i = 0; i < outline.size(); i++) {
					distance = Math.min(distance, distance(p, outline.get(i), outline.get((i + 1) % outline.size())));
				}
			}
			return area.contains(p.x, p.y) ? -distance : distance;
		}
	}

	private static double distance(PVector p, PVector from, PVector to) {
		return PEmbroiderGraphics.pointDistanceToSegment(p, from, to);
	}

	private static double distance(PVector p, List<ArrayList<PVector>> paths) {
		double distance = Double.MAX_VALUE;
		for (ArrayList<PVector> path : paths) {
			for (int i = 1; i < path.size(); i++) {
				distance = Math.min(distance, distance(p, path.get(i - 1), path.get(i)));
			}
		}
		return distance;
	}

	/** Points along every path, close enough together to show where the thread goes. */
	private static List<PVector> thread(List<ArrayList<PVector>> paths) {
		List<PVector> points = new ArrayList<>();
		for (ArrayList<PVector> path : paths) {
			for (int i = 1; i < path.size(); i++) {
				int n = 1 + (int) path.get(i - 1).dist(path.get(i));
				for (int j = 0; j <= n; j++) {
					points.add(PVector.lerp(path.get(i - 1), path.get(i), (float) j / n));
				}
			}
		}
		return points;
	}

	private static double length(List<ArrayList<PVector>> paths) {
		double length = 0;
		for (ArrayList<PVector> path : paths) {
			for (int i = 1; i < path.size(); i++) {
				length += path.get(i - 1).dist(path.get(i));
			}
		}
		return length;
	}

	private static float min(List<PVector> points, java.util.function.Function<PVector, Float> axis) {
		return points.stream().map(axis).min(Comparator.naturalOrder()).orElseThrow();
	}

	private static float max(List<PVector> points, java.util.function.Function<PVector, Float> axis) {
		return points.stream().map(axis).max(Comparator.naturalOrder()).orElseThrow();
	}

	private void assertBounds(double left, double top, double right, double bottom, double tolerance) {
		List<PVector> thread = thread(e.polylines);
		assertAll(
				() -> assertEquals(left, min(thread, p -> p.x), tolerance, "left"),
				() -> assertEquals(top, min(thread, p -> p.y), tolerance, "top"),
				() -> assertEquals(right, max(thread, p -> p.x), tolerance, "right"),
				() -> assertEquals(bottom, max(thread, p -> p.y), tolerance, "bottom"));
	}

	private void assertListsInSync() {
		assertEquals(e.polylines.size(), e.colors.size(), "colors");
		assertEquals(e.polylines.size(), e.cullGroups.size(), "cullGroups");
	}

	private void assertStaysInside(Shape shape, double tolerance) {
		PVector worst = thread(e.polylines).stream().max(Comparator.comparingDouble(shape::distanceOutside)).orElseThrow();
		assertTrue(shape.distanceOutside(worst) <= tolerance,
				() -> "thread at " + worst + " is " + shape.distanceOutside(worst) + " outside");
	}

	/** Checks that no point well inside the shape is further than this from the thread. */
	private void assertCovers(Shape shape, double gap) {
		double worst = 0;
		PVector where = null;
		for (int y = 1; y < e.height; y += 2) {
			for (int x = 1; x < e.width; x += 2) {
				PVector p = new PVector(x, y);
				if (shape.distanceOutside(p) < -SPACING) {
					double distance = distance(p, e.polylines);
					if (distance > worst) {
						worst = distance;
						where = p;
					}
				}
			}
		}
		assertTrue(worst <= gap, "no thread within " + worst + " of " + where);
	}

	// ---- fills

	/** Every kind of fill, and the widest gap that is acceptable between its threads. */
	enum Fill {
		PARALLEL(PEmbroiderGraphics.PARALLEL, SPACING / 2),
		CROSS(PEmbroiderGraphics.CROSS, SPACING / 2),
		CONCENTRIC(PEmbroiderGraphics.CONCENTRIC, SPACING),
		SPIRAL(PEmbroiderGraphics.SPIRAL, 2 * SPACING),
		SATIN(PEmbroiderGraphics.SATIN, SPACING / 2),
		PERLIN(PEmbroiderGraphics.PERLIN, 1.5 * SPACING),
		VECFIELD(PEmbroiderGraphics.VECFIELD, SPACING);

		final int mode;
		final double gap;

		Fill(int mode, double gap) {
			this.mode = mode;
			this.gap = gap;
		}
	}

	static Stream<Arguments> fills() {
		return Arrays.stream(Fill.values()).flatMap(f -> Arrays.stream(Shape.values()).map(s -> arguments(f, s)));
	}

	private void fill(Fill fill, Shape shape) {
		e.noStroke();
		e.fill(255, 0, 0);
		e.hatchMode(fill.mode);
		e.setVecField((x, y) -> new PVector(1, 0.5f));
		shape.draw(e);
	}

	@ParameterizedTest
	@MethodSource("fills")
	void fillCoversTheShapeWithoutLeavingIt(Fill fill, Shape shape) {
		fill(fill, shape);
		assertAll(
				this::assertListsInSync,
				() -> assertEquals(new HashSet<>(List.of(RED)), new HashSet<>(e.colors)),
				() -> assertStaysInside(shape, 3),
				() -> assertCovers(shape, fill.gap + 1));
	}

	@ParameterizedTest
	@EnumSource(Fill.class)
	void fillHasNoVeryLongStitches(Fill fill) {
		fill(fill, Shape.CONCAVE);
		assertNoVeryLongStitches();
	}

	private void assertNoVeryLongStitches() {
		for (ArrayList<PVector> path : e.polylines) {
			for (int i = 1; i < path.size(); i++) {
				// a known bug allows stitches that are up to MIN_STITCH_LENGTH too long
				float length = path.get(i - 1).dist(path.get(i));
				assertTrue(length <= e.STITCH_LENGTH + e.MIN_STITCH_LENGTH + 0.01, length + " long stitch");
			}
		}
	}

	@ParameterizedTest
	@ValueSource(ints = { PEmbroiderGraphics.FORCE_VECTOR, PEmbroiderGraphics.FORCE_RASTER })
	void bothBackendsFillTheShape(int backend) {
		e.hatchBackend(backend);
		fill(Fill.PARALLEL, Shape.CONCAVE);
		assertStaysInside(Shape.CONCAVE, 2);
		assertCovers(Shape.CONCAVE, SPACING / 2 + 1);
	}

	@Test
	void boustrophedonSatinCoversTheShape() {
		e.satinMode(PEmbroiderGraphics.BOUSTROPHEDON);
		fill(Fill.SATIN, Shape.SQUARE);
		assertStaysInside(Shape.SQUARE, 2);
		assertCovers(Shape.SQUARE, SPACING + 1);
	}

	@ParameterizedTest
	@ValueSource(floats = { 0, 30, 90, 135 })
	void parallelFillHasTheAngleAndSpacingAskedFor(float degrees) {
		e.hatchAngleDeg(degrees);
		fill(Fill.PARALLEL, Shape.SQUARE);
		double angle = Math.toRadians(degrees);
		List<Double> offsets = new ArrayList<>();
		for (ArrayList<PVector> path : e.polylines) {
			PVector a = path.get(0);
			PVector b = path.get(path.size() - 1);
			// distance of each end from a line through the origin at that angle; y points down
			double first = a.x * Math.sin(angle) + a.y * Math.cos(angle);
			assertEquals(first, b.x * Math.sin(angle) + b.y * Math.cos(angle), 0.1, "angle of " + a + " to " + b);
			offsets.add(first);
		}
		offsets.sort(null);
		for (int i = 1; i < offsets.size(); i++) {
			assertEquals(SPACING, offsets.get(i) - offsets.get(i - 1), 0.1);
		}
	}

	/** Stitches that line up from row to row would make a visible groove. */
	@Test
	void parallelFillStaggersItsStitches() {
		e.hatchAngleDeg(0);
		fill(Fill.PARALLEL, Shape.SQUARE);
		List<ArrayList<PVector>> rows = new ArrayList<>(e.polylines);
		rows.sort(Comparator.comparing(row -> row.get(0).y));
		assertTrue(rows.size() > 10);
		for (int i = 1; i < rows.size(); i++) {
			for (PVector p : rows.get(i).subList(1, rows.get(i).size() - 1)) {
				for (PVector q : rows.get(i - 1).subList(1, rows.get(i - 1).size() - 1)) {
					assertTrue(Math.abs(p.x - q.x) > 1, p + " lines up with " + q);
				}
			}
		}
	}

	@Test
	void closerSpacingUsesMoreThread() {
		fill(Fill.PARALLEL, Shape.SQUARE);
		double thread = length(e.polylines);
		e.clear();
		e.hatchSpacing(SPACING / 2);
		fill(Fill.PARALLEL, Shape.SQUARE);
		assertEquals(2, length(e.polylines) / thread, 0.1);
	}

	// ---- strokes

	@ParameterizedTest
	@EnumSource(Shape.class)
	void thinStrokeFollowsTheOutline(Shape shape) {
		e.noFill();
		shape.draw(e);
		assertEquals(shape.outlines.size(), e.polylines.size());
		for (PVector p : thread(e.polylines)) {
			assertEquals(0, shape.distanceOutside(p), 1);
		}
		for (ArrayList<PVector> outline : shape.outlines) {
			for (PVector corner : outline) {
				assertEquals(0, distance(corner, e.polylines), 1, "corner " + corner);
			}
		}
	}

	@ParameterizedTest
	@ValueSource(ints = { PEmbroiderGraphics.PERPENDICULAR, PEmbroiderGraphics.TANGENT, PEmbroiderGraphics.ANGLED })
	void thickStrokeHasTheWidthOfItsWeight(int mode) {
		e.strokeMode(mode);
		e.strokeWeight(20);
		e.strokeSpacing(4);
		e.line(40, 100, 160, 100);
		assertBounds(30, 90, 170, 110, 3);
		for (int x = 42; x < 158; x += 4) {
			for (int y = 92; y <= 108; y += 4) {
				assertTrue(distance(new PVector(x, y), e.polylines) <= 5, "nothing near " + x + ", " + y);
			}
		}
	}

	@Test
	void strokeLocationMovesTheStrokeOffTheEdge() {
		e.noFill();
		e.strokeWeight(10);
		e.strokeLocation(PEmbroiderGraphics.INSIDE);
		e.rect(50, 50, 100, 100);
		assertBounds(50, 50, 150, 150, 2.5);
		e.clear();
		e.strokeLocation(PEmbroiderGraphics.OUTSIDE);
		e.rect(50, 50, 100, 100);
		assertBounds(40, 40, 160, 160, 2.5);
	}

	@Test
	void renderOrderDecidesWhetherStrokeOrFillIsOnTop() {
		e.fill(255, 0, 0);
		e.stroke(0, 0, 255);
		e.rect(50, 50, 100, 100);
		assertEquals(RED, e.colors.get(0));
		assertEquals(BLUE, e.colors.get(e.colors.size() - 1));
		e.clear();
		e.setRenderOrder(PEmbroiderGraphics.FILL_OVER_STROKE);
		e.rect(50, 50, 100, 100);
		assertEquals(BLUE, e.colors.get(0));
		assertEquals(RED, e.colors.get(e.colors.size() - 1));
	}

	// ---- primitives

	@Test
	void rectModes() {
		e.rect(40, 60, 100, 50);
		assertBounds(40, 60, 140, 110, 0.01);
		e.clear();
		e.rectMode(PConstants.CORNERS);
		e.rect(40, 60, 140, 110);
		assertBounds(40, 60, 140, 110, 0.01);
		e.clear();
		e.rectMode(PConstants.CENTER);
		e.rect(90, 85, 100, 50);
		assertBounds(40, 60, 140, 110, 0.01);
		e.clear();
		e.rectMode(PConstants.RADIUS);
		e.rect(90, 85, 50, 25);
		assertBounds(40, 60, 140, 110, 0.01);
	}

	@Test
	void ellipseModes() {
		e.ellipse(90, 85, 100, 50);
		assertBounds(40, 60, 140, 110, 0.5);
		e.clear();
		e.ellipseMode(PConstants.CORNER);
		e.ellipse(40, 60, 100, 50);
		assertBounds(40, 60, 140, 110, 0.5);
		e.clear();
		e.ellipseMode(PConstants.CORNERS);
		e.ellipse(40, 60, 140, 110);
		assertBounds(40, 60, 140, 110, 0.5);
		e.clear();
		e.ellipseMode(PConstants.RADIUS);
		e.ellipse(90, 85, 50, 25);
		assertBounds(40, 60, 140, 110, 0.5);
	}

	@Test
	void roundedRectangleCutsItsCorners() {
		e.rect(50, 50, 100, 80, 20);
		assertBounds(50, 50, 150, 130, 0.5);
		double cut = 20 * (Math.sqrt(2) - 1);
		assertEquals(cut, distance(new PVector(50, 50), e.polylines), 1);
		assertEquals(cut, distance(new PVector(150, 130), e.polylines), 1);
	}

	@Test
	void arcStopsAtItsAngles() {
		e.arc(100, 100, 100, 100, 0, PConstants.HALF_PI);
		assertBounds(100, 100, 150, 150, 0.5);
		for (PVector p : thread(e.polylines)) {
			assertEquals(50, p.dist(new PVector(100, 100)), 1.5);
		}
	}

	@Test
	void bezierStartsAndEndsAtItsAnchors() {
		e.bezier(20, 100, 60, 20, 140, 20, 180, 100);
		ArrayList<PVector> path = e.polylines.get(0);
		assertEquals(0, path.get(0).dist(new PVector(20, 100)), 0.01);
		assertEquals(0, path.get(path.size() - 1).dist(new PVector(180, 100)), 0.01);
		assertEquals(0, distance(new PVector(100, 40), e.polylines), 1, "middle of the curve");
	}

	@Test
	void curvePassesThroughItsPoints() {
		ArrayList<PVector> points = poly(20, 100, 50, 60, 90, 120, 130, 60, 160, 100, 180, 60);
		e.beginShape();
		points.forEach(p -> e.curveVertex(p.x, p.y));
		e.endShape();
		for (PVector p : points.subList(1, points.size() - 1)) {
			assertEquals(0, distance(p, e.polylines), 1, "point " + p);
		}
	}

	@Test
	void transformsApplyInOrder() {
		e.pushMatrix();
		e.translate(100, 50);
		e.rotate(PConstants.HALF_PI);
		e.scale(2);
		e.line(0, 0, 30, 0);
		e.popMatrix();
		assertBounds(100, 50, 100, 110, 0.01);
		e.clear();
		e.line(10, 20, 40, 20);
		assertBounds(10, 20, 40, 20, 0.01);
	}

	@Test
	void nestedTransformsApplyFromTheInside() {
		e.pushMatrix();
		e.translate(100, 50);
		e.pushMatrix();
		e.rotate(PConstants.HALF_PI);
		e.line(0, 0, 30, 0);
		e.popMatrix();
		assertBounds(100, 50, 100, 80, 0.01);
		e.clear();
		e.line(0, 0, 30, 0);
		assertBounds(100, 50, 130, 50, 0.01);
	}

	@Test
	void textStartsAtItsPositionAndReadsToTheRight() {
		e.textSize(1);
		e.text("I", 50, 100);
		double narrow = max(thread(e.polylines), p -> p.x);
		e.clear();
		e.text("IIII", 50, 100);
		List<PVector> thread = thread(e.polylines);
		assertListsInSync();
		assertTrue(min(thread, p -> p.x) >= 49);
		assertTrue(max(thread, p -> p.x) > narrow + 10);
		assertTrue(max(thread, p -> p.y) <= 110 && min(thread, p -> p.y) < 100);
	}

	@Test
	void textAlignment() {
		float[] middle = new float[3];
		int[] modes = { PConstants.LEFT, PConstants.CENTER, PConstants.RIGHT };
		for (int i = 0; i < modes.length; i++) {
			e.clear();
			e.textAlign(modes[i]);
			e.text("HOH", 100, 100);
			List<PVector> thread = thread(e.polylines);
			middle[i] = (min(thread, p -> p.x) + max(thread, p -> p.x)) / 2;
		}
		assertTrue(middle[0] > 110);
		assertEquals(100, middle[1], 5);
		assertTrue(middle[2] < 90);
	}

	@Test
	void whitePartOfAnImageIsFilled() {
		PImage image = new PImage(200, 200, PConstants.RGB);
		Arrays.fill(image.pixels, BLACK);
		for (int y = 50; y < 150; y++) {
			Arrays.fill(image.pixels, y * 200 + 50, y * 200 + 150, 0xFFFFFFFF);
		}
		e.noStroke();
		e.fill(255, 0, 0);
		e.image(image, 0, 0);
		assertListsInSync();
		assertStaysInside(Shape.SQUARE, 2);
		assertCovers(Shape.SQUARE, SPACING / 2 + 1);
	}

	// ---- editing the design

	@ParameterizedTest
	@EnumSource(value = Fill.class, names = { "PARALLEL", "CONCENTRIC", "SATIN" })
	void cullingRemovesOnlyWhatIsCovered(Fill fill) {
		e.hatchMode(fill.mode);
		e.noStroke();
		e.beginCull();
		e.fill(255, 0, 0);
		e.rect(20, 20, 100, 100);
		e.fill(0, 0, 255);
		e.rect(80, 80, 100, 100);
		List<ArrayList<PVector>> top = withColor(BLUE);
		e.endCull();
		assertListsInSync();

		for (ArrayList<PVector> path : withColor(RED)) {
			for (PVector p : path.subList(1, path.size() - 1)) { // the ends overlap, to hide the seam
				assertFalse(p.x > 86 && p.y > 86, "covered stitch " + p);
			}
		}
		for (int y = 26; y < 116; y += 3) {
			for (int x = 26; x < 116; x += 3) {
				if (x < 70 || y < 70) {
					assertTrue(distance(new PVector(x, y), withColor(RED)) <= fill.gap + 2, "nothing near " + x + ", " + y);
				}
			}
		}
		assertEquals(length(top), length(withColor(BLUE)), length(top) * 0.02, "thread in the top shape");
	}

	private List<ArrayList<PVector>> withColor(int color) {
		List<ArrayList<PVector>> paths = new ArrayList<>();
		for (int i = 0; i < e.polylines.size(); i++) {
			if (e.colors.get(i) == color) {
				paths.add(e.polylines.get(i));
			}
		}
		return paths;
	}

	/** Distance travelled between one path and the next. */
	private double travel() {
		double travel = 0;
		for (int i = 1; i < e.polylines.size(); i++) {
			ArrayList<PVector> last = e.polylines.get(i - 1);
			travel += last.get(last.size() - 1).dist(e.polylines.get(i).get(0));
		}
		return travel;
	}

	/** The ends of each path in either direction, with its color. */
	private HashSet<String> pathsInAnyDirection() {
		HashSet<String> paths = new HashSet<>();
		for (int i = 0; i < e.polylines.size(); i++) {
			ArrayList<PVector> path = e.polylines.get(i);
			String a = path.get(0).toString();
			String b = path.get(path.size() - 1).toString();
			paths.add(e.colors.get(i) + (a.compareTo(b) < 0 ? a + b : b + a));
		}
		return paths;
	}

	private void scatteredLines() {
		for (int color : new int[] { 0, 255 }) {
			e.stroke(color, 0, 0);
			for (int i = 0; i < 20; i++) {
				int y = 10 + i * 7 % 20 * 9;
				e.line(20, y, 60, y);
			}
		}
	}

	@Test
	void optimizeShortensTravelAndKeepsEveryPath() {
		scatteredLines();
		HashSet<String> paths = pathsInAnyDirection();
		ArrayList<Integer> colors = new ArrayList<>(e.colors);
		double travel = travel();
		e.optimize();
		assertEquals(paths, pathsInAnyDirection());
		assertEquals(colors, e.colors);
		assertTrue(travel() < travel / 2, travel() + " after, " + travel + " before");
	}

	@Test
	void optimizeBlockLeavesEarlierPathsAlone() {
		e.line(100, 180, 150, 180);
		e.line(100, 10, 150, 10);
		e.line(100, 100, 150, 100);
		List<ArrayList<PVector>> before = new ArrayList<>(e.polylines);
		e.beginOptimize();
		scatteredLines();
		HashSet<String> paths = pathsInAnyDirection();
		e.endOptimize();
		assertEquals(before, e.polylines.subList(0, 3));
		assertEquals(paths, pathsInAnyDirection());
	}

	@Test
	void colorOptimizationReducesChangesAndKeepsEveryPath() {
		e.beginOptimize(1, 5, 999);
		for (int i = 0; i < 6; i++) {
			e.stroke(i % 2 * 255, 0, 0);
			e.line(20, 20 + i * 30, 60, 20 + i * 30);
		}
		HashSet<String> paths = pathsInAnyDirection();
		e.endOptimize();
		assertEquals(paths, pathsInAnyDirection());
		assertTrue(e.colors.get(0).equals(e.colors.get(2)) && e.colors.get(3).equals(e.colors.get(5)), "" + e.colors);
	}

	@Test
	void eraserClearsACircleAndNothingMore() {
		fill(Fill.PARALLEL, Shape.SQUARE);
		PVector center = new PVector(100, 100);
		List<PVector> far = new ArrayList<>();
		e.polylines.forEach(path -> path.stream().filter(p -> p.dist(center) > 45).forEach(far::add));
		e.eraser(100, 100, 20);
		assertListsInSync();
		List<PVector> left = e.polylines.stream().flatMap(List::stream).toList();
		assertTrue(left.stream().allMatch(p -> p.dist(center) > 20));
		assertTrue(left.containsAll(far));
	}

	@Test
	void mergedPathsKeepTheirStitches() {
		scatteredLines();
		List<PVector> stitches = e.polylines.stream().flatMap(List::stream).toList();
		e.mergePolylinesByColor(0, e.polylines.size() - 1);
		assertListsInSync();
		assertEquals(List.of(BLACK, RED), e.colors);
		assertEquals(stitches, e.polylines.stream().flatMap(List::stream).toList());
	}

	@Test
	void outOfBoundsStitchesAreCropped() {
		e.setOutOfBoundsHandler(PEmbroiderGraphics.CROP);
		e.line(100, 100, 260, 100);
		assertFalse(e.checkOutOfBounds());
		assertTrue(e.polylines.stream().flatMap(List::stream).allMatch(p -> p.x <= 200));
		assertTrue(max(thread(e.polylines), p -> p.x) > 170);
		assertTrue(e.checkOutOfBounds());
	}
}
