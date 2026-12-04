package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.thumbnails.TestPictures.decode;
import static com.gratchev.mizoine.thumbnails.TestPictures.red;
import static com.gratchev.mizoine.thumbnails.TestPictures.white;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Step 101 (D135, D138): the pages of a PDF, each drawn at the set height, its own ratio kept (portrait and landscape
 * in one document); at most the first pages up to the limit, with the total known; a broken or protected PDF refused
 * with a reason; a page that takes too long fails the file.
 */
class DocumentThumbnailTest {

	private static final ThumbnailMaker MAKER = new ThumbnailMaker(80, 200, 50_000_000L, 3, Duration.ofSeconds(30));

	private final Path dir;

	DocumentThumbnailTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	/** A PDF of these pages, each with a red block in its top left corner. */
	private Path pdf(final String name, final PDRectangle... sizes) throws Exception {
		final Path file = dir.resolve(name);
		try (PDDocument document = new PDDocument()) {
			for (final PDRectangle size : sizes) {
				final PDPage page = new PDPage(size);
				document.addPage(page);
				try (PDPageContentStream content = new PDPageContentStream(document, page)) {
					content.setNonStrokingColor(java.awt.Color.RED);
					// PDF coordinates start bottom left
					content.addRect(0, size.getHeight() * 3 / 4, size.getWidth() / 4, size.getHeight() / 4);
					content.fill();
				}
			}
			document.save(file.toFile());
		}
		return file;
	}

	private static final PDRectangle LANDSCAPE = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());

	@Test
	void eachPageIsDrawnAtTheSetHeightWithItsOwnRatio() throws Exception {
		final ThumbnailMaker.Document document = MAKER.document(pdf("letter.pdf", PDRectangle.A4, LANDSCAPE));

		assertThat(document.total()).isEqualTo(2);
		assertThat(document.pages()).hasSize(2);
		final Thumbnail portrait = document.pages().get(0).thumbnail();
		final Thumbnail landscape = document.pages().get(1).thumbnail();
		assertThat(portrait.height()).isEqualTo(80);
		assertThat(portrait.width()).isEqualTo(57);
		assertThat(landscape.height()).isEqualTo(80);
		assertThat(landscape.width()).isEqualTo(113);
		final BufferedImage image = decode(portrait.jpeg());
		assertThat(image.getWidth()).isEqualTo(57);
		assertThat(red(image, 3, 3)).isTrue();
		assertThat(white(image, 50, 70)).isTrue();
	}

	/** 80.6 × 80 points at 80 px: 80.6 px wide, rounded as for a picture (the drawing itself rounds down). */
	@Test
	void aPageIsAsWideAsItsRoundedWidth() throws Exception {
		final Thumbnail page = MAKER.document(pdf("odd.pdf", new PDRectangle(80.6f, 80))).pages().getFirst().thumbnail();

		assertThat(page.width()).isEqualTo(81);
		assertThat(decode(page.jpeg()).getWidth()).isEqualTo(81);
	}

	/** As high as A4, narrow: drawn at the set height, its width rounded. */
	@Test
	void aPageIsAsHighAsSet() throws Exception {
		final Thumbnail page = MAKER.document(pdf("high.pdf", new PDRectangle(200, PDRectangle.A4.getHeight()))).pages()
				.getFirst().thumbnail();

		assertThat(page.height()).isEqualTo(80);
		assertThat(decode(page.jpeg()).getHeight()).isEqualTo(80);
		assertThat(page.width()).isEqualTo(19);
	}

	@Test
	void aVeryNarrowPageIsAtLeastOnePixelWide() throws Exception {
		final Thumbnail page = MAKER.document(pdf("strip.pdf", new PDRectangle(0.5f, 100))).pages().getFirst().thumbnail();

		assertThat(page.width()).isEqualTo(1);
		assertThat(page.height()).isEqualTo(80);
	}

	@Test
	void aTurnedPageIsDrawnTurned() throws Exception {
		final Path file = pdf("turned.pdf", PDRectangle.A4);
		try (PDDocument document = org.apache.pdfbox.Loader.loadPDF(file.toFile())) {
			document.getPage(0).setRotation(90);
			document.save(file.toFile());
		}

		final Thumbnail page = MAKER.document(file).pages().getFirst().thumbnail();

		assertThat(page.height()).isEqualTo(80);
		assertThat(page.width()).isEqualTo(113);
	}

	/** f21 (D1, D2): each page also large, its long side as set, from the same drawing. */
	@Test
	void eachPageIsAlsoDrawnLarge() throws Exception {
		final ThumbnailMaker.Document document = MAKER.document(pdf("letter.pdf", PDRectangle.A4, LANDSCAPE));

		final Thumbnail portrait = document.pages().get(0).large();
		final Thumbnail landscape = document.pages().get(1).large();
		assertThat(List.of(portrait.width(), portrait.height(), landscape.width(), landscape.height()))
				.containsExactly(141, 200, 200, 141);
		final BufferedImage image = decode(portrait.jpeg());
		assertThat(image.getHeight()).isEqualTo(200);
		assertThat(red(image, 10, 10)).isTrue();
		assertThat(white(image, 130, 190)).isTrue();
	}

	@Test
	void aVeryNarrowPageIsLargeAtLeastOnePixelWide() throws Exception {
		final Thumbnail page = MAKER.document(pdf("strip.pdf", new PDRectangle(0.5f, 100))).pages().getFirst().large();

		assertThat(page.width()).isEqualTo(1);
		assertThat(page.height()).isEqualTo(200);
	}

	@Test
	void onlyTheFirstPagesUpToTheLimitAreDrawnWithTheTotalKnown() throws Exception {
		final ThumbnailMaker.Document document = MAKER.document(pdf("manual.pdf", PDRectangle.A4, PDRectangle.A4,
				PDRectangle.A4, PDRectangle.A4, PDRectangle.A4));

		assertThat(document.pages()).hasSize(3);
		assertThat(document.total()).isEqualTo(5);
	}

	@Test
	void aBrokenPdfIsRefusedWithAReason() throws Exception {
		final Path broken = Files.write(dir.resolve("broken.pdf"), "%PDF-1.7 nothing more".getBytes());

		assertThatThrownBy(() -> MAKER.document(broken)).isInstanceOf(ThumbnailException.class)
				.hasMessage("the PDF is broken or of a kind this server cannot read");
	}

	@Test
	void aPdfProtectedByAPasswordIsRefusedSayingSo() throws Exception {
		final Path file = pdf("secret.pdf", PDRectangle.A4);
		try (PDDocument document = org.apache.pdfbox.Loader.loadPDF(file.toFile())) {
			final StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "user", new AccessPermission());
			document.protect(policy);
			document.save(file.toFile());
		}

		assertThatThrownBy(() -> MAKER.document(file)).isInstanceOf(ThumbnailException.class)
				.hasMessage("the PDF is protected by a password");
	}

	/** D138: a page may take its time, then the file fails and the job goes on with the next one. */
	@Test
	void aPageThatTakesTooLongFailsTheFile() throws Exception {
		final ThumbnailMaker impatient = new ThumbnailMaker(80, 200, 50_000_000L, 3, Duration.ofNanos(1));

		assertThatThrownBy(() -> impatient.document(pdf("slow.pdf", PDRectangle.A4))).isInstanceOf(ThumbnailException.class)
				.hasMessage("a page took too long to draw");
	}
}
