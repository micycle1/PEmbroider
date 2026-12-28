package processing.embroider;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads exported designs the way that an embroidery machine would, following the
 * published formats rather than the library's writers. Coordinates are in tenths of a
 * millimetre, with y pointing down as it does in a sketch.
 */
class StitchFile {

	/** Where the needle is after a command. */
	record Step(double x, double y, int block, boolean stitched) {
	}

	final List<Step> steps = new ArrayList<>();
	/** Thread color (RGB) of each block; empty if the format doesn't store colors. */
	final List<Integer> colors = new ArrayList<>();
	private double x = 0;
	private double y = 0;
	private int block = 0;

	static StitchFile read(Path path) throws IOException {
		byte[] file = Files.readAllBytes(path);
		String name = path.getFileName().toString();
		StitchFile design = new StitchFile();
		switch (name.substring(name.lastIndexOf('.') + 1)) {
			case "dst" -> design.readDst(file);
			case "exp" -> design.readExp(file);
			case "jef" -> design.readJef(file);
			case "xxx" -> design.readXxx(file);
			case "vp3" -> design.readVp3(ByteBuffer.wrap(file));
			case "pec" -> design.readPec(file, 8);
			case "pes" -> design.readPec(file, littleEndian(file).getInt(8));
			case "svg" -> design.readSvg(new String(file, ISO_8859_1));
			case "pdf" -> design.readPdf(new String(file, ISO_8859_1));
			case "gcode" -> design.readGcode(new String(file, ISO_8859_1));
			case "tsv" -> design.readTsv(new String(file, ISO_8859_1));
			default -> throw new IllegalArgumentException(name);
		}
		return design;
	}

	int blocks() {
		return block + 1;
	}

	private void move(double dx, double dy, boolean stitched) {
		moveTo(x + dx, y + dy, stitched);
	}

	private void moveTo(double newX, double newY, boolean stitched) {
		x = newX;
		y = newY;
		steps.add(new Step(x, y, block, stitched));
	}

	private static ByteBuffer littleEndian(byte[] file) {
		return ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
	}

	private void readDst(byte[] file) {
		for (int i = 512; i + 2 < file.length; i += 3) {
			int b0 = file[i];
			int b1 = file[i + 1];
			int b2 = file[i + 2];
			if ((b2 & 0xFF) == 0xF3) {
				break;
			}
			if ((b2 & 0xC3) == 0xC3) {
				block++;
				continue;
			}
			int dx = trit(b0, 0, 1) + 9 * trit(b0, 2, 3) + 3 * trit(b1, 0, 1) + 27 * trit(b1, 2, 3) + 81 * trit(b2, 2, 3);
			int up = trit(b0, 7, 6) + 9 * trit(b0, 5, 4) + 3 * trit(b1, 7, 6) + 27 * trit(b1, 5, 4) + 81 * trit(b2, 5, 4);
			move(dx, -up, (b2 & 0x80) == 0);
		}
	}

	private static int trit(int b, int plus, int minus) {
		return (b >> plus & 1) - (b >> minus & 1);
	}

	private void readExp(byte[] file) {
		for (int i = 0; i + 1 < file.length; i += 2) {
			if (file[i] != (byte) 0x80) {
				move(file[i], -file[i + 1], true);
				continue;
			}
			int command = file[i + 1];
			i += 2;
			if (command == 1) {
				block++;
			} else if (command == 4) {
				move(file[i], -file[i + 1], false);
			}
		}
	}

	private void readJef(byte[] file) {
		ByteBuffer header = littleEndian(file);
		for (int i = 0; i < header.getInt(24); i++) {
			colors.add(PEmbroiderWriter.JEF.get_thread_color(header.getInt(0x74 + 4 * i)));
		}
		for (int i = header.getInt(0);; i += 2) {
			if (file[i] != (byte) 0x80) {
				move(file[i], -file[i + 1], true);
				continue;
			}
			int command = file[i + 1];
			if (command == 0x10) {
				break;
			}
			if (command == 1) {
				block++;
			}
			i += 2;
			move(file[i], -file[i + 1], false);
		}
	}

	private void readXxx(byte[] file) {
		String text = new String(file, ISO_8859_1);
		int end = text.indexOf("\u007f\u007f\u0002\u0014");
		assertEquals(end, littleEndian(file).getInt(0xFC), "position of the end");
		int i = 0x100;
		while (i < end) {
			if (file[i] == 0x7F) {
				if (file[i + 1] == 8) {
					block++;
				}
				move(file[i + 2], -file[i + 3], false);
				i += 4;
			} else if (file[i] == 0x7D) {
				move(littleEndian(file).getShort(i + 1), -littleEndian(file).getShort(i + 3), true);
				i += 5;
			} else {
				move(file[i], -file[i + 1], true);
				i += 2;
			}
		}
		for (int j = 0; j <= block; j++) {
			colors.add(ByteBuffer.wrap(file).getInt(end + 6 + 4 * j) & 0xFFFFFF);
		}
	}

