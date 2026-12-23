package com.gratchev.mizoine.facts;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.GregorianCalendar;
import java.util.Map;
import java.util.TimeZone;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** f28 step 2 (D2): the facts of a PDF, from its own attributes. */
class PdfFactsTest {

	private final Path dir;

	PdfFactsTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	private Path pdf(final int pages, final PDDocumentInformation info) throws IOException {
		final Path file = dir.resolve("letter.pdf");
		try (PDDocument document = new PDDocument()) {
			for (int i = 0; i < pages; i++) {
				document.addPage(new PDPage());
			}
			if (info != null) {
				document.setDocumentInformation(info);
			}
			document.save(file.toFile());
		}
		return file;
	}

	@Test
	void aPdfTellsItsTitleAuthorAndWhenItWasMade() throws IOException {
		final PDDocumentInformation info = new PDDocumentInformation();
		info.setTitle("Invoice 2026-17");
		info.setAuthor("Example Shop");
		info.setSubject("Your order");
		info.setKeywords("invoice, shop");
		info.setCreator("Scanner app");
		info.setProducer("Office 2026");
		final GregorianCalendar created = new GregorianCalendar(TimeZone.getTimeZone("GMT+01:00"));
		created.clear();
		created.set(2026, 11, 2, 9, 30, 15);
		info.setCreationDate(created);

		assertThat(PdfFacts.of(pdf(3, info))).hasValueSatisfying(facts -> assertThat(facts.values()).containsExactly(
				Map.entry("type", "application/pdf"),
				Map.entry("title", "Invoice 2026-17"),
				Map.entry("author", "Example Shop"),
				Map.entry("subject", "Your order"),
				Map.entry("keywords", "invoice, shop"),
				Map.entry("created", "2026-12-02T09:30:15+01:00"),
				Map.entry("creator", "Scanner app"),
				Map.entry("producer", "Office 2026"),
				Map.entry("pages", 3)));
	}

	@Test
	void aPdfWithoutAttributesHasItsTypeAndPages() throws IOException {
		assertThat(PdfFacts.of(pdf(1, new PDDocumentInformation())).orElseThrow().values())
				.containsExactly(Map.entry("type", "application/pdf"), Map.entry("pages", 1));
	}

	@Test
	void somethingThatIsNoPdfHasNoFacts() throws IOException {
		assertThat(PdfFacts.of(Files.writeString(dir.resolve("fake.pdf"), "not a pdf", StandardCharsets.UTF_8))).isEmpty();
		assertThat(PdfFacts.of(dir.resolve("missing.pdf"))).isEmpty();
	}
}
