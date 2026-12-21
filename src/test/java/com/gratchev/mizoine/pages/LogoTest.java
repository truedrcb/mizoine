package com.gratchev.mizoine.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * The logo (ui/mizoine.svg): the first Mizoine's identicon drawn pixel by pixel, each pixel a square of its own
 * shade of one green (f12; redrawn 2026-12-21 on the user's request).
 */
class LogoTest {

	private static final Pattern PIXEL = Pattern.compile(
			"<rect x=\"(\\d+)\" y=\"(\\d+)\" width=\"(\\d+)\" height=\"(\\d+)\" rx=\"(\\d+)\" fill=\"([^\"]+)\"/>");
	private static final int CELL = 35;
	private static final Pattern COLOUR = Pattern.compile("#[0-9a-f]{6}");
	/** The identicon's 11 cells of its 5 × 5 grid, as column and row. */
	private static final List<String> CELLS = List.of("0,0", "1,0", "3,0", "4,0", "2,1", "0,2", "2,2", "4,2", "2,3",
			"1,4", "3,4");
	private static final double GREEN = hue("#90d88c");

	private final String svg = logo();

	@Test
	void everyPixelIsARoundedSquareInItsCellOfTheGrid() {
		final List<String> cells = new ArrayList<>();
		final Matcher pixel = PIXEL.matcher(svg);
		while (pixel.find()) {
			final int x = Integer.parseInt(pixel.group(1)) - 16;
			final int y = Integer.parseInt(pixel.group(2)) - 16;
			final int size = Integer.parseInt(pixel.group(3));
			assertThat(pixel.group(4)).as("a square").isEqualTo(pixel.group(3));
			assertThat(size).as("a thin gap between the pixels").isBetween(32, 34);
			assertThat(Integer.parseInt(pixel.group(5))).as("rounded corners").isBetween(2, size / 3);
			assertThat(x % CELL).as("centred in its cell").isEqualTo((CELL - size) / 2).isEqualTo(y % CELL);
			cells.add(x / CELL + "," + y / CELL);
		}
		assertThat(cells).containsExactlyInAnyOrderElementsOf(CELLS);
		assertThat(svg).doesNotContain("<path").as("no empty border around the grid")
				.contains("viewBox=\"16 16 175 175\"");
	}

	@Test
	void eachPixelHasItsOwnShadeOfTheSameGreenAndSomeAGradient() {
		final List<String> fills = new ArrayList<>();
		final Matcher pixel = PIXEL.matcher(svg);
		while (pixel.find()) {
			fills.add(pixel.group(6));
		}
		assertThat(fills).doesNotHaveDuplicates().contains("#90d88c");
		assertThat(fills).filteredOn(fill -> fill.startsWith("url(#")).hasSizeBetween(2, 6);
		final List<Double> lightness = new ArrayList<>();
		final Matcher colour = COLOUR.matcher(svg);
		while (colour.find()) {
			assertThat(hue(colour.group())).as(colour.group()).isCloseTo(GREEN, Offset.offset(3.0));
			lightness.add(lightness(colour.group()));
		}
		assertThat(Collections.max(lightness) - Collections.min(lightness)).as("the shades differ visibly")
				.isGreaterThanOrEqualTo(0.45);
		for (final String fill : fills) {
			if (fill.startsWith("url(#")) {
				assertThat(svg).contains("<linearGradient id=\"" + fill.substring(5, fill.length() - 1) + "\"");
			}
		}
	}

	/**
	 * The favicon is the logo as a bitmap ({@code tools/favicon/favicon.py}): after a change of the logo it has to be
	 * drawn again. In every size: the logo's cells in their colours, the others transparent.
	 */
	@Test
	void theFaviconShowsTheLogo() throws IOException {
		final List<BufferedImage> icons = favicon();

		assertThat(icons).extracting(BufferedImage::getWidth).containsExactly(16, 32, 48);
		for (final BufferedImage icon : icons) {
			final int cell = icon.getWidth() / 5;
			final int border = (icon.getWidth() - 5 * cell) / 2;
			for (int column = 0; column < 5; column++) {
				for (int row = 0; row < 5; row++) {
					final Color colour = new Color(icon.getRGB(border + column * cell + cell / 2, border + row * cell + cell / 2), true);
					final String where = icon.getWidth() + " px, cell " + column + "," + row;
					assertThat(colour.getAlpha()).as(where).isEqualTo(CELLS.contains(column + "," + row) ? 255 : 0);
					final String fill = fill(column, row);
					if (fill.startsWith("#")) {
						assertThat(colour).as(where).isEqualTo(Color.decode(fill));
					}
				}
			}
		}
	}

	/** @return the logo's fill of a cell: a colour, a gradient's address, or nothing */
	private String fill(final int column, final int row) {
		final Matcher pixel = PIXEL.matcher(svg);
		while (pixel.find()) {
			if ((Integer.parseInt(pixel.group(1)) - 16) / CELL == column && (Integer.parseInt(pixel.group(2)) - 16) / CELL == row) {
				return pixel.group(6);
			}
		}
		return "";
	}

	/** @return the pictures of the icon file, each a PNG */
	private static List<BufferedImage> favicon() throws IOException {
		try (InputStream in = LogoTest.class.getResourceAsStream("/ui/favicon.ico")) {
			final byte[] file = in.readAllBytes();
			final ByteBuffer directory = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
			final List<BufferedImage> icons = new ArrayList<>();
			for (int entry = 6; entry < 6 + 16 * directory.getShort(4); entry += 16) {
				icons.add(ImageIO.read(new ByteArrayInputStream(file, directory.getInt(entry + 12), directory.getInt(entry + 8))));
			}
			return icons;
		}
	}

	private static String logo() {
		try (InputStream in = LogoTest.class.getResourceAsStream("/ui/mizoine.svg")) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static double lightness(final String colour) {
		final int g = Integer.parseInt(colour.substring(3, 5), 16);
		final int b = Integer.parseInt(colour.substring(5, 7), 16);
		return (g + b) / 510.0;
	}

	private static double hue(final String colour) {
		final int r = Integer.parseInt(colour.substring(1, 3), 16);
		final int g = Integer.parseInt(colour.substring(3, 5), 16);
		final int b = Integer.parseInt(colour.substring(5, 7), 16);
		final int max = Math.max(r, Math.max(g, b));
		final double delta = max - Math.min(r, Math.min(g, b));
		assertThat(max).as("green is the brightest of " + colour).isEqualTo(g);
		return 60 * ((b - r) / delta + 2);
	}
}
