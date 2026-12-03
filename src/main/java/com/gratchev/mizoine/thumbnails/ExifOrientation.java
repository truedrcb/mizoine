package com.gratchev.mizoine.thumbnails;

import java.awt.geom.AffineTransform;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Step 99 (D136): how a phone photo is to be turned, from the EXIF orientation of a JPEG (1–8; 1 = as stored). A
 * phone stores the picture as its sensor saw it and only notes the turn; Java's reader ignores that note. Only this
 * one value is read: the segments before the picture data, the EXIF segment's TIFF header and its first directory.
 */
final class ExifOrientation {

	static final int AS_STORED = 1;

	private static final int ORIENTATION_TAG = 0x0112;
	private static final short START_OF_IMAGE = (short) 0xFFD8;
	private static final int START_OF_SCAN = 0xDA;
	/** "II": the TIFF data is little-endian (Intel); "MM" big-endian. */
	private static final short LITTLE_ENDIAN = 0x4949;
	private static final int APP1 = 0xE1;
	private static final byte[] EXIF = {'E', 'x', 'i', 'f', 0, 0};

	private ExifOrientation() {
	}

	/**
	 * @param head the start of the file (the EXIF segment is at most 64 KB, near the start); anything else, also data
	 *        that ends early: 1
	 */
	static int of(final byte[] head) {
		try {
			final ByteBuffer jpeg = ByteBuffer.wrap(head);
			if (jpeg.getShort(0) != START_OF_IMAGE) {
				return AS_STORED;
			}
			int at = 2;
			while (head[at] == (byte) 0xFF) {
				final int marker = head[at + 1] & 0xFF;
				if (marker == START_OF_SCAN) {
					return AS_STORED;
				}
				if (marker == APP1 && Arrays.equals(head, at + 4, at + 10, EXIF, 0, EXIF.length)) {
					return orientation(ByteBuffer.wrap(head, at + 10, head.length - at - 10).slice());
				}
				at += 2 + (jpeg.getShort(at + 2) & 0xFFFF);
			}
			return AS_STORED;
		} catch (final IndexOutOfBoundsException e) {
			return AS_STORED;
		}
	}

	/** The orientation in the first directory of a TIFF structure; 1 when it is not there or not valid. */
	private static int orientation(final ByteBuffer tiff) {
		tiff.order(tiff.getShort(0) == LITTLE_ENDIAN ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
		final int directory = tiff.getInt(4);
		final int entries = tiff.getShort(directory) & 0xFFFF;
		for (int entry = 0; entry < entries; entry++) {
			final int at = directory + 2 + entry * 12;
			if ((tiff.getShort(at) & 0xFFFF) == ORIENTATION_TAG) {
				final int value = tiff.getShort(at + 8) & 0xFFFF;
				return value >= 2 && value <= 8 ? value : AS_STORED;
			}
		}
		return AS_STORED;
	}

	/** Whether the turn swaps width and height (orientations 5–8: a quarter turn, with or without a mirror). */
	static boolean swapsSides(final int orientation) {
		return orientation >= 5;
	}

	/**
	 * The turn from the stored picture of this size to the upright one: where the stored top left corner goes is
	 * 2 top right, 3 bottom right, 4 bottom left, 5 top left (mirrored over the diagonal), 6 top right, 7 bottom
	 * right, 8 bottom left.
	 */
	static AffineTransform transform(final int orientation, final int width, final int height) {
		return switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
			case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
			case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
			case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
			case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
			default -> new AffineTransform();
		};
	}
}
