package processing.embroider;

import static org.junit.jupiter.api.Assertions.*;
import static processing.embroider.TestApplet.*;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import processing.core.PConstants;
import processing.core.PFont;
import processing.core.PGraphics;
import processing.core.PImage;
import processing.core.PShape;
import processing.core.PVector;

/**
 * Bugs reported at https://github.com/CreativeInquiry/PEmbroider/issues. Each section
 * gives the number of the issue.
 */
class ReportedIssuesTest {

	private static PEmbroiderGraphics embroidery(int pixelDensity) {
		TestApplet app = new TestApplet();
		app.noiseSeed(1);
		app.pixelDensity = pixelDensity;
		PEmbroiderGraphics e = new PEmbroiderGraphics(app, 200, 200);
		e.hatchSpacing(5);
		return e;
	}

	/** A white square and circle on black, drawn by the sketch. */
	private static PGraphics drawing(PEmbroiderGraphics e) {
		PGraphics pg = e.app.createGraphics(200, 200);
		pg.beginDraw();
		pg.noSmooth();
		pg.background(0);
		pg.noStroke();
		pg.fill(255);
		pg.rect(20, 20, 60, 80);
		pg.rect(110, 40, 70, 120);
		pg.endDraw();
		return pg;
	}

	private static List<PVector> thread(List<PVector> path) {
		List<PVector> points = new ArrayList<>();
		for (int i = 1; i < path.size(); i++) {
			int n = 1 + (int) path.get(i - 1).dist(path.get(i));
			for (int j = 0; j <= n; j++) {
				points.add(PVector.lerp(path.get(i - 1), path.get(i), (float) j / n));
			}
		}
		return points;
	}

	private static Rectangle2D bounds(List<List<PVector>> paths) {
		Rectangle2D bounds = null;
		for (List<PVector> path : paths) {
			for (PVector p : path) {
				if (bounds == null) {
					bounds = new Rectangle2D.Double(p.x, p.y, 0, 0);
				}
				bounds.add(p.x, p.y);
			}
		}
		return bounds;
	}

	private static double distance(PVector p, List<PVector> path) {
		double distance = Double.MAX_VALUE;
		for (int i = 1; i < path.size(); i++) {
			distance = Math.min(distance, PEmbroiderGraphics.pointDistanceToSegment(p, path.get(i - 1), path.get(i)));
		}
		return distance;
	}

	// ---- #114, #115: high-density displays

