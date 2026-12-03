package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.thumbnails.TestPictures.decode;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.jpegWithOrientation;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static com.gratchev.mizoine.thumbnails.TestPictures.red;
import static com.gratchev.mizoine.thumbnails.TestPictures.white;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Step 99: the thumbnail of a picture: a JPEG of the set height, its ratio kept, never enlarged; a phone photo
 * upright (D136); a picture too large in pixels read subsampled, a broken one refused with a reason (D138).
 */
class PictureThumbnailTest {

	private static final ThumbnailMaker MAKER = new ThumbnailMaker(80, 50_000_000L, 50, java.time.Duration.ofSeconds(30));

	private final Path dir;

	PictureThumbnailTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	private Path file(final String name, final byte[] bytes) throws Exception {
		return Files.write(dir.resolve(name), bytes);
	}

	@ParameterizedTest
	@ValueSource(strings = {"png", "jpg", "gif", "bmp", "tiff"})
	void aPictureBecomesAJpegOfTheSetHeightWithItsRatioKept(final String format) throws Exception {
		final Thumbnail thumbnail = MAKER.picture(file("photo." + format, encode(marked(400, 200), format)));

		assertThat(thumbnail.height()).isEqualTo(80);
		assertThat(thumbnail.width()).isEqualTo(160);
		final BufferedImage image = decode(thumbnail.jpeg());
		assertThat(image.getWidth()).isEqualTo(160);
		assertThat(image.getHeight()).isEqualTo(80);
		// a JPEG starts with the marker FF D8
		assertThat(thumbnail.jpeg()).startsWith((byte) 0xFF, (byte) 0xD8);
		assertThat(red(image, 10, 5)).isTrue();
		assertThat(white(image, 150, 75)).isTrue();
	}

	@Test
	void aPortraitPictureKeepsItsRatioToo() throws Exception {
		final Thumbnail thumbnail = MAKER.picture(file("page.png", encode(marked(200, 800), "png")));

		assertThat(thumbnail.width()).isEqualTo(20);
		assertThat(thumbnail.height()).isEqualTo(80);
	}

	@Test
	void aSmallPictureIsNeverEnlarged() throws Exception {
		final Thumbnail thumbnail = MAKER.picture(file("icon.png", encode(marked(40, 20), "png")));

		assertThat(thumbnail.width()).isEqualTo(40);
		assertThat(thumbnail.height()).isEqualTo(20);
	}

	@Test
	void aVeryWidePictureIsAtLeastOnePixelHigh() throws Exception {
		final Thumbnail thumbnail = MAKER.picture(file("strip.png", encode(marked(4000, 1), "png")));

		assertThat(thumbnail.height()).isEqualTo(1);
		assertThat(thumbnail.width()).isEqualTo(4000);
		assertThat(MAKER.picture(file("line.png", encode(marked(1, 4000), "png")))).satisfies(line -> {
			assertThat(line.width()).isEqualTo(1);
			assertThat(line.height()).isEqualTo(80);
		});
	}

	@Test
	void transparencyBecomesWhite() throws Exception {
		final BufferedImage clear = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);

