package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import processing.core.PVector;

/** Section 1.7 of the code review: the solver must return every non-empty path. */
class PEmbroiderTSPTest {

	private static ArrayList<PVector> line(float y) {
		return poly(0, y, 10, y);
	}

	@Test
	void keepsTwoPaths() {
		assertEquals(2, PEmbroiderTSP.solve(list(line(0), line(50))).size());
	}

	/** The common case, which works. */
	@Test
	void keepsManyPaths() {
		assertEquals(5, PEmbroiderTSP.solve(list(line(0), line(50), line(20), line(90), line(10))).size());
	}

	@Test
	void keepsPathsWhenThereAreNoTrials() {
		assertEquals(3, PEmbroiderTSP.solve(list(line(0), line(50), line(20)), 0, 999).size());
	}

	@Test
	void keepsTheOnlyNonEmptyPath() {
		assertEquals(1, PEmbroiderTSP.solve(list(new ArrayList<>(), line(0), new ArrayList<>())).size());
	}

	@Test
	void acceptsOnlyEmptyPaths() {
		assertDoesNotThrow(() -> PEmbroiderTSP.solve(list(new ArrayList<>(), new ArrayList<>())));
	}
}