	enum Drawing {
		RASTER_PARALLEL {
			void draw(PEmbroiderGraphics e) {
				e.hatchBackend(PEmbroiderGraphics.FORCE_RASTER);
				shape(e, PEmbroiderGraphics.PARALLEL);
			}
		},
		CONCENTRIC {
			void draw(PEmbroiderGraphics e) {
				shape(e, PEmbroiderGraphics.CONCENTRIC);
			}
		},
		SPIRAL {
			void draw(PEmbroiderGraphics e) {
				shape(e, PEmbroiderGraphics.SPIRAL);
			}
		},
		SATIN {
			void draw(PEmbroiderGraphics e) {
				shape(e, PEmbroiderGraphics.SATIN);
			}
		},
		PERLIN {
			void draw(PEmbroiderGraphics e) {
				shape(e, PEmbroiderGraphics.PERLIN);
			}
		},
		DRUNK {
			void draw(PEmbroiderGraphics e) {
				e.hatchBackend(PEmbroiderGraphics.FORCE_RASTER);
				shape(e, PEmbroiderGraphics.DRUNK);
			}
		},
		TANGENT_STROKE {
			void draw(PEmbroiderGraphics e) {
				stroke(e, PEmbroiderGraphics.TANGENT);
			}
		},
		PERPENDICULAR_STROKE {
			void draw(PEmbroiderGraphics e) {
				stroke(e, PEmbroiderGraphics.PERPENDICULAR);
			}
		},
		ANGLED_STROKE {
			void draw(PEmbroiderGraphics e) {
				stroke(e, PEmbroiderGraphics.ANGLED);
			}
		},
		INNER_STROKE {
			void draw(PEmbroiderGraphics e) {
				e.strokeLocation(PEmbroiderGraphics.INSIDE);
				stroke(e, PEmbroiderGraphics.TANGENT);
			}
		},
		CULLED {
			void draw(PEmbroiderGraphics e) {
				e.fill(255, 0, 0);
				e.beginCull();
				e.rect(20, 20, 100, 100);
				e.rect(80, 80, 100, 100);
				e.endCull();
			}
		},
		COLOR_OPTIMIZED {
			void draw(PEmbroiderGraphics e) {
				e.beginOptimize(1, 0, 0);
				for (int i = 0; i < 3; i++) {
					e.stroke(i % 2 * 255);
					e.line(20, 20 + 50 * i, 150, 20 + 50 * i);
				}
				e.endOptimize();
			}
		},
		TEXT {
			void draw(PEmbroiderGraphics e) {
				e.TEXT_OPTIMIZE_PER_CHAR = false;
				e.textFont(e.app.createFont("SansSerif", 60));
				e.textSize(60);
				e.text("ab", 40, 100);
			}
		},
		IMAGE {
			void draw(PEmbroiderGraphics e) {
				e.fill(0);
				e.image(TestApplet.image(100, 100, 5000), 20, 20);
			}
		},
		SHAPE {
			void draw(PEmbroiderGraphics e) {
				PShape shape = new PShape(e.app.g, PConstants.RECT, 0, 0, 60, 80);
				shape.width = 60;
				shape.height = 80;
				e.fill(0);
				e.shape(shape, 20, 20);
			}
		},
		OWN_GRAPHICS {
			void draw(PEmbroiderGraphics e) {
				e.fill(0);
				e.image(drawing(e), 0, 0);
			}
		},
		OWN_GRAPHICS_HATCHED {
			void draw(PEmbroiderGraphics e) {
				for (int mode : new int[] { PEmbroiderGraphics.PARALLEL, PEmbroiderGraphics.CONCENTRIC,
						PEmbroiderGraphics.SATIN }) {
					e.hatchMode(mode);
					e.hatchRaster(drawing(e), 0, 0);
				}
			}
		},
		SPINE {
			void draw(PEmbroiderGraphics e) {
				PEmbroiderHatchSpine.hatchSpine(drawing(e));
			}
		},
		SPINE_SMOOTH {
			void draw(PEmbroiderGraphics e) {
				PEmbroiderHatchSpine.hatchSpineSmooth(drawing(e));
			}
		},
		SPINE_FIELD {
			void draw(PEmbroiderGraphics e) {
				PEmbroiderHatchSpine.hatchSpineVF(drawing(e));
			}
		};

		abstract void draw(PEmbroiderGraphics e);

		static void shape(PEmbroiderGraphics e, int mode) {
			e.noStroke();
			e.fill(0);
			e.hatchMode(mode);
			e.beginShape();
			for (PVector p : poly(40, 40, 160, 40, 160, 90, 95, 90, 95, 160, 40, 160)) {
				e.vertex(p.x, p.y);
			}
			e.endShape(true);
		}

		static void stroke(PEmbroiderGraphics e, int mode) {
			e.noFill();
			e.strokeMode(mode);
			e.strokeWeight(12);
			e.strokeSpacing(4);
			e.rect(40, 40, 100, 80);
		}
	}

	@ParameterizedTest
	@EnumSource(Drawing.class)
	void designDoesNotDependOnThePixelDensity(Drawing drawing) {
		PEmbroiderGraphics normal = embroidery(1);
		drawing.draw(normal);
		assertFalse(normal.polylines.isEmpty());
		PEmbroiderGraphics dense = embroidery(2);
		drawing.draw(dense);
		assertEquals(normal.polylines, dense.polylines);
		assertEquals(normal.colors, dense.colors);
	}

	// ---- #112: text cut off

