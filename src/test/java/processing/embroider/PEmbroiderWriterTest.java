package processing.embroider;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static processing.embroider.TestApplet.*;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import processing.core.PMatrix2D;
import processing.core.PVector;

/**
 * Checks the structure of exported files by parsing them. Section numbers refer to
 * the code review that reported each bug.
 */
class PEmbroiderWriterTest {

	private static final int SIZE = 1000;
	private static final int BLACK = 0xFF000000;
	private static final int RED = 0xFFFF0000;

	private Locale locale;

	/** Drops state that other tests may have leaked, so that each test stands alone. */
	@BeforeEach
	void setUp() {
		locale = Locale.getDefault();
		PEmbroiderWriter.TRANSFORM = new PMatrix2D(); // no re-centring: files hold the test's coordinates
		PEmbroiderWriter.BOUNDS = null;
		PEmbroiderWriter.TITLE = null;
	}

	@AfterEach
	void tearDown() {
		Locale.setDefault(locale);
		PEmbroiderWriter.TRANSFORM = null;
		PEmbroiderWriter.BOUNDS = null;
		PEmbroiderWriter.TITLE = null;
		PEmbroiderWriter.PES.VERSION = 1;
	}

	private static Path write(String name, ArrayList<ArrayList<PVector>> paths, ArrayList<Integer> colors, boolean noConnect)
			throws IOException {
		Path file = output(name);
		PEmbroiderWriter.write(file.toString(), paths, colors, SIZE, SIZE, noConnect);
		return file;
	}

	private static byte[] export(String name, ArrayList<PVector> path) throws IOException {
		return Files.readAllBytes(write(name, list(path), list(BLACK), false));
	}

	private static byte[] exportTwoColors(String name) throws IOException {
		return Files.readAllBytes(write(name, list(poly(10, 10, 20, 10), poly(30, 10, 40, 10)), list(BLACK, RED), false));
	}

	private static ByteBuffer littleEndian(byte[] file) {
		return ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
	}

	private static int count(String text, String regex) {
		return (int) Pattern.compile(regex).matcher(text).results().count();
	}

	// ---- DST

	/** 1.4 */
	@Test
	void dstEndsWithEndCommand() throws IOException {
		byte[] file = export("end.dst", poly(10, 10, 20, 20));
		assertArrayEquals(new byte[] { 0, 0, (byte) 0xF3 }, Arrays.copyOfRange(file, file.length - 3, file.length));
	}

	/** 3.6: long moves are split into several records. */
	@Test
	void dstHeaderCountsTheRecordsWritten() throws IOException {
		byte[] file = export("count.dst", poly(0, 0, 450, 0));
		Matcher header = Pattern.compile("ST: *(\\d+)").matcher(new String(file, 0, 512, ISO_8859_1));
		assertTrue(header.find());
		int records = 0;
		for (int i = 512; i < file.length; i += 3) {
			if (file[i + 2] != (byte) 0xF3) { // the end command isn't a stitch
				records++;
			}
		}
		assertEquals(records, Integer.parseInt(header.group(1)));
	}

	// ---- EXP

	/** 3.5: decodes the file as a machine would, where 0x80 introduces a command. */
	@ParameterizedTest
	@ValueSource(ints = { 127, 129, 300 })
	void expMovesToTheRightPlace(int distance) throws IOException {
		assertExpMoves(distance);
	}

	@ParameterizedTest
	@ValueSource(ints = { 128, -128 })
	void expMovesToTheRightPlaceAtTheLimit(int distance) throws IOException {
		assertExpMoves(distance);
	}

	private static void assertExpMoves(int distance) throws IOException {
		byte[] file = export("move.exp", poly(0, 0, distance, distance));
		int x = 0;
		int y = 0;
		for (int i = 0; i < file.length; i += 2) {
			if (file[i] == (byte) 0x80) {
				assertEquals(4, file[i + 1], "only jumps are expected, but found command");
				i += 2;
			}
			x += file[i];
			y -= file[i + 1];
		}
		assertEquals(distance, x, "x");
		assertEquals(distance, y, "y");
	}

	// ---- XXX

	private static final int XXX_HEADER_SIZE = 0xFC;

