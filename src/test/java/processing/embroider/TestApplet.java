package processing.embroider;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import processing.awt.PGraphicsJava2D;
import processing.core.PApplet;
import processing.core.PGraphics;
import processing.core.PImage;
import processing.core.PVector;

/**
 * A sketch that never opens a window. It records what the library asks of it, and
 * redirects anything saved by the library into {@link #OUTPUT}.
 */
class TestApplet extends PApplet {

	static final Path OUTPUT = Path.of("target", "test-output").toAbsolutePath();

	/** Dimensions of every raster the library has allocated. */
	final List<int[]> rasters = new ArrayList<>();
	/** Every path the library has tried to save an image to. */
	final List<String> savedImages = new ArrayList<>();
	int linesDrawn = 0;
	/** Number of raster pixels that may be read before the test is failed. */
	long pixelReadBudget = Long.MAX_VALUE;

	TestApplet() {
		randomSeed(1);
		g = createGraphics(10, 10);
		rasters.clear();
	}

	static PEmbroiderGraphics embroidery() {
		return new PEmbroiderGraphics(new TestApplet(), 200, 200);
	}

	static TestApplet appletOf(PEmbroiderGraphics e) {
		return (TestApplet) e.app;
	}

	/** Path for an exported file, after deleting any left by an earlier run. */
	static Path output(String name) throws IOException {
		Files.createDirectories(OUTPUT);
		Path path = OUTPUT.resolve(name);
		Files.deleteIfExists(path);
		return path;
	}

	static ArrayList<PVector> poly(float... xy) {
		ArrayList<PVector> poly = new ArrayList<>();
		for (int i = 0; i < xy.length; i += 2) {
			poly.add(new PVector(xy[i], xy[i + 1]));
		}
		return poly;
	}

	static ArrayList<PVector> squareAt(float x, float y, float size) {
		return poly(x, y, x + size, y, x + size, y + size, x, y + size);
	}

	@SafeVarargs
	static <T> ArrayList<T> list(T... items) {
		return new ArrayList<>(List.of(items));
	}

	/** A black image with the given number of white pixels, in rows from the top. */
	static PImage image(int width, int height, int whitePixels) {
		PImage image = new PImage(width, height, RGB);
		for (int i = 0; i < image.pixels.length; i++) {
			image.pixels[i] = i < whitePixels ? 0xFFFFFFFF : 0xFF000000;
		}
		return image;
	}

	@Override
	public PGraphics createGraphics(int w, int h) {
		rasters.add(new int[] { w, h });
		PGraphicsJava2D pg = new PGraphicsJava2D() {
			@Override
			public int get(int x, int y) {
				if (--pixelReadBudget < 0) {
					throw new AssertionError("pixel read budget exhausted");
				}
				return super.get(x, y);
			}
		};
		pg.setParent(this);
		pg.setPrimary(false);
		pg.setSize(w, h);
		return pg;
	}

	@Override
	public void line(float x0, float y0, float x1, float y1) {
		linesDrawn++;
	}

	@Override
	public File sketchFile(String where) {
		savedImages.add(where);
		return OUTPUT.resolve(new File(where).getName()).toFile();
	}

	@Override
	public String savePath(String where) {
		return sketchFile(where).toString();
	}

	/** PApplet.exit() only schedules an exit, so carrying on afterwards is realistic. */
	@Override
	public void exit() {
	}
}