	@ParameterizedTest
	@ValueSource(strings = { "\u00c9i", "f", "jf", "Wisdom" })
	void textIsNotCutOff(String text) {
		Font font = new Font(Font.SERIF, Font.BOLD | Font.ITALIC, 80);
		PEmbroiderGraphics e = embroidery(1);
		e.textFont(new PFont(font, true));
		e.textSize(80);
		e.textAlign(PConstants.LEFT, PConstants.BASELINE);
		e.noFill();
		e.text(text, 50, 120);
		Rectangle2D ink = font.createGlyphVector(new FontRenderContext(null, true, true), text).getVisualBounds();
		Rectangle2D stitched = bounds(e.polylines);
		assertAll(
				() -> assertEquals(50 + ink.getMinX(), stitched.getMinX(), 3, "left"),
				() -> assertEquals(120 + ink.getMinY(), stitched.getMinY(), 3, "top"),
				() -> assertEquals(50 + ink.getMaxX(), stitched.getMaxX(), 3, "right"),
				() -> assertEquals(120 + ink.getMaxY(), stitched.getMaxY(), 3, "bottom"));
	}

	@Test
	void everyLineOfTextIsDrawn() {
		PEmbroiderGraphics e = embroidery(1);
		e.textFont(new PFont(new Font(Font.SANS_SERIF, Font.PLAIN, 40), true));
		e.textSize(40);
		e.noFill();
		e.text("H", 50, 60);
		Rectangle2D one = bounds(e.polylines);
		e.clear();
		e.text("H\nH", 50, 60);
		Rectangle2D two = bounds(e.polylines);
		assertEquals(2, e.polylines.size());
		assertEquals(one.getMinY(), two.getMinY(), 0.01);
		assertTrue(two.getMaxY() > one.getMaxY() + one.getHeight());
	}

	// ---- #108: concentric fill of an image

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void concentricFillDoesNotRepeatTheEdgeOfAnImage(boolean holes) {
		PImage image = image(150, 150, 150 * 150);
		if (holes) {
			for (int y = 0; y < 150; y++) {
				for (int x = 0; x < 150; x++) {
					if (Math.hypot(x - 40, y - 50) < 15 || Math.hypot(x - 100, y - 90) < 20 || Math.hypot(x - 150, y) < 20) {
						image.pixels[y * 150 + x] = 0xFF000000;
					}
				}
			}
		}
		PEmbroiderGraphics e = embroidery(1);
		e.noStroke();
		e.fill(0);
		e.hatchMode(PEmbroiderGraphics.CONCENTRIC);
		e.image(image, 0, 0);
		int onEdge = 0;
		for (List<PVector> path : e.polylines) {
			for (PVector p : thread(path)) {
				if (p.x < 1.5 && p.y > 20 && p.y < 130) {
					onEdge++;
					break;
				}
			}
		}
		assertEquals(1, onEdge, "paths along the left edge");
	}

	// ---- #69: satin joins separate shapes

	@ParameterizedTest
	@ValueSource(ints = { PEmbroiderGraphics.ZIGZAG, PEmbroiderGraphics.SIGSAG, PEmbroiderGraphics.BOUSTROPHEDON })
	void satinDoesNotJoinSeparateShapes(int mode) {
		PEmbroiderBooleanShapeGraphics shapes = new PEmbroiderBooleanShapeGraphics(600, 600);
		shapes.rect(300, 200, 100, 100);
		shapes.operator(PEmbroiderBooleanShapeGraphics.AND);
		shapes.circle(400, 200, 100);
		shapes.operator(PEmbroiderBooleanShapeGraphics.OR);
		shapes.circle(100, 100, 100);
		shapes.operator(PEmbroiderBooleanShapeGraphics.XOR);
		shapes.circle(150, 100, 100);
		shapes.operator(PEmbroiderBooleanShapeGraphics.OR);
		shapes.circle(100, 250, 100);
		shapes.circle(150, 250, 100);
		shapes.rect(300, 50, 100, 100);
		shapes.operator(PEmbroiderBooleanShapeGraphics.DIFFERENCE);
		shapes.circle(400, 50, 100);

		PEmbroiderGraphics e = new PEmbroiderGraphics(new TestApplet(), 600, 600);
		e.fill(0);
		e.noStroke();
		e.hatchMode(PEmbroiderGraphics.SATIN);
		e.satinMode(mode);
		e.image(shapes, 0, 0);
		PImage mask = shapes.get();
		for (List<PVector> path : e.polylines) {
			int outside = 0;
			for (PVector p : thread(path)) {
				outside = (mask.get((int) p.x, (int) p.y) & 255) > 128 ? 0 : outside + 1;
				assertTrue(outside < 15, "thread crosses a gap at " + p);
			}
		}
	}

