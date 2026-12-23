package com.gratchev.mizoine.facts;

import java.io.IOException;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Calendar;
import java.util.Optional;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

/** f28 step 2 (D2): a PDF's own attributes, as facts. Pure: a file in, facts out. */
public final class PdfFacts {

	private PdfFacts() {
	}

	/** @return empty for a file that is no readable PDF (also one that needs a password) */
	public static Optional<Facts> of(final Path file) {
		try (PDDocument document = Loader.loadPDF(file.toFile())) {
			final PDDocumentInformation info = document.getDocumentInformation();
			return Optional.of(Facts.builder()
					.text("type", "application/pdf")
					.text("title", info.getTitle())
					.text("author", info.getAuthor())
					.text("subject", info.getSubject())
					.text("keywords", info.getKeywords())
					.time("created", time(info.getCreationDate()))
					.text("creator", info.getCreator())
					.text("producer", info.getProducer())
					.number("pages", document.getNumberOfPages())
					.build());
		} catch (final IOException e) {
			return Optional.empty();
		}
	}

	/** With the offset the PDF names. */
	private static OffsetDateTime time(final Calendar calendar) {
		return calendar == null ? null
				: OffsetDateTime.ofInstant(calendar.toInstant(), calendar.getTimeZone().toZoneId());
	}
}
