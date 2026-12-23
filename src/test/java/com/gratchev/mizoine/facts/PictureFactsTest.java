package com.gratchev.mizoine.facts;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import java.awt.image.BufferedImage;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** f28 step 2 (D2, D3, D5): the facts of a picture, from its EXIF and its header. */
class PictureFactsTest {

	private final Path dir;

	PictureFactsTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	private Path file(final String name, final byte[] content) throws IOException {
		return Files.write(dir.resolve(name), content);
	}

	@Test
	void aPhotoTellsWhenWhereAndWithWhatItWasTaken() throws IOException {
		final Path photo = file("beach.jpg", ExifJpeg.picture()
				.camera("Google", "Pixel 9")
				.taken("2026:07:14 15:32:01", "+02:00")
				.lens("Pixel 9 back camera 6.9mm f/1.68")
				.exposure(1, 120, 168, 100, 100)
				// 54° 7' 24.24" N, 12° 3' 24.12" E
				.position("N", new int[] {54, 7, 2424}, "E", new int[] {12, 3, 2412})
				.jpeg(64, 48));

		assertThat(PictureFacts.of(photo)).hasValueSatisfying(facts -> assertThat(facts.values()).containsExactly(
				Map.entry("type", "image/jpeg"),
				Map.entry("taken", "2026-07-14T15:32:01+02:00"),
				Map.entry("camera", "Google Pixel 9"),
				Map.entry("lens", "Pixel 9 back camera 6.9mm f/1.68"),
				Map.entry("exposure", "1/120 sec, f/1.7, ISO 100"),
				Map.entry("width", 64),
				Map.entry("height", 48),
				Map.entry("position", List.of(54.1234, 12.0567))));
	}

	@Test
	void southAndWestAreNegative() throws IOException {
		final Path photo = file("cape.jpg", ExifJpeg.picture()
				.position("S", new int[] {33, 55, 0}, "W", new int[] {18, 25, 3600}).jpeg(8, 8));

		assertThat(PictureFacts.of(photo).orElseThrow().values()).containsEntry("position", List.of(-33.916667, -18.426667));
	}

	@Test
	void aTimeWithoutOffsetIsTheCamerasClockAsItWas() throws IOException {
		final Path photo = file("old.jpg", ExifJpeg.picture().taken("2009:02:03 04:05:06", null).jpeg(8, 8));

		assertThat(PictureFacts.of(photo).orElseThrow().values()).containsEntry("taken", "2009-02-03T04:05:06");
	}

	@Test
	void aCameraNamedTwiceIsNamedOnce() throws IOException {
		final Path photo = file("c.jpg", ExifJpeg.picture().camera("Canon", "Canon EOS 5D").jpeg(8, 8));

		assertThat(PictureFacts.of(photo).orElseThrow().values()).containsEntry("camera", "Canon EOS 5D");
	}

	@Test
	void anUnreadableDateOrAnEmptyPositionIsLeftOut() throws IOException {
		final Path photo = file("odd.jpg", ExifJpeg.picture().taken("0000:00:00 00:00:00", null)
				.position("N", new int[] {0, 0, 0}, "E", new int[] {0, 0, 0}).jpeg(8, 8));

		assertThat(PictureFacts.of(photo).orElseThrow().values()).doesNotContainKeys("taken", "position");
	}

	@Test
	void aPictureWithoutExifHasItsTypeAndSize() throws IOException {
		final ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB), "png", png);

		assertThat(PictureFacts.of(file("plain.png", png.toByteArray())).orElseThrow().values()).containsExactly(
				Map.entry("type", "image/png"), Map.entry("width", 30), Map.entry("height", 20));
	}

	@Test
	void somethingThatIsNoPictureHasNoFacts() throws IOException {
		assertThat(PictureFacts.of(file("notes.jpg", "just text".getBytes(StandardCharsets.UTF_8)))).isEmpty();
		assertThat(PictureFacts.of(dir.resolve("missing.jpg"))).isEmpty();
	}
}
