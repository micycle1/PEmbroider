package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import processing.core.PVector;

/** Section 1.7 of the code review: the solver must return every non-empty path. */
class PEmbroiderTSPTest {

	private static List<PVector> line(float y) {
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

	// ---- 4.6 2-opt

	private static PEmbroiderTSP.Edge edge(float x0, float y0, float x1, float y1) {
		PEmbroiderTSP.Edge edge = new PEmbroiderTSP.Edge();
		edge.p0 = new PVector(x0, y0);
		edge.p1 = new PVector(x1, y1);
		edge.d = edge.p0.dist(edge.p1);
		return edge;
	}

	@Test
	void crossingConnectionsAreUncrossed() {
		List<PEmbroiderTSP.Edge> edges = list(edge(0, 0, 10, 10), edge(10, 0, 0, 10));
		PEmbroiderTSP.opt2(edges, 99);
		assertEquals(20, PEmbroiderTSP.sumLength(edges), 0.001f);
	}

	/** Swapping these forever would use up every iteration. */
	@Test
	void touchingConnectionsAreLeftAlone() {
		List<PEmbroiderTSP.Edge> edges = list(edge(0, 0, 10, 0), edge(10, 0, 20, 0));
		List<PEmbroiderTSP.Edge> before = new ArrayList<>(edges);
		PEmbroiderTSP.opt2(edges, 1);
		assertEquals(before, edges);
	}
}
