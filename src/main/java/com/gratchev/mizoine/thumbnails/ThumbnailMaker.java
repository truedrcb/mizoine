package com.gratchev.mizoine.thumbnails;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Step 99: makes thumbnails (D134: JPEG of the set height, quality 0.8; the ratio kept, never enlarged). No Spring, no
 * cache: a file in, a thumbnail out.
 *
 * @param height the thumbnails' height in pixels (D134: 320)
 * @param maxPixels a picture with more pixels is read subsampled, never whole (D138: 50 megapixels)
 * @param maxPages only the first pages of a document are drawn (D138: 50)
 * @param pageTime how long drawing one page may take, then the file fails (D138: 30 seconds)
 */
public record ThumbnailMaker(int height, long maxPixels, int maxPages, Duration pageTime) {

	/** D134, D138. */
	public static final ThumbnailMaker STANDARD = new ThumbnailMaker(320, 50_000_000L, 50, Duration.ofSeconds(30));

	/** The pages drawn, and how many the document has. */
	public record Document(List<Thumbnail> pages, int total) {
	}

	/** Drawing a page runs apart, so that it can be given up after {@link #pageTime}. */
	private static final ExecutorService DRAWING = Executors.newVirtualThreadPerTaskExecutor();

	private static final float QUALITY = 0.8f;
	private static final int EXIF_HEAD = 64 * 1024;
	static final String NOT_A_PICTURE = "not a picture this server can read";

	/** The thumbnail of a picture (JPEG, PNG, GIF, BMP, TIFF), turned upright by its EXIF orientation (D136). */
	public Thumbnail picture(final Path file) throws ThumbnailException {
		final int orientation = ExifOrientation.of(head(file));
		final BufferedImage stored = read(file);
		final boolean swapped = ExifOrientation.swapsSides(orientation);
		final int uprightHeight = swapped ? stored.getWidth() : stored.getHeight();
		final double scale = Math.min(1.0, (double) height / uprightHeight);
		final BufferedImage scaled = scaled(stored, scale);
		return encode(upright(scaled, orientation));
	}

	/**
	 * Step 101 (D135): the first pages of a PDF, each at the set height with its own ratio (turned pages turned). Its
	 * memory goes to temporary files rather than the heap.
	 */
	public Document document(final Path file) throws ThumbnailException {
		try (PDDocument pdf = Loader.loadPDF(file.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
			final PDFRenderer renderer = new PDFRenderer(pdf);
			final int total = pdf.getNumberOfPages();
			final List<Thumbnail> pages = new ArrayList<>();
			for (int index = 0; index < Math.min(total, maxPages); index++) {
				pages.add(encode(page(renderer, pdf.getPage(index), index)));
			}
			return new Document(pages, total);
		} catch (final InvalidPasswordException e) {
			throw new ThumbnailException("the PDF is protected by a password", e);
		} catch (final IOException | RuntimeException e) {
			throw new ThumbnailException("the PDF is broken or of a kind this server cannot read", e);
		}
	}

	/**
	 * One page at the set height, its width rounded as for a picture (the drawing has the height, but rounds its width
	 * down: then drawn again); given up after {@link #pageTime} (D138).
	 */
	private BufferedImage page(final PDFRenderer renderer, final PDPage page, final int index)
			throws ThumbnailException, IOException {
		final PDRectangle box = page.getCropBox();
		final boolean turned = page.getRotation() % 180 != 0;
		final float scale = height / (turned ? box.getWidth() : box.getHeight());
		final int width = Math.max(1, Math.round((turned ? box.getHeight() : box.getWidth()) * scale));
		final BufferedImage image = drawn(DRAWING.submit(() -> renderer.renderImage(index, scale, ImageType.RGB)));
		return image.getWidth() == width ? image : drawn(image, width, height);
	}

	/** The drawing's result, or given up after {@link #pageTime}: the drawing then ends on its own (Java cannot stop it). */
	private BufferedImage drawn(final Future<BufferedImage> drawing) throws ThumbnailException, IOException {
		try {
			return drawing.get(pageTime.toNanos(), TimeUnit.NANOSECONDS);
		} catch (final TimeoutException e) {
			throw new ThumbnailException("a page took too long to draw", e);
		} catch (final InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ThumbnailException("stopped", e);
		} catch (final ExecutionException e) {
			throw new IOException("the page could not be drawn", e.getCause());
		}
	}

	private static byte[] head(final Path file) throws ThumbnailException {
		try (InputStream in = Files.newInputStream(file)) {
			return in.readNBytes(EXIF_HEAD);
		} catch (final IOException e) {
			throw new ThumbnailException("cannot be read", e);
		}
	}

	/** Whole, or with every n-th pixel when it has more than {@link #maxPixels} (D138). */
	private BufferedImage read(final Path file) throws ThumbnailException {
		try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
			final Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
			if (readers == null || !readers.hasNext()) {
				throw new ThumbnailException(NOT_A_PICTURE);
			}
			final ImageReader reader = readers.next();
			try {
				reader.setInput(in);
				final ImageReadParam param = reader.getDefaultReadParam();
				final int every = subsampling((long) reader.getWidth(0) * reader.getHeight(0));
				param.setSourceSubsampling(every, every, 0, 0);
				return reader.read(0, param);
			} finally {
				reader.dispose();
			}
		} catch (final IOException | RuntimeException e) {
			throw new ThumbnailException("the picture is broken or of a kind this server cannot read", e);
		}
	}

	/** Every n-th pixel in each direction, so that at most {@link #maxPixels} are read; 1 up to that (a picture has pixels). */
	int subsampling(final long pixels) {
		return (int) Math.ceil(Math.sqrt((double) pixels / maxPixels));
	}

	/** Smaller by this factor (at most 1), in halving steps so that a large picture does not turn grainy. */
	private static BufferedImage scaled(final BufferedImage image, final double scale) {
		final int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
		final int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
		BufferedImage current = image;
		while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
			current = drawn(current, current.getWidth() / 2, current.getHeight() / 2);
		}
		return drawn(current, width, height);
	}

	/** Drawn at this size on white (a JPEG has no transparency). */
	private static BufferedImage drawn(final BufferedImage image, final int width, final int height) {
		final BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		final Graphics2D graphics = result.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.drawImage(image, 0, 0, width, height, Color.WHITE, null);
		graphics.dispose();
		return result;
	}

	private static BufferedImage upright(final BufferedImage image, final int orientation) {
		if (orientation == ExifOrientation.AS_STORED) {
			return image;
		}
		final boolean swapped = ExifOrientation.swapsSides(orientation);
		final BufferedImage result = new BufferedImage(swapped ? image.getHeight() : image.getWidth(),
				swapped ? image.getWidth() : image.getHeight(), BufferedImage.TYPE_INT_RGB);
		final Graphics2D graphics = result.createGraphics();
		graphics.drawImage(image, ExifOrientation.transform(orientation, image.getWidth(), image.getHeight()), null);
		graphics.dispose();
		return result;
	}

	private static Thumbnail encode(final BufferedImage image) throws ThumbnailException {
		final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
			final ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(QUALITY);
			writer.setOutput(out);
			writer.write(null, new IIOImage(image, null, null), param);
		} catch (final IOException e) {
			throw new ThumbnailException("the thumbnail could not be written", e);
		} finally {
			writer.dispose();
		}
		return new Thumbnail(bytes.toByteArray(), image.getWidth(), image.getHeight());
	}
}
