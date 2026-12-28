package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.list;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import processing.embroider.Isolated.Scenario;

/** Section numbers refer to the code review that reported each bug. */
class PEmbroiderTraceTest {

	private static final String[] RING = {
			".........",
			".#######.",
			".#######.",
			".##...##.",
			".##...##.",
			".##...##.",
			".#######.",
			".#######.",
			"........." };

	private final List<Boolean> holes = new ArrayList<>();
	private final List<Integer> parents = new ArrayList<>();

	private static int[] pixels(String... rows) {
		return String.join("", rows).chars().map(c -> c == '#' ? 1 : 0).toArray();
	}

	private static boolean[] mask(String... rows) {
		int[] pixels = pixels(rows);
		boolean[] mask = new boolean[pixels.length];
		for (int i = 0; i < mask.length; i++) {
			mask[i] = pixels[i] == 1;
		}
		return mask;
	}

	private void trace(String... rows) {
		PEmbroiderTrace.findContours(pixels(rows), rows[0].length(), rows.length, holes, parents);
	}

	// ---- 2.8 contour hierarchy

	@Test
	void ringIsAnOutlineAndAHole() {
		trace(RING);
		assertEquals(list(false, true), holes);
	}

	@Test
	void holeBelongsToItsOutline() {
		trace(RING);
		assertEquals(list(-1, 0), parents);
	}

	/** An outline that starts with a thin vertical stroke, like many glyphs. */
	@Test
	void holeBelongsToItsPointedOutline() {
		trace(".........",
				"....#....",
				"....#....",
				"...###...",
				"..#####..",
				".##...##.",
				".##...##.",
				".#######.",
				".#######.",
				".........");
		assertEquals(list(-1, 0), parents);
	}

	@Test
	void islandBelongsToTheHoleAroundIt() {
		trace("...........",
				".#########.",
				".#########.",
				".##.....##.",
				".##.....##.",
				".##..##.##.",
				".##..##.##.",
				".##.....##.",
				".#########.",
				".#########.",
				"...........");
		assertEquals(list(-1, 0, 1), parents);
	}

	@Test
	void separateShapesHaveNoParent() {
		trace("..........",
				".###..###.",
				".###..###.",
				".###..###.",
				"..........");
		assertEquals(list(-1, -1), parents);
	}

	/** A lone pixel uses up a border number but adds no contour, so later parents are wrong. */
	@Test
	void lonePixelDoesNotShiftParents() {
		trace("...........",
				".#.........",
				"...........",
				"...#######.",
				"...#######.",
				"...##...##.",
				"...##...##.",
				"...##...##.",
				"...#######.",
				"...#######.",
				"...........");
		assertEquals(list(-1, 0), parents);
	}

	@Test
	void lonePixelsDoNotCrashParentLookup() {
		assertDoesNotThrow(() -> trace("...........",
				".#.#.#.....",
				"...........",
				"...#######.",
				"...#######.",
				"...##...##.",
				"...##...##.",
				"...##...##.",
				"...#######.",
				"...#######.",
				"..........."));
	}

	@Test
	void parentsCanBeRequestedWithoutHoles() {
		assertDoesNotThrow(
				() -> PEmbroiderTrace.findContours(pixels(RING), RING[0].length(), RING.length, null, parents));
	}

	// ---- 1.8 isolines

	@Test
	void denseIsolinesFitInMemory() throws Exception {
		Isolated.assertCompletes(Scenario.DENSE_ISOLINES);
	}

	// ---- 5

	@Test
	void naiveContoursOfNeighbouringShapesAreSeparate() {
		boolean[] shapes = mask("..........",
				".###..###.",
				".###..###.",
				".###..###.",
				"..........");
		assertEquals(2, PEmbroiderTrace.findContours_naive(shapes, 10, 5).size());
	}

	@Test
	void dilationKeepsPixelsNearTheEdge() {
		boolean[] corner = mask("#.....", "......", "......", "......", "......", "......");
		boolean[] dilated = PEmbroiderTrace.dilate5(corner, 6, 6);
		assertTrue(dilated[0], "the pixel itself");
		assertTrue(dilated[1], "its neighbour");
	}
}
