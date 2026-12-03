package com.gratchev.mizoine.thumbnails;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Step 99 (D136): the orientation is read from the start of a JPEG as cameras write it, also behind other segments
 * and among other entries; anything not quite right means "as stored", never an error.
 */
class ExifOrientationTest {

	private static final int APP0 = 0xE0;
	private static final int APP1 = 0xE1;
	private static final int APP2 = 0xE2;
	private static final int MAKE = 0x010F;
	private static final int ORIENTATION = 0x0112;
	private static final int SOFTWARE = 0x0131;

	/** Start of image, the segments, then start of scan. */
	private static byte[] jpeg(final byte[]... segments) {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8});
		for (final byte[] segment : segments) {
			out.writeBytes(segment);
		}
		out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xDA, 0, 2});
		return out.toByteArray();
	}

	private static byte[] segment(final int marker, final byte[] payload) {
		return ByteBuffer.allocate(4 + payload.length).put((byte) 0xFF).put((byte) marker)
				.putShort((short) (payload.length + 2)).put(payload).array();
	}

	private static byte[] exif(final byte[] tiff) {
		return ByteBuffer.allocate(6 + tiff.length).put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff).array();
	}

	/**
	 * A TIFF header and its first directory at {@code at}, with these entries (tag, value) in order.
	 *
	 * @param counted the number of entries the directory says it has
	 */
	private static byte[] tiff(final ByteOrder order, final int at, final int counted, final int[]... entries) {
		final ByteBuffer tiff = ByteBuffer.allocate(at + 2 + entries.length * 12 + 4).order(order);
		tiff.put(order == ByteOrder.LITTLE_ENDIAN ? new byte[] {'I', 'I'} : new byte[] {'M', 'M'});
		tiff.putShort((short) 42).putInt(at).position(at);
		tiff.putShort((short) counted);
		for (final int[] entry : entries) {
			tiff.putShort((short) entry[0]).putShort((short) 3).putInt(1).putShort((short) entry[1]).putShort((short) 0);
		}
		return tiff.putInt(0).array();
	}

	private static byte[] tiff(final ByteOrder order, final int[]... entries) {
		return tiff(order, 8, entries.length, entries);
	}

	private static byte[] orientation(final int value) {
		return jpeg(segment(APP1, exif(tiff(ByteOrder.BIG_ENDIAN, new int[] {ORIENTATION, value}))));
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
	void eachOrientationIsRead(final int value) {
		assertThat(ExifOrientation.of(orientation(value))).isEqualTo(value);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 9, 0xFFFF})
	void aValueThatIsNoOrientationMeansAsStored(final int value) {
		assertThat(ExifOrientation.of(orientation(value))).isEqualTo(1);
	}

	@Test
	void bothByteOrdersAreRead() {
		assertThat(ExifOrientation.of(jpeg(segment(APP1, exif(tiff(ByteOrder.LITTLE_ENDIAN, new int[] {ORIENTATION, 6}))))))
				.isEqualTo(6);
		assertThat(ExifOrientation.of(jpeg(segment(APP1, exif(tiff(ByteOrder.BIG_ENDIAN, new int[] {ORIENTATION, 6}))))))
				.isEqualTo(6);
	}

	@Test
	void itIsFoundBehindOtherSegmentsAndAmongOtherEntries() {
		final byte[] jfif = segment(APP0, "JFIF\0\1\2\0\0\1\0\1\0\0".getBytes(StandardCharsets.ISO_8859_1));
		final byte[] xmp = segment(APP1, "http://ns.adobe.com/xap/1.0/\0<x:xmpmeta/>".getBytes(StandardCharsets.US_ASCII));
		final byte[] tiff = tiff(ByteOrder.LITTLE_ENDIAN, 12, 3, new int[] {MAKE, 7}, new int[] {SOFTWARE, 7},
				new int[] {ORIENTATION, 8});

		assertThat(ExifOrientation.of(jpeg(jfif, xmp, segment(APP1, exif(tiff))))).isEqualTo(8);
	}

	@Test
	void onlyTheExifSegmentAndTheEntriesItCountsAreRead() {
		// an EXIF-like structure in another segment
		assertThat(ExifOrientation.of(jpeg(segment(APP2, exif(tiff(ByteOrder.BIG_ENDIAN, new int[] {ORIENTATION, 6}))))))
				.isEqualTo(1);
		// the directory counts one entry; an orientation after it is not part of it
		assertThat(ExifOrientation.of(jpeg(segment(APP1, exif(tiff(ByteOrder.BIG_ENDIAN, 8, 1, new int[] {MAKE, 7},
				new int[] {ORIENTATION, 6})))))).isEqualTo(1);
		// no orientation at all
		assertThat(ExifOrientation.of(jpeg(segment(APP1, exif(tiff(ByteOrder.BIG_ENDIAN, new int[] {MAKE, 6}))))))
				.isEqualTo(1);
	}

	@Test
	void nothingAfterThePictureDataStartsIsRead() {
		final byte[] behind = jpeg();
		final byte[] exif = segment(APP1, exif(tiff(ByteOrder.BIG_ENDIAN, new int[] {ORIENTATION, 6})));
		final byte[] bytes = Arrays.copyOf(behind, behind.length + exif.length);
		System.arraycopy(exif, 0, bytes, behind.length, exif.length);

		assertThat(ExifOrientation.of(bytes)).isEqualTo(1);
	}

	@Test
	void anythingElseOrCutShortMeansAsStored() {
		final byte[] whole = orientation(6);

		assertThat(ExifOrientation.of(new byte[0])).isEqualTo(1);
		assertThat(ExifOrientation.of(new byte[] {(byte) 0xFF})).isEqualTo(1);
		assertThat(ExifOrientation.of(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEqualTo(1);
		assertThat(ExifOrientation.of(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0})).isEqualTo(1);
		// not a segment where one should start
		assertThat(ExifOrientation.of(new byte[] {(byte) 0xFF, (byte) 0xD8, 0, 0, 0, 0})).isEqualTo(1);
		// the value ends at byte 32: start 2, segment header 4, "Exif" 6, TIFF header 8, count 2, entry up to its value 10
		assertThat(ExifOrientation.of(Arrays.copyOf(whole, 32))).isEqualTo(6);
		for (int length = 0; length < 32; length++) {
			assertThat(ExifOrientation.of(Arrays.copyOf(whole, length))).as("cut at %d", length).isEqualTo(1);
		}
	}
}