	@Test
	void satinKeepsThinDiagonalLinesWhole() {
		PEmbroiderGraphics e = embroidery(1);
		PGraphics pg = e.app.createGraphics(200, 200);
		pg.beginDraw();
		pg.background(0);
		pg.stroke(255);
		pg.strokeWeight(4);
		pg.line(133, 27, 67, 173);
		pg.endDraw();
		e.hatchSpacing(4);
		e.hatchMode(PEmbroiderGraphics.SATIN);
		e.hatchRaster(pg);
		assertEquals(1, e.polylines.size());
	}

	// ---- #101: open strokes are closed

	@Test
	void openPerpendicularStrokeStaysOpen() {
		PEmbroiderGraphics e = new PEmbroiderGraphics(new TestApplet(), 1000, 800);
		e.strokeMode(PEmbroiderGraphics.PERPENDICULAR);
		e.strokeWeight(20);
		e.strokeSpacing(4);
		e.noFill();
		List<PVector> path = poly(250, 470, 525, 550, 900, 470, 900, 650, 250, 600);
		e.beginShape();
		path.forEach(p -> e.vertex(p.x, p.y));
		e.endShape();
		for (List<PVector> stitches : e.polylines) {
			for (PVector p : thread(stitches)) {
				assertTrue(distance(p, path) < 16, "thread away from the stroke at " + p);
			}
		}
	}

	// ---- #79: spine hatching

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void spineHatchHasNoOutlineWithoutAStroke(boolean smooth) {
		PEmbroiderGraphics e = embroidery(1);
		e.fill(255, 0, 0);
		e.noStroke();
		if (smooth) {
			PEmbroiderHatchSpine.hatchSpineSmooth(drawing(e));
		} else {
			PEmbroiderHatchSpine.hatchSpineVF(drawing(e));
		}
		assertFalse(e.polylines.isEmpty());
		List<PVector> outline = poly(20, 20, 80, 20, 80, 100, 20, 100, 20, 20);
		for (List<PVector> path : e.polylines) {
			List<PVector> thread = thread(path);
			long near = thread.stream().filter(p -> distance(p, outline) < 2).count();
			assertTrue(near < 100, "outline drawn");
		}
	}

	@Test
	void spineHatchOfACircleDoesNotGetStuck() {
		PEmbroiderGraphics e = embroidery(1);
		PGraphics pg = e.app.createGraphics(200, 200);
		pg.beginDraw();
		pg.background(0);
		pg.noStroke();
		pg.fill(255);
		pg.circle(100, 100, 150);
		pg.endDraw();
		e.toggleResample(false);
		PEmbroiderHatchSpine.hatchSpineVF(pg);
		for (List<PVector> path : e.polylines) {
			double length = 0;
			for (int i = 1; i < path.size(); i++) {
				length += path.get(i - 1).dist(path.get(i));
			}
			Rectangle2D b = bounds(List.of(path));
			double size = Math.hypot(b.getWidth(), b.getHeight());
			double l = length;
			assertTrue(length < 4 * size + 10, () -> l + " of thread in a path of size " + size + ", " + path.size() + " points");
		}
	}
}