	/** Position of the marker that follows the stitches. */
	private static int xxxEndOfStitches(byte[] file) {
		int i = new String(file, ISO_8859_1).indexOf("\u007f\u007f\u0002\u0014");
		assertTrue(i > 0);
		return i;
	}

	/** 1.5 */
	@Test
	void xxxHeaderPointsToTheEndOfTheStitches() throws IOException {
		byte[] file = export("offset.xxx", poly(10, 10, 20, 20, 30, 10));
		assertEquals(xxxEndOfStitches(file), littleEndian(file).getInt(XXX_HEADER_SIZE));
	}

	/** 3.6 */
	@Test
	void xxxHeaderCountsTheRecordsWritten() throws IOException {
		byte[] file = export("count.xxx", poly(0, 0, 450, 0));
		int end = xxxEndOfStitches(file);
		boolean offsetFirst = littleEndian(file).getInt(XXX_HEADER_SIZE) == end; // see the test above
		int i = offsetFirst ? XXX_HEADER_SIZE + 4 : XXX_HEADER_SIZE;
		int stop = offsetFirst ? end : end - 4;
		int records = 0;
		while (i < stop) {
			i += file[i] == 0x7F ? 4 : file[i] == 0x7D ? 5 : 2;
			records++;
		}
		assertEquals(records, littleEndian(file).getInt(0x17));
	}

	/** 3.7: 7F 08 changes color, whereas 7F 03 only trims the thread. */
	@Test
	void xxxChangesColor() throws IOException {
		String file = new String(exportTwoColors("color.xxx"), ISO_8859_1);
		assertTrue(file.contains("\u007f\u0008"), "color change command");
	}

	// ---- PEC

	/** 1.6 */
	@Test
	void pecAcceptsShortNames() {
		assertDoesNotThrow(() -> export("a.pec", poly(10, 10, 20, 20)));
	}

	// ---- PES

	private static String pesString(ByteBuffer file) {
		byte[] bytes = new byte[file.get() & 0xFF];
		file.get(bytes);
		return new String(bytes, ISO_8859_1);
	}

	/** 3.2 */
	@Test
	void pesV6WritesTheThreadsItDeclares() throws IOException {
		PEmbroiderWriter.PES.VERSION = 6;
		ByteBuffer file = littleEndian(exportTwoColors("threads.pes"));
		file.position("#PES0060".length() + 4 + 2 + 2);
		for (String expected : new String[] { "threads", "category", "author", "keywords", "comments" }) {
			assertEquals(expected, pesString(file));
		}
		file.position(file.position() + 18 * 2 + 1 + 6 * 4 + 3 * 2);
		int threads = file.getShort();
		assertEquals(2, threads);
		// the same records that write_pes_thread() writes
		for (int color : new int[] { BLACK, RED }) {
			pesString(file); // catalog number
			assertEquals((byte) (color >> 16), file.get(), "red");
			assertEquals((byte) (color >> 8), file.get(), "green");
			assertEquals((byte) color, file.get(), "blue");
			file.position(file.position() + 5);
			pesString(file); // description
			pesString(file); // brand
			assertEquals("chart", pesString(file));
		}
		assertEquals(1, file.getShort(), "number of blocks");
	}

	/** 3.2: Windows won't delete a file that is still open. */
	@Test
	void pesV6ClosesTheFile() throws IOException {
		assumeTrue(System.getProperty("os.name").startsWith("Windows"));
		PEmbroiderWriter.PES.VERSION = 6;
		Path file = write("close" + System.nanoTime() + ".pes", list(poly(10, 10, 20, 20)), list(BLACK), false);
		assertDoesNotThrow(() -> Files.delete(file));
	}

	// ---- VP3

	/** 3.3 */
	@Test
	void vp3BlockLengthReachesTheEndOfTheFile() throws IOException {
		ByteBuffer file = ByteBuffer.wrap(export("block.vp3", poly(10, 10, 20, 20)));
		file.position("%vsm%".length() + 1);
		int producer = file.getShort();
		file.position(file.position() + producer + 3);
		int length = file.getInt();
		assertEquals(file.remaining(), length);
	}

	// ---- JEF

