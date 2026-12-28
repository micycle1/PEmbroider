package processing.embroider;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import processing.core.PMatrix2D;
import processing.core.PVector;

/**
 * Exports designs, reads them back, and checks that the same thing would be stitched.
 * This compares where the needle goes, not the bytes of the file, so that headers, trims
 * and jumps can be corrected without changing these tests.
 */
class ExportRoundTripTest {

	private static final int BLACK = 0xFF000000;
	private static final int RED = 0xFFEC0000; // a color that every thread chart comes close to
	/** Most formats store whole tenths of a millimetre. */
	private static final double TOLERANCE = 1;

	static List<String> formats() {
		return List.of("dst", "exp", "gcode", "jef", "pdf", "pec", "pes", "svg", "tsv", "vp3", "xxx");
	}

	@BeforeEach
	void setUp() {
		PEmbroiderWriter.TRANSFORM = new PMatrix2D(); // no re-centring
		PEmbroiderWriter.BOUNDS = new float[] { -500, -400, 500, 400 };
		PEmbroiderWriter.TITLE = "roundtrip";
	}

	@AfterEach
	void tearDown() {
		PEmbroiderWriter.TRANSFORM = null;
		PEmbroiderWriter.BOUNDS = null;
		PEmbroiderWriter.TITLE = null;
		PEmbroiderWriter.PES.VERSION = 1;
		PEmbroiderWriter.PES.TRUNCATED = false;
	}

	private static Path write(String name, ArrayList<ArrayList<PVector>> paths, ArrayList<Integer> colors) throws IOException {
		Path file = output(name);
		PEmbroiderWriter.write(file.toString(), paths, colors, 1000, 800);
		return file;
	}

	private static void assertRoundTrip(String name, ArrayList<ArrayList<PVector>> paths, ArrayList<Integer> colors)
			throws IOException {
		StitchFile file = StitchFile.read(write(name, paths, colors));
		boolean pdf = name.endsWith("pdf");
		assertSameStitches(file, paths, colors, pdf ? 500 : 0, pdf ? 400 : 0, pdf ? -1 : 1);
	}

	/**
	 * Checks that the needle visits every vertex in order with the right thread, ends at
	 * the last one, and doesn't make stitches anywhere else.
	 */
	private static void assertSameStitches(StitchFile file, ArrayList<ArrayList<PVector>> paths, ArrayList<Integer> colors,
			float offsetX, float offsetY, int scaleY) {
		ArrayList<PVector> vertices = new ArrayList<>();
		int step = 0;
		int block = 0;
		for (int i = 0; i < paths.size(); i++) {
			if (i > 0 && !colors.get(i).equals(colors.get(i - 1))) {
				block++;
			}
			for (PVector p : paths.get(i)) {
				PVector vertex = new PVector(p.x + offsetX, p.y * scaleY + offsetY);
				vertices.add(vertex);
				while (step < file.steps.size() && !(file.steps.get(step).block() == block && isAt(vertex, file.steps.get(step)))) {
					step++;
				}
				assertTrue(step < file.steps.size(), "vertex " + (vertices.size() - 1) + " " + vertex + " of color " + block
						+ " isn't visited in order by " + file.steps);
			}
			if (!file.colors.isEmpty()) {
				assertSimilarColor(colors.get(i), file.colors.get(block));
			}
		}
		assertEquals(block + 1, file.blocks(), "colors used");
		assertTrue(isAt(vertices.get(vertices.size() - 1), file.steps.get(file.steps.size() - 1)), "ends at the last vertex");
		for (StitchFile.Step stitch : file.steps) {
			assertTrue(!stitch.stitched() || vertices.stream().anyMatch(v -> isAt(v, stitch)),
					"unexpected stitch at " + stitch);
		}
	}

	private static boolean isAt(PVector vertex, StitchFile.Step step) {
		return Math.abs(vertex.x - step.x()) <= TOLERANCE && Math.abs(vertex.y - step.y()) <= TOLERANCE;
	}

	/** Machines pick the nearest thread that they have. */
	private static void assertSimilarColor(int expected, int actual) {
		for (int shift = 0; shift <= 16; shift += 8) {
			assertEquals(expected >> shift & 0xFF, actual >> shift & 0xFF, 45,
					() -> String.format("thread %06x instead of %06x", actual, expected & 0xFFFFFF));
		}
	}

	private static ArrayList<ArrayList<PVector>> twoColorDesign() {
		return list(poly(-60, -40, -20, -45, 0, 10, 35, 12), poly(40, 12, 40, 50, 5, 60), poly(-30, 60, -70, 20));
	}

	@ParameterizedTest
	@MethodSource("formats")
	void keepsStitchesAndColors(String format) throws IOException {
		assertRoundTrip("colors." + format, twoColorDesign(), list(BLACK, RED, BLACK));
	}

	@ParameterizedTest
	@MethodSource("formats")
	void keepsPathsOfTheSameColor(String format) throws IOException {
		assertRoundTrip("same." + format, twoColorDesign(), list(BLACK, BLACK, BLACK));
	}

	/** Most formats have to split these. */
	@ParameterizedTest
	@MethodSource("formats")
	void keepsLongMovesInEveryDirection(String format) throws IOException {
		assertRoundTrip("long." + format,
				list(poly(0, 0, 199, 3, 0, 0, 3, 199, 0, 0, -199, -3, 0, 0, -3, -199, 0, 0, 450, 310, -450, -310, 450, -310, -450, 310),
						poly(400, -300, 390, -290)),
				list(BLACK, RED));
	}