	private static String string(ByteBuffer file) {
		byte[] bytes = new byte[file.getShort()];
		file.get(bytes);
		return new String(bytes, ISO_8859_1);
	}

	private static void skip(ByteBuffer file, int bytes) {
		file.position(file.position() + bytes);
	}

	private void readVp3(ByteBuffer file) {
		skip(file, 6);
		string(file); // producer
		skip(file, 7);
		string(file); // notes
		skip(file, 5 * 4 + 5);
		skip(file, 7);
		double centerX = file.getInt() / 100.0;
		double centerY = file.getInt() / 100.0;
		skip(file, 3 + 6 * 4);
		string(file); // notes
		skip(file, 2 + 4 * 4 + 6);
		string(file); // producer
		int blocks = file.getShort();
		for (block = 0; block < blocks; block++) {
			skip(file, 7);
			x = centerX + file.getInt() / 100.0;
			y = centerY - file.getInt() / 100.0;
			skip(file, 2);
			colors.add((file.get() & 0xFF) << 16 | file.getShort() & 0xFFFF);
			skip(file, 5);
			string(file); // catalog number
			string(file); // description
			string(file); // brand
			skip(file, 2 * 4 + 3);
			int end = file.getInt();
			end += file.position();
			skip(file, 3);
			while (file.position() < end) {
				int dx = file.get();
				int dy = file.get();
				if (dx == (byte) 0x80 && dy == 1) {
					dx = file.getShort();
					dy = file.getShort();
					skip(file, 2);
				}
				move(dx, dy, true);
			}
			skip(file, 1);
		}
		block--;
	}

	/** Reads the part of a file that Brother machines use, which PES and PEC have in common. */
	private void readPec(byte[] file, int start) {
		int count = (file[start + 48] & 0xFF) + 1;
		for (int i = 0; i < count; i++) {
			colors.add(switch (file[start + 49 + i]) {
				case 5 -> 0xEC0000;
				case 20 -> 0x000000;
				default -> -1; // the tests only use two threads
			});
		}
		int i = start + 512 + 20;
		int[] d = new int[2];
		while ((file[i] & 0xFF) != 0xFF) {
			if ((file[i] & 0xFF) == 0xFE) {
				block++;
				i += 3;
				continue;
			}
			boolean stitched = true;
			for (int axis = 0; axis < 2; axis++) {
				if (file[i] < 0) { // long form: 12 bits, after flags for a jump or trim
					stitched &= (file[i] & 0x30) == 0;
					d[axis] = ((file[i] & 0x0F) << 8 | file[i + 1] & 0xFF) << 20 >> 20;
					i += 2;
				} else {
					d[axis] = file[i] << 25 >> 25;
					i++;
				}
			}
			move(d[0], d[1], stitched);
		}
	}

	/** Starts a new block if the color is different from the last. */
	private void useColor(int color) {
		if (!colors.isEmpty() && colors.get(block) != color) {
			block++;
		}
		if (colors.size() == block) {
			colors.add(color);
		}
	}

	private void readSvg(String svg) {
		Matcher path = Pattern.compile("<path fill=\"none\" stroke=\"#(\\w{6})\" d=\"M([^\"]*)\"/>").matcher(svg);
		while (path.find()) {
			useColor(Integer.parseInt(path.group(1), 16));
			for (String point : path.group(2).split(" L")) {
				String[] xy = point.split(",");
				moveTo(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]), true);
			}
		}
	}

	/** The origin of a PDF is the bottom left corner of the design. */
	private void readPdf(String pdf) {
		Matcher operator = Pattern.compile("(\\S+) (\\S+) (?:(\\S+) SC|([ml]) )").matcher(pdf);
		while (operator.find()) {
			if (operator.group(3) != null) {
				int color = 0;
				for (int i = 1; i <= 3; i++) {
					color = color << 8 | (int) Math.round(Double.parseDouble(operator.group(i)) * 255);
				}
				useColor(color);
			} else {
				moveTo(Double.parseDouble(operator.group(1)), Double.parseDouble(operator.group(2)), true);
			}
		}
	}

	private void readGcode(String gcode) {
		Matcher move = Pattern.compile("(G[01]) X(\\S+) Y(\\S+)").matcher(gcode);
		while (move.find()) {
			boolean lifted = move.group(1).equals("G0");
			if (lifted && !steps.isEmpty()) {
				block++;
			}
			moveTo(Double.parseDouble(move.group(2)), -Double.parseDouble(move.group(3)), !lifted);
		}
	}

	private void readTsv(String tsv) {
		for (String line : tsv.split("\n")) {
			String[] cells = line.split("\t");
			if (cells[0].equals("COLOR")) {
				useColor(Integer.parseInt(cells[1].substring(1), 16));
			} else if (cells[0].equals("STITCH")) {
				moveTo(Double.parseDouble(cells[1]), Double.parseDouble(cells[2]), true);
			}
		}
	}
}