	/** 3.6: the header counts commands in units of two bytes. */
	@Test
	void jefHeaderCountsTheCommandsWritten() throws IOException {
		assertJefCount(50);
	}

	@Test
	void jefHeaderCountsTheCommandsOfLongMoves() throws IOException {
		assertJefCount(450);
	}

	private static void assertJefCount(int distance) throws IOException {
		byte[] file = export("count.jef", poly(0, 0, distance, 0));
		int start = littleEndian(file).getInt(0);
		assertEquals((file.length - start) / 2, littleEndian(file).getInt(28));
	}

	@Test
	void jefFindsEveryThreadColor() {
		int last = 78;
		assertEquals(last, PEmbroiderWriter.JEF.find_thread_nearest_index(PEmbroiderWriter.JEF.get_thread_color(last)));
	}

	// ---- PDF (3.1)

	@Test
	void pdfStreamLengthsAreCorrect() throws IOException {
		String pdf = new String(exportTwoColors("length.pdf"), ISO_8859_1);
		Matcher stream = Pattern.compile("/Length (\\d+)[^>]*>>\\s*stream *\r?\n(.*?)\r?\n?endstream", Pattern.DOTALL).matcher(pdf);
		int streams = 0;
		while (stream.find()) {
			assertEquals(stream.group(2).length(), Integer.parseInt(stream.group(1)), 2, "length of stream " + streams);
			streams++;
		}
		assertTrue(streams > 0);
	}

	@Test
	void pdfHasACrossReferenceTable() throws IOException {
		String pdf = new String(exportTwoColors("xref.pdf"), ISO_8859_1);
		Matcher start = Pattern.compile("startxref\\s+(\\d+)\\s+%%EOF").matcher(pdf);
		assertTrue(start.find(), "startxref has an offset");
		assertTrue(pdf.startsWith("xref", Integer.parseInt(start.group(1))), "startxref points to the table");
		Matcher size = Pattern.compile("/Size (\\d+)").matcher(pdf);
		assertTrue(size.find());
		assertEquals(count(pdf, "\\d+ 0 obj") + 1, Integer.parseInt(size.group(1)));
	}

	// ---- all formats

	/**
	 * 3.4: with connecting lines off, two separate paths must not be exported as if
	 * they were one. VP3 is left out, as it is said to store jumps as stitches.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "dst", "pdf", "svg" })
	void separatePathsStaySeparate(String extension) throws IOException {
		assertSeparate(extension);
	}

	@ParameterizedTest
	@ValueSource(strings = { "exp", "gcode", "jef", "pec", "pes", "tsv", "xxx" })
	void separatePathsStaySeparateInEveryFormat(String extension) throws IOException {
		assertSeparate(extension);
	}

	private static void assertSeparate(String extension) throws IOException {
		String name = "separate." + extension; // eight characters, which PEC export needs
		byte[] two = Files.readAllBytes(write(name, list(poly(10, 10, 20, 10), poly(60, 10, 70, 10)), list(BLACK, BLACK), true));
		byte[] one = Files.readAllBytes(write(name, list(poly(10, 10, 20, 10, 60, 10, 70, 10)), list(BLACK), true));
		if (extension.equals("jef")) { // contains the time
			Arrays.fill(two, 8, 22, (byte) 0);
			Arrays.fill(one, 8, 22, (byte) 0);
		}
		assertFalse(Arrays.equals(one, two), "exported as a single continuous path");
	}

	/** 3.8 */
	@ParameterizedTest
	@ValueSource(strings = { "svg", "pdf", "gcode", "tsv" })
	void numbersDoNotDependOnTheLocale(String extension) throws IOException {
		Locale.setDefault(Locale.GERMANY);
		String text = new String(export("locale." + extension, poly(12.5f, 10, 20, 20)), ISO_8859_1);
		assertTrue(text.contains("12.5"), text);
	}

	/** 4.4: doubling the design should roughly double the work. */
	@ParameterizedTest
	@ValueSource(strings = { "svg", "pdf", "gcode", "tsv" })
	void textExportIsNotQuadratic(String extension) {
		allocatedByExport(extension, 100); // load classes
		double growth = allocatedByExport(extension, 8000) / (double) allocatedByExport(extension, 4000);
		assertTrue(growth < 2.8, "twice the stitches allocates " + growth + " times the memory");
	}

