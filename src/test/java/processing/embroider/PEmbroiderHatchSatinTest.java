package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import processing.core.PImage;
import processing.core.PVector;
import processing.embroider.PEmbroiderHatchSatin.Im;
import processing.embroider.PEmbroiderHatchSatin.Pt;

/** Section numbers refer to the code review that reported each bug. */
class PEmbroiderHatchSatinTest {

	private PEmbroiderGraphics e;

	@BeforeEach
	void setUp() {
		e = embroidery();
	}

	// ---- 2.6 empty masks

	@Test
	void emptyMaskHasNoStitches() {
		assertEquals(list(), PEmbroiderHatchSatin.hatchSatinRaster(image(50, 50, 0), 4, 5));
	}

	/** The shape isn't empty, but it vanishes when the mask is scaled down. */
	@Test
	void tinyShapeCanBeSatinHatched() {
		e.noStroke();
		e.fill(0);
		e.hatchMode(PEmbroiderGraphics.SATIN);
		assertDoesNotThrow(() -> e.rect(50, 50, 1, 1));
	}

	// ---- 2.7 flood fill

	private static int[] floodfill(Im src, Im dst) {
		int[] area = { 0 };
		PEmbroiderHatchSatin.floodfillQ(new Im(src.w, src.h), src, dst, new Pt(1, 1), area);
		return area;
	}

	@Test
	void floodFillMovesASinglePixel() {
		Im src = new Im(5, 5);
		Im dst = new Im(5, 5);
		src.set(1, 1, 1);
		int[] area = floodfill(src, dst);
		assertEquals(1, area[0], "area");
		assertEquals(1, dst.get(1, 1), "copied");
		assertEquals(0, src.get(1, 1), "removed");
	}

	@Test
	void floodFillCountsEachPixelOnce() {
		Im src = new Im(5, 5);
		src.set(1, 1, 1);
		src.set(2, 1, 1);
		src.set(3, 1, 1);
		assertEquals(3, floodfill(src, new Im(5, 5))[0]);
	}

	// ---- 5 disconnected parts

	@Test
	void manySeparatePartsFitInMemory() throws Exception {
		Isolated.assertCompletes(Isolated.Scenario.SATIN_WITH_MANY_PARTS);
	}

	// ---- 4.1 hole bridging

	@Test
	void bridgingHolesDoesNotAllocateAnImagePerPixel() {
		Im im = new Im(200, 200);
		for (int y = 0; y < im.h; y++) {
			im.set(0, y, 1);
		}
		var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		long before = threads.getCurrentThreadAllocatedBytes();
		PEmbroiderHatchSatin.bridgeHoles(im);
		long allocatedMB = (threads.getCurrentThreadAllocatedBytes() - before) >> 20;
		assertTrue(allocatedMB < 100, allocatedMB + "MB allocated for a 200x200 image");
	}

	/** The left of the slit is checked too, but this hole is next to a gap on its right. */
	@Test
	void slitFromAHoleStopsAtTheOutside() {
		Im im = new Im(12, 12);
		for (int y = 1; y <= 10; y++) {
			for (int x = 1; x <= 10; x++) {
				im.set(x, y, 1);
			}
		}
		for (int x = 6; x <= 10; x++) {
			im.set(x, 6, 0); // a gap that's open on the right
		}
		im.set(5, 7, 0); // the hole
		PEmbroiderHatchSatin.bridgeHoles(im);
		assertEquals(0, im.get(5, 6), "joins the hole to the gap");
		assertEquals(1, im.get(5, 5), "goes no further");
	}

	// ---- 5 angled satin

	@Test
	void satinWithoutAnAngleIsNotRotated() {
		PImage mask = image(60, 60, 0);
		for (int y = 10; y < 50; y++) {
			for (int x = 15; x < 45; x++) {
				mask.pixels[y * 60 + x] = 0xFFFFFFFF;
			}
		}
		assertEquals(PEmbroiderHatchSatin.hatchSatinRaster(mask, 4, 5), PEmbroiderHatchSatin.hatchSatinAngledRaster(mask, 0, 4, 5));
	}

	@Test
	void angledSatinOnlyRotatesTheShape() {
		PImage mask = image(400, 300, 0);
		for (int y = 200; y < 240; y++) {
			for (int x = 320; x < 380; x++) {
				mask.pixels[y * 400 + x] = 0xFFFFFFFF;
			}
		}
		appletOf(e).rasters.clear();
		List<List<PVector>> stitches = PEmbroiderHatchSatin.hatchSatinAngledRaster(mask, 0.6f, 4, 5);
		int[] raster = appletOf(e).rasters.get(0);
		assertTrue(raster[0] < 100 && raster[1] < 100, raster[0] + "x" + raster[1] + " raster for a 60x40 shape");

		List<PVector> points = new ArrayList<>();
		stitches.forEach(points::addAll);
		PEmbroiderGraphics.BBox bounds = e.new BBox(points);
		assertEquals(320, bounds.x, 4, "left");
		assertEquals(200, bounds.y, 4, "top");
		assertEquals(380, bounds.x + bounds.w, 4, "right");
		assertEquals(240, bounds.y + bounds.h, 4, "bottom");
	}

	@Test
	void angledSatinOfAnEmptyMaskHasNoStitches() {
		assertEquals(list(), PEmbroiderHatchSatin.hatchSatinAngledRaster(image(50, 50, 0), 0.6f, 4, 5));
	}

	@Test
	void satinOfRandomShapesFinishes() throws Exception {
		Isolated.assertCompletes(Isolated.Scenario.SATIN_OF_RANDOM_SHAPES);
	}
}