	/** Rounding each stitch must not add up to a visible shift. */
	@ParameterizedTest
	@MethodSource("formats")
	void fractionalStitchesDoNotDrift(String format) throws IOException {
		ArrayList<PVector> path = new ArrayList<>();
		for (int i = 0; i <= 150; i++) {
			path.add(new PVector(-200 + 2.4f * i, 170 - 2.3f * i));
		}
		assertRoundTrip("drift." + format, list(path), list(BLACK));
	}

	/** Exports from a sketch are centred on the hoop. */
	@ParameterizedTest
	@MethodSource("formats")
	void sketchIsCentred(String format) throws IOException {
		tearDown(); // use the default settings
		PEmbroiderGraphics e = embroidery();
		e.setPath(output("centered." + format).toString());
		e.rect(20, 30, 100, 60);
		e.stroke(0xEC, 0, 0);
		e.line(150, 20, 180, 170);
		e.endDraw();
		boolean pdf = format.equals("pdf");
		assertSameStitches(StitchFile.read(OUTPUT.resolve("centered." + format)), e.polylines, e.colors,
				pdf ? 0 : -100, pdf ? 200 : -100, pdf ? -1 : 1);
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void pesVersion6KeepsStitches(boolean truncated) throws IOException {
		PEmbroiderWriter.PES.VERSION = 6;
		PEmbroiderWriter.PES.TRUNCATED = truncated;
		assertRoundTrip("v6.pes", twoColorDesign(), list(BLACK, RED, BLACK));
	}

	@Test
	void truncatedPesKeepsStitches() throws IOException {
		PEmbroiderWriter.PES.TRUNCATED = true;
		byte[] file = Files.readAllBytes(write("short.pes", twoColorDesign(), list(BLACK, RED, BLACK)));
		assertEquals(0x16, file[8], "position of the stitches");
		assertEquals("LA:", new String(file, 0x16, 3, ISO_8859_1));
		assertRoundTrip("short.pes", twoColorDesign(), list(BLACK, RED, BLACK));
	}

	/** Machines show these: one of the whole design, and one of each color. */
	@Test
	void pesHasAThumbnailForEachColor() throws IOException {
		byte[] file = Files.readAllBytes(write("thumbs.pes", twoColorDesign(), list(BLACK, RED, BLACK)));
		int stitches = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).getInt(8) + 512;
		int length = file[stitches + 2] & 0xFF | (file[stitches + 3] & 0xFF) << 8 | (file[stitches + 4] & 0xFF) << 16;
		assertEquals((1 + 3) * 48 * 38 / 8, file.length - (stitches + length));
	}

	/** Otherwise the needle would be dragged through the fabric to the first stitch. */
	@Test
	void gcodeLowersTheNeedleAfterTravelling() throws IOException {
		List<StitchFile.Step> steps = StitchFile.read(write("travel.gcode", twoColorDesign(), list(BLACK, RED, BLACK))).steps;
		int travels = 0;
		for (int i = 0; i < steps.size(); i++) {
			if (!steps.get(i).stitched()) {
				travels++;
				assertEquals(steps.get(i).x(), steps.get(i + 1).x());
				assertEquals(steps.get(i).y(), steps.get(i + 1).y());
			}
		}
		assertEquals(3, travels);
	}

	@Test
	void dstHeaderDescribesTheDesign() throws IOException {
		byte[] file = Files.readAllBytes(write("header.dst", twoColorDesign(), list(BLACK, RED, BLACK)));
		String header = new String(file, 0, 512, ISO_8859_1);
		assertTrue(header.startsWith("LA:roundtri"), header);
		assertTrue(header.contains("\rCO:  2\r"), "color changes: " + header);
		assertTrue(header.contains("\r+X:  500\r-X:  500\r+Y:  400\r-Y:  400\r"), "size: " + header);
		assertEquals(0, (file.length - 512) % 3, "whole records");
	}

	@Test
	void svgHasTheSizeOfTheDesign() throws IOException {
		String svg = Files.readString(write("size.svg", twoColorDesign(), list(BLACK, RED, BLACK)));
		assertTrue(svg.contains("width=\"1000.0\" height=\"800.0\" viewBox=\"-500.0 -400.0 1000.0 800.0\""), svg);
	}

	/** The needle has to go down at each vertex, not just pass over it. */
	@ParameterizedTest
	@ValueSource(strings = { "dst", "exp", "jef", "pec", "pes", "vp3", "xxx" })
	void everyVertexIsStitched(String format) throws IOException {
		ArrayList<ArrayList<PVector>> paths = list(poly(-60, -40, 390, -40, 0, 10), poly(40, 12, 40, 50), poly(-200, 60, -70, 20));
		for (boolean noConnect : new boolean[] { false, true }) {
			Path path = output("stitched." + format);
			PEmbroiderWriter.write(path.toString(), paths, list(BLACK, BLACK, RED), 1000, 800, noConnect);
			StitchFile file = StitchFile.read(path);
			for (PVector vertex : paths.stream().flatMap(ArrayList::stream).toList()) {
				assertTrue(file.steps.stream().anyMatch(s -> s.stitched() && isAt(vertex, s)),
						"no stitch at " + vertex + " with noConnect = " + noConnect);
			}
		}
	}
}
