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
 * cache: a file in, a thumbnail out. f21 step 1 (D1, D2): with each thumbnail the page's large image, its long side at
 * most {@code largeSide}, from the same drawing of the page.
 *
 * @param height the thumbnails' height in pixels (D134: 320)
 * @param largeSide the large images' longer side at most, in pixels (f21 D2: 1600)
 * @param maxPixels a picture with more pixels is read subsampled, never whole (D138: 50 megapixels)
 * @param maxPages only the first pages of a document are drawn (D138: 50)
 * @param pageTime how long drawing one page may take, then the file fails (D138: 30 seconds)
 */
public record ThumbnailMaker(int height, int largeSide, long maxPixels, int maxPages, Duration pageTime) {

	/** D134, D138, f21 D2. */
	public static final ThumbnailMaker STANDARD = new ThumbnailMaker(320, 1600, 50_000_000L, 50, Duration.ofSeconds(30));

	/** f21: the two images of one page: the thumbnail, and the large image shown in the lightbox. */
	public record PageImages(Thumbnail thumbnail, Thumbnail large) {
	}

	/** The pages drawn, and how many the document has. */
	public record Document(List<PageImages> pages, int total) {
	}

	/** Drawing a page runs apart, so that it can be given up after {@link #pageTime}. */
	private static final ExecutorService DRAWING = Executors.newVirtualThreadPerTaskExecutor();

	private static final float QUALITY = 0.8f;
	/** f21 D2. */
	private static final float LARGE_QUALITY = 0.85f;
	private static final int EXIF_HEAD = 64 * 1024;
	static final String NOT_A_PICTURE = "not a picture this server can read";

	/**
	 * The thumbnail and the large image of a picture (JPEG, PNG, GIF, BMP, TIFF), turned upright by its EXIF
	 * orientation (D136); neither enlarged.
	 */
	public PageImages picture(final Path file) throws ThumbnailException {
		final int orientation = ExifOrientation.of(head(file));
		final BufferedImage stored = read(file);
		final boolean swapped = ExifOrientation.swapsSides(orientation);
		final int uprightHeight = swapped ? stored.getWidth() : stored.getHeight();
		final int longSide = Math.max(stored.getWidth(), stored.getHeight());
		final BufferedImage small = scaled(stored, Math.min(1.0, (double) height / uprightHeight));
		final BufferedImage large = scaled(stored, Math.min(1.0, (double) largeSide / longSide));
		return new PageImages(encode(upright(small, orientation), QUALITY),
				encode(upright(large, orientation), LARGE_QUALITY));
	}

	/**
	 * Step 101 (D135): the first pages of a PDF, each at the set height with its own ratio (turned pages turned). Its
	 * memory goes to temporary files rather than the heap.
	 */
	public Document document(final Path file) throws ThumbnailException {
		try (PDDocument pdf = Loader.loadPDF(file.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
			final PDFRenderer renderer = new PDFRenderer(pdf);
			final int total = pdf.getNumberOfPages();
			final List<PageImages> pages = new ArrayList<>();
			for (int index = 0; index < Math.min(total, maxPages); index++) {
				pages.add(page(renderer, pdf.getPage(index), index));
			}
			return new Document(pages, total);
		} catch (final InvalidPasswordException e) {
			throw new ThumbnailException("the PDF is protected by a password", e);
		} catch (final IOException | RuntimeException e) {
			throw new ThumbnailException("the PDF is broken or of a kind this server cannot read", e);
		}
	}

	/**
	 * One page, drawn once at the larger of the two sizes: the thumbnail at the set height and the large image at its
	 * long side (f21), each with its width rounded as for a picture; given up after {@link #pageTime} (D138).
	 */
	private PageImages page(final PDFRenderer renderer, final PDPage page, final int index)
			throws ThumbnailException, IOException {
		final PDRectangle box = page.getCropBox();
		final boolean turned = page.getRotation() % 180 != 0;
		final float pageWidth = turned ? box.getHeight() : box.getWidth();
		final float pageHeight = turned ? box.getWidth() : box.getHeight();
		final float small = height / pageHeight;
		final float large = largeSide / Math.max(pageWidth, pageHeight);
		final float scale = Math.max(small, large);
		final BufferedImage image = drawn(DRAWING.submit(() -> renderer.renderImage(index, scale, ImageType.RGB)));
		return new PageImages(
				encode(resized(image, pixels(pageWidth * small), height), QUALITY),
				encode(resized(image, pixels(pageWidth * large), pixels(pageHeight * large)), LARGE_QUALITY));
	}

	/** A side in pixels: rounded, at least one. */
	private static int pixels(final double side) {
		return Math.max(1, (int) Math.round(side));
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

	/** Smaller by this factor (at most 1). */
	private static BufferedImage scaled(final BufferedImage image, final double scale) {
		return resized(image, pixels(image.getWidth() * scale), pixels(image.getHeight() * scale));
	}

	/**
	 * At this size, no larger than it is, drawn on white; in halving steps so that a large picture does not turn
	 * grainy.
	 */
	private static BufferedImage resized(final BufferedImage image, final int width, final int height) {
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

	private static Thumbnail encode(final BufferedImage image, final float quality) throws ThumbnailException {
		final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
			final ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(quality);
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