	private static long allocatedByExport(String extension, int stitches) {
		ArrayList<PVector> path = new ArrayList<>();
		ArrayList<Integer> colors = new ArrayList<>();
		for (int i = 0; i < stitches; i++) {
			path.add(new PVector(i % 100, i % 90));
			colors.add(BLACK);
		}
		float[] bounds = { 0, 0, SIZE, SIZE };
		var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		long before = threads.getCurrentThreadAllocatedBytes();
		switch (extension) {
			case "svg" -> PEmbroiderWriter.SVG.svgString(bounds, path, colors, null);
			case "pdf" -> PEmbroiderWriter.PDF.pdfString(bounds, path, colors, null);
			case "gcode" -> PEmbroiderWriter.GCODE.gcodeString(bounds, path, colors);
			default -> PEmbroiderWriter.TSV.tsvString(bounds, path, colors);
		}
		return threads.getCurrentThreadAllocatedBytes() - before;
	}

	// ---- 5 the write() entry points

	@Test
	void missingExtensionIsReportedClearly() {
		try {
			PEmbroiderWriter.write("design", list(poly(10, 10, 20, 20)), list(BLACK), SIZE, SIZE);
		} catch (ArrayIndexOutOfBoundsException e) {
			fail("the extension isn't checked", e);
		} catch (RuntimeException e) {
			// a deliberate error is fine
		}
	}

	@Test
	void fileNameIsUsedAsGiven() throws IOException {
		output("upper.dst"); // the same file, on a case-insensitive disk
		write("upper.DST", list(poly(10, 10, 20, 20)), list(BLACK), false);
		try (var files = Files.list(OUTPUT)) {
			assertTrue(files.anyMatch(f -> f.getFileName().toString().equals("upper.DST")));
		}
	}

	@Test
	void boundsOfARotatedDesignContainIt() throws IOException {
		PEmbroiderWriter.TRANSFORM.rotate((float) Math.PI / 4);
		String svg = new String(export("rotated.svg", poly(0, 0, SIZE, 0, SIZE, SIZE, 0, SIZE)), ISO_8859_1);
		Matcher box = Pattern.compile("viewBox=\"(\\S+) (\\S+) (\\S+) (\\S+)\"").matcher(svg);
		assertTrue(box.find());
		double diagonal = SIZE * Math.sqrt(2);
		assertEquals(-diagonal / 2, Double.parseDouble(box.group(1)), 1, "left");
		assertEquals(0, Double.parseDouble(box.group(2)), 1, "top");
		assertEquals(diagonal, Double.parseDouble(box.group(3)), 1, "width");
		assertEquals(diagonal, Double.parseDouble(box.group(4)), 1, "height");
	}

	@Test
	void writingAGraphicsKeepsItsConnectingLinesSetting() throws IOException {
		Path file = output("setting.svg");
		PEmbroiderGraphics e = embroidery();
		e.setPath(file.toString());
		e.toggleConnectingLines(false);
		assertTrue(e.NO_CONNECT);
		e.line(10, 10, 15, 10);
		e.line(60, 10, 65, 10);
		PEmbroiderWriter.write(e);
		assertEquals(2, count(Files.readString(file), "<path"));
	}

	/** 6.1: settings from a failed export must not affect the next one. */
	@Test
	void failedExportLeavesNoStateBehind() {
		PEmbroiderWriter.TRANSFORM = null;
		ArrayList<Integer> missingColors = new ArrayList<>();
		assertThrows(RuntimeException.class,
				() -> PEmbroiderWriter.write("design.dst", list(poly(10, 10, 20, 20)), missingColors, SIZE, SIZE));
		assertNull(PEmbroiderWriter.TRANSFORM);
	}

	/** 6.3 */
	@Test
	void failureToWriteIsReported() {
		String file = OUTPUT.resolve("no such folder").resolve("design.dst").toString();
		assertThrows(Exception.class,
				() -> PEmbroiderWriter.write(file, list(poly(10, 10, 20, 20)), list(BLACK), SIZE, SIZE));
	}
}
