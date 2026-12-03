package com.gratchev.mizoine.thumbnails;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

/** Pictures made in the tests: a white picture with a red block in its top left quarter, to see where it ends up. */
final class TestPictures {

	private TestPictures() {
	}

	/** White, with the top left quarter (a quarter of each side) red. */
	static BufferedImage marked(final int width, final int height) {
		final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		final Graphics2D graphics = image.createGraphics();
		graphics.setColor(Color.WHITE);
		graphics.fillRect(0, 0, width, height);
		graphics.setColor(Color.RED);
		graphics.fillRect(0, 0, width / 4, height / 4);
		graphics.dispose();
		return image;
	}

	static byte[] encode(final BufferedImage image, final String format) throws IOException {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		if (!ImageIO.write(image, format, out)) {
			throw new IOException("no writer for " + format);
		}
		return out.toByteArray();
	}

	static BufferedImage decode(final byte[] bytes) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(bytes));
	}

	/** A JPEG with an EXIF segment holding only the orientation (1–8), in the byte order given. */
	static byte[] jpegWithOrientation(final BufferedImage image, final int orientation, final ByteOrder order)
			throws IOException {
		final byte[] jpeg = encode(image, "jpg");
		final ByteBuffer tiff = ByteBuffer.allocate(26).order(order);
		tiff.put(order == ByteOrder.LITTLE_ENDIAN ? new byte[] {'I', 'I'} : new byte[] {'M', 'M'});
		tiff.putShort((short) 42).putInt(8);
		// IFD0: one entry, then the offset of the next IFD (none)
		tiff.putShort((short) 1);
		tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0);
		tiff.putInt(0);
		final byte[] exif = ByteBuffer.allocate(6 + tiff.capacity()).put("Exif\0\0".getBytes()).put(tiff.array()).array();
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(jpeg, 0, 2);
		out.write(0xFF);
		out.write(0xE1);
		out.write((exif.length + 2) >> 8);
		out.write((exif.length + 2) & 0xFF);
		out.write(exif);
		out.write(jpeg, 2, jpeg.length - 2);
		return out.toByteArray();
	}

	/** The start of a PNG that claims the given size; its pixel data is missing. */
	static byte[] pngClaiming(final int width, final int height) {
		final ByteBuffer header = ByteBuffer.allocate(13).putInt(width).putInt(height)
				.put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
		final CRC32 crc = new CRC32();
		crc.update("IHDR".getBytes());
		crc.update(header.array());
		return ByteBuffer.allocate(8 + 4 + 4 + 13 + 4)
				.put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})
				.putInt(13).put("IHDR".getBytes()).put(header.array()).putInt((int) crc.getValue()).array();
	}

	/** Whether the pixel is clearly red (JPEG changes colours a little). */
	static boolean red(final BufferedImage image, final int x, final int y) {
		final Color color = new Color(image.getRGB(x, y));
		return color.getRed() > 180 && color.getGreen() < 90 && color.getBlue() < 90;
	}

	static boolean white(final BufferedImage image, final int x, final int y) {
		final Color color = new Color(image.getRGB(x, y));
		return color.getRed() > 200 && color.getGreen() > 200 && color.getBlue() > 200;
	}
}
