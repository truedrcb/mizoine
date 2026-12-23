package com.gratchev.mizoine.facts;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Test pictures: a JPEG with an EXIF segment written byte by byte (TIFF in big-endian order), with only the entries a
 * test asks for. Entry types: 2 ASCII, 3 SHORT, 4 LONG, 5 RATIONAL.
 */
public final class ExifJpeg {

	private static final short ASCII = 2;
	private static final short SHORT = 3;
	private static final short LONG = 4;
	private static final short RATIONAL = 5;
	private static final int EXIF_POINTER = 0x8769;
	private static final int GPS_POINTER = 0x8825;

	/** One entry of a directory: its value as the bytes TIFF stores. */
	private record Entry(int tag, short type, int count, byte[] value) {
	}

	private final List<Entry> main = new ArrayList<>();
	private final List<Entry> exif = new ArrayList<>();
	private final List<Entry> gps = new ArrayList<>();

	public static ExifJpeg picture() {
		return new ExifJpeg();
	}

	public ExifJpeg camera(final String make, final String model) {
		main.add(ascii(0x010F, make));
		main.add(ascii(0x0110, model));
		return this;
	}

	/** @param offset as {@code +02:00}, or null for none */
	public ExifJpeg taken(final String dateTime, final String offset) {
		exif.add(ascii(0x9003, dateTime));
		if (offset != null) {
			exif.add(ascii(0x9011, offset));
		}
		return this;
	}

	ExifJpeg lens(final String lens) {
		exif.add(ascii(0xA434, lens));
		return this;
	}

	ExifJpeg exposure(final int time, final int per, final int fNumber, final int fPer, final int iso) {
		exif.add(rational(0x829A, time, per));
		exif.add(rational(0x829D, fNumber, fPer));
		exif.add(new Entry(0x8827, SHORT, 1, ByteBuffer.allocate(2).putShort((short) iso).array()));
		return this;
	}

	/** Degrees, minutes and seconds (times 100) of each, with N/S and E/W. */
	public ExifJpeg position(final String north, final int[] latitude, final String east, final int[] longitude) {
		gps.add(ascii(0x0001, north));
		gps.add(degrees(0x0002, latitude));
		gps.add(ascii(0x0003, east));
		gps.add(degrees(0x0004, longitude));
		return this;
	}

	public byte[] jpeg(final int width, final int height) throws IOException {
		final ByteArrayOutputStream encoded = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", encoded);
		final byte[] jpeg = encoded.toByteArray();
		final byte[] segment = segment();
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(jpeg, 0, 2);
		out.write(0xFF);
		out.write(0xE1);
		out.write((segment.length + 2) >> 8);
		out.write((segment.length + 2) & 0xFF);
		out.write(segment);
		out.write(jpeg, 2, jpeg.length - 2);
		return out.toByteArray();
	}

	/** "Exif\0\0", then TIFF: header, the main directory, the EXIF and GPS directories, then the values too long for an entry. */
	private byte[] segment() {
		final List<Entry> first = new ArrayList<>(main);
		final int exifAt = 8 + size(first.size() + (exif.isEmpty() ? 0 : 1) + (gps.isEmpty() ? 0 : 1));
		final int gpsAt = exifAt + (exif.isEmpty() ? 0 : size(exif.size()));
		final int dataAt = gpsAt + (gps.isEmpty() ? 0 : size(gps.size()));
		if (!exif.isEmpty()) {
			first.add(new Entry(EXIF_POINTER, LONG, 1, ByteBuffer.allocate(4).putInt(exifAt).array()));
		}
		if (!gps.isEmpty()) {
			first.add(new Entry(GPS_POINTER, LONG, 1, ByteBuffer.allocate(4).putInt(gpsAt).array()));
		}
		final ByteBuffer data = ByteBuffer.allocate(4096).order(ByteOrder.BIG_ENDIAN);
		final ByteBuffer tiff = ByteBuffer.allocate(8192).order(ByteOrder.BIG_ENDIAN);
		tiff.put(new byte[] {'M', 'M'}).putShort((short) 42).putInt(8);
		directory(tiff, first, data, dataAt);
		if (!exif.isEmpty()) {
			directory(tiff, exif, data, dataAt);
		}
		if (!gps.isEmpty()) {
			directory(tiff, gps, data, dataAt);
		}
		tiff.put(data.array(), 0, data.position());
		final ByteBuffer segment = ByteBuffer.allocate(6 + tiff.position());
		segment.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff.array(), 0, tiff.position());
		return segment.array();
	}

	private static int size(final int entries) {
		return 2 + 12 * entries + 4;
	}

	/** Entries sorted by tag, as TIFF wants; a value of more than four bytes goes to the data, its offset in the entry. */
	private static void directory(final ByteBuffer tiff, final List<Entry> entries, final ByteBuffer data, final int dataAt) {
		tiff.putShort((short) entries.size());
		entries.stream().sorted((a, b) -> Integer.compare(a.tag(), b.tag())).forEach(entry -> {
			tiff.putShort((short) entry.tag()).putShort(entry.type()).putInt(entry.count());
			if (entry.value().length <= 4) {
				tiff.put(ByteBuffer.allocate(4).put(entry.value()).array());
			} else {
				tiff.putInt(dataAt + data.position());
				data.put(entry.value());
			}
		});
		tiff.putInt(0);
	}

	private static Entry ascii(final int tag, final String text) {
		final byte[] bytes = (text + "\0").getBytes(StandardCharsets.US_ASCII);
		return new Entry(tag, ASCII, bytes.length, bytes);
	}

	private static Entry rational(final int tag, final int numerator, final int denominator) {
		return new Entry(tag, RATIONAL, 1, ByteBuffer.allocate(8).putInt(numerator).putInt(denominator).array());
	}

	private static Entry degrees(final int tag, final int[] dms) {
		return new Entry(tag, RATIONAL, 3, ByteBuffer.allocate(24).putInt(dms[0]).putInt(1).putInt(dms[1]).putInt(1)
				.putInt(dms[2]).putInt(100).array());
	}
}
