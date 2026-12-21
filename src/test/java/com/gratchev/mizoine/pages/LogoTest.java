package com.gratchev.mizoine.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