		assertThat(white(decode(MAKER.picture(file("clear.png", encode(clear, "png"))).jpeg()), 50, 50)).isTrue();
	}

	/**
	 * A phone stores a photo as the sensor saw it and notes how to turn it: the thumbnail is turned. The raw picture
	 * is 400 × 200 with its red block top left; where that block shows after turning, by EXIF orientation.
	 */
	@ParameterizedTest(name = "orientation {0}: red at {1}")
	@CsvSource({
			"1, top-left, 160, 80", "2, top-right, 160, 80", "3, bottom-right, 160, 80", "4, bottom-left, 160, 80",
			"5, top-left, 40, 80", "6, top-right, 40, 80", "7, bottom-right, 40, 80", "8, bottom-left, 40, 80"})
	void aPhonePhotoIsShownUpright(final int orientation, final String corner, final int width, final int height)
			throws Exception {
		for (final ByteOrder order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
			final Thumbnail thumbnail = MAKER.picture(file("photo.jpg", jpegWithOrientation(marked(400, 200), orientation, order)));
			final BufferedImage image = decode(thumbnail.jpeg());

			assertThat(thumbnail.width()).as(order.toString()).isEqualTo(width);
			assertThat(thumbnail.height()).isEqualTo(height);
			assertThat(red(image, "top-left".equals(corner) || "bottom-left".equals(corner) ? 2 : width - 3,
					corner.startsWith("top") ? 2 : height - 3)).as(corner).isTrue();
			assertTurned(image, orientation);
		}
	}

	/**
	 * Every pixel of the upright thumbnail is the stored picture's, turned by hand as EXIF defines 1–8; except those
	 * next to the red block's edges, which JPEG blurs. The edges of the thumbnail count too: nothing left unpainted.
	 */
	private static void assertTurned(final BufferedImage image, final int orientation) {
		final boolean swapped = orientation >= 5;
		final int w = swapped ? image.getHeight() : image.getWidth();
		final int h = swapped ? image.getWidth() : image.getHeight();
		for (int v = 0; v < image.getHeight(); v++) {
			for (int u = 0; u < image.getWidth(); u++) {
				final int[] stored = switch (orientation) {
					case 1 -> new int[] {u, v};
					case 2 -> new int[] {w - 1 - u, v};
					case 3 -> new int[] {w - 1 - u, h - 1 - v};
					case 4 -> new int[] {u, h - 1 - v};
					case 5 -> new int[] {v, u};
					case 6 -> new int[] {v, h - 1 - u};
					case 7 -> new int[] {w - 1 - v, h - 1 - u};
					default -> new int[] {w - 1 - v, u};
				};
				if (Math.abs(stored[0] - w / 4) >= 4 && Math.abs(stored[1] - h / 4) >= 4) {
					final boolean inBlock = stored[0] < w / 4 && stored[1] < h / 4;
					assertThat(inBlock ? red(image, u, v) : white(image, u, v)).as("orientation %d at %d,%d", orientation, u, v)
							.isTrue();
				}
			}
		}
	}

	@Test
	void aLongSidewaysPhotoIsAtLeastOnePixelWide() throws Exception {
		final Thumbnail thumbnail = MAKER.picture(file("pole.jpg", jpegWithOrientation(marked(4000, 1), 6, ByteOrder.BIG_ENDIAN)));

		assertThat(thumbnail.width()).isEqualTo(1);
		assertThat(thumbnail.height()).isEqualTo(80);
	}

	/** Made smaller in halving steps: fine stripes become an even grey, not a flicker of black and white. */
	@ParameterizedTest(name = "stripes across: {0}")
	@ValueSource(booleans = {false, true})
	void finePatternsBecomeAnEvenTone(final boolean across) throws Exception {
		final BufferedImage stripes = new BufferedImage(1500, 750, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < stripes.getWidth(); x++) {
			for (int y = 0; y < stripes.getHeight(); y++) {
				if ((across ? y : x) % 2 == 0) {
					stripes.setRGB(x, y, 0xFFFFFF);
				}
			}
		}

		final BufferedImage image = decode(MAKER.picture(file("stripes.png", encode(stripes, "png"))).jpeg());

		assertThat(image.getWidth()).isEqualTo(160);
		for (int x = 0; x < image.getWidth(); x++) {
			for (int y = 0; y < image.getHeight(); y++) {
				assertThat(image.getRGB(x, y) & 0xFF).as("at %d,%d", x, y).isBetween(70, 185);
			}
		}
	}

	/** Too many pixels to hold: read with only every n-th pixel; here the size claimed is all there is, so: refused. */
	@Test
	void aPictureClaimingAHugeSizeIsNeverReadWhole() throws Exception {
		final Path bomb = file("bomb.png", TestPictures.pngClaiming(100_000, 100_000));

		assertThatThrownBy(() -> MAKER.picture(bomb)).isInstanceOf(ThumbnailException.class);
	}

	@Test
	void aPictureOverThePixelLimitIsReadSubsampledWithItsRatioKept() throws Exception {
		final ThumbnailMaker small = new ThumbnailMaker(80, 80_000L, 50, java.time.Duration.ofSeconds(30));

		final Thumbnail thumbnail = small.picture(file("big.png", encode(marked(800, 400), "png")));

		assertThat(thumbnail.height()).isEqualTo(80);
		assertThat(thumbnail.width()).isEqualTo(160);
		assertThat(red(decode(thumbnail.jpeg()), 10, 5)).isTrue();
	}

	/** Read with every 29th pixel (√(80,000 / 100) rounded up): what is read is all there is, so the thumbnail is small. */
	@Test
	void whatIsReadOfAPictureOverTheLimitIsAllItsThumbnailShows() throws Exception {
		final ThumbnailMaker tiny = new ThumbnailMaker(80, 100L, 50, java.time.Duration.ofSeconds(30));

		final Thumbnail thumbnail = tiny.picture(file("wide.png", encode(marked(400, 200), "png")));

		assertThat(thumbnail.width()).isEqualTo(14);
		assertThat(thumbnail.height()).isEqualTo(7);
	}

	/** D138: every n-th pixel in each direction, so that at most the limit is read. */
	@Test
	void subsamplingReadsAtMostTheLimit() {
		assertThat(ThumbnailMaker.STANDARD.subsampling(1L)).isEqualTo(1);
		assertThat(ThumbnailMaker.STANDARD.subsampling(50_000_000L)).isEqualTo(1);
		assertThat(ThumbnailMaker.STANDARD.subsampling(50_000_001L)).isEqualTo(2);
		assertThat(ThumbnailMaker.STANDARD.subsampling(200_000_000L)).isEqualTo(2);
		assertThat(ThumbnailMaker.STANDARD.subsampling(200_000_001L)).isEqualTo(3);
		assertThat(ThumbnailMaker.STANDARD.height()).isEqualTo(320);
	}

	@Test
	void aBrokenPictureIsRefusedWithAReason() throws Exception {
		final Path broken = file("broken.jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2, 3});
		final Path text = file("notes.png", "not a picture".getBytes());

		assertThatThrownBy(() -> MAKER.picture(broken)).isInstanceOf(ThumbnailException.class).hasMessageNotContaining(dir.toString());
		assertThatThrownBy(() -> MAKER.picture(text)).isInstanceOf(ThumbnailException.class)
				.hasMessage("not a picture this server can read");
	}
}
