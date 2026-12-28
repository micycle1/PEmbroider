package processing.embroider;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import processing.core.PImage;
import processing.core.PVector;

/**
 * Runs code that may never return, or may exhaust the heap, in its own JVM. Neither
 * can be stopped reliably from within the test JVM.
 */
class Isolated {

	private static final int TIMEOUT_SECONDS = 15;

	enum Scenario {
		COLOR_OPTIMIZE_ONE_COLOR {
			@Override
			void run() {
				optimizeColors(0, 0, 0);
			}
		},
		COLOR_OPTIMIZE_DISTINCT_COLORS {
			@Override
			void run() {
				optimizeColors(0, 100, 200);
			}
		},
		DRUNK_WALK_IN_TINY_POLYGON {
			@Override
			void run() {
				TestApplet.embroidery().hatchDrunkWalk(TestApplet.squareAt(0, 0, 1), 5000, 10);
			}
		},
		RESAMPLE_TO_NEGATIVE_COUNT {
			@Override
			void run() {
				try {
					TestApplet.embroidery().resampleN(TestApplet.poly(0, 0, 100, 0), -1);
				} catch (IllegalArgumentException e) {
					// rejecting it is fine
				}
			}
		},
		SPLINE_WITH_REPEATED_POINT {
			@Override
			void run() {
				PEmbroiderGraphics e = TestApplet.embroidery();
				e.curveTightness(1);
				e.beginShape();
				e.curveVertex(0, 0);
				e.curveVertex(600, 0);
				e.curveVertex(600, 0);
				e.curveVertex(700, 0);
			}
		},
		SATIN_WITH_MANY_PARTS {
			@Override
			void run() {
				TestApplet.embroidery();
				PEmbroiderHatchSatin.Im dots = new PEmbroiderHatchSatin.Im(8000, 1);
				for (int x = 0; x < dots.w; x += 2) {
					dots.set(x, 0, 1);
				}
				if (PEmbroiderHatchSatin.satinStitchesMultiple(dots).size() != 4000) {
					throw new AssertionError("not every dot was stitched");
				}
			}
		},
		/** Random blobs, which can touch the edges of the image and have holes, in both satin modes. */
		SATIN_OF_RANDOM_SHAPES {
			@Override
			void run() {
				PEmbroiderGraphics e = TestApplet.embroidery();
				for (int seed = 0; seed < 3000; seed++) {
					java.util.Random random = new java.util.Random(seed);
					PEmbroiderHatchSatin.Im shape = new PEmbroiderHatchSatin.Im(5 + random.nextInt(25), 5 + random.nextInt(25));
					for (int i = random.nextInt(12); i >= 0; i--) {
						int left = random.nextInt(shape.w);
						int top = random.nextInt(shape.h);
						int value = random.nextInt(4) == 0 ? 0 : 1;
						int right = Math.min(shape.w, left + 1 + random.nextInt(15));
						int bottom = Math.min(shape.h, top + 1 + random.nextInt(15));
						for (int y = top; y < bottom; y++) {
							for (int x = left; x < right; x++) {
								shape.set(x, y, value);
							}
						}
					}
					PEmbroiderHatchSatin.bridgeHoles(shape);
					for (int mode : new int[] { PEmbroiderGraphics.ZIGZAG, PEmbroiderGraphics.BOUSTROPHEDON }) {
						e.satinMode(mode);
						System.out.println("seed " + seed + ", mode " + mode);
						PEmbroiderHatchSatin.satinStitchesMultiple(e, new PEmbroiderHatchSatin.Im(shape));
					}
				}
			}
		},
		DENSE_ISOLINES {
			@Override
			void run() {
				// 4MB per threshold raster; every one of the 100 at once needs 400MB
				PEmbroiderTrace.findIsolines(new PImage(1000, 1000, processing.core.PConstants.RGB), 100, 1);
			}
		};

		abstract void run();
	}

	private static void optimizeColors(int... grays) {
		PEmbroiderGraphics e = TestApplet.embroidery();
		e.beginOptimize(1, 5, 999);
		for (int i = 0; i < grays.length; i++) {
			e.stroke(grays[i]);
			e.line(i * 20, i * 20, i * 20 + 10, i * 20 + 10);
		}
		e.endOptimize();
	}

	/** Fails unless the scenario completes normally, in reasonable time, in a 200MB heap. */
	static void assertCompletes(Scenario scenario) throws IOException, InterruptedException {
		Files.createDirectories(TestApplet.OUTPUT);
		Path log = TestApplet.OUTPUT.resolve(scenario + ".log");
		List<String> command = new ArrayList<>();
		command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
		command.add("-Xmx200m");
		command.add("-Djava.awt.headless=true");
		command.add("-cp");
		command.add(System.getProperty("java.class.path"));
		command.add(Isolated.class.getName());
		command.add(scenario.name());
		Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(new File(log.toString())).start();
		try {
			if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				fail(scenario + " was still running after " + TIMEOUT_SECONDS + "s");
			}
		} finally {
			process.destroyForcibly().waitFor();
		}
		if (process.exitValue() != 0) {
			String output = Files.readString(log);
			fail(scenario + " failed:\n" + output.substring(0, Math.min(1500, output.length())));
		}
	}

	public static void main(String[] args) {
		try {
			Scenario.valueOf(args[0]).run();
			System.exit(0);
		} catch (Throwable t) {
			t.printStackTrace();
			System.exit(1);
		}
	}

	/** Fails the test once its points have been copied more than a set number of times. */
	@SuppressWarnings("serial")
	static class CountedPoint extends PVector {
		private final int[] copiesLeft;

		CountedPoint(float x, float y, int[] copiesLeft) {
			super(x, y);
			this.copiesLeft = copiesLeft;
		}

		@Override
		public PVector copy() {
			if (--copiesLeft[0] < 0) {
				throw new AssertionError("point copy budget exhausted");
			}
			return super.copy();
		}
	}
}
