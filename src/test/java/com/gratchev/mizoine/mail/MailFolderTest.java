package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.mail.MailFolder.MailFile;

/**
 * f17 step 2 (D4, D5, D7): what an unpacked mail's folder holds: {@code README.md} to read, {@code headers.yaml},
 * the HTML as sent where the text came from it, and every other part as a file of a plain name.
 */
class MailFolderTest {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
	private static final String MAIL = "2026-11-30 1015 Grüße aus Berlin.eml";

	private static MailParts read(final String sample) throws IOException {
		try (InputStream in = MailFolderTest.class.getResourceAsStream("/mails/" + sample)) {
			return ((MailReader.Read.Mail) MailReader.read(in.readAllBytes())).parts();
		}
	}

	private static List<MailFile> files(final MailParts mail) {
		return MailFolder.files(mail, MAIL, BERLIN);
	}

	private static String text(final List<MailFile> files, final String name) {
		return files.stream().filter(file -> file.name().equals(name)).findFirst()
				.map(file -> new String(file.content(), StandardCharsets.UTF_8)).orElseThrow();
	}

	private static MailParts mail(final String subject, final Optional<String> text, final Optional<String> html,
			final List<MailPart> parts) {
		return new MailParts(List.of(), subject, "bob@example.com", "", "", Optional.empty(), text, html, parts, List.of());
	}

	private static MailPart part(final String name, final String type) {
		return new MailPart(Optional.ofNullable(name), type, Optional.empty(), new byte[] {1});
	}

	@Test
	void theFolderIsNamedAsTheMailWithoutItsEnding() {
		assertThat(MailFolder.folderName(MAIL)).isEqualTo("2026-11-30 1015 Grüße aus Berlin");
		assertThat(MailFolder.folderName("Old.EML")).isEqualTo("Old");
	}

	@Test
	void theCountIsKnownBeforeTheFilesAreMade() {
		final List<MailPart> two = List.of(part("a.pdf", "application/pdf"), part(null, "image/png"));
		final MailParts plain = mail("Plain", Optional.of("text"), Optional.empty(), two);
		final MailParts fromHtml = mail("Html", Optional.empty(), Optional.of("<p>text</p>"), two);

		assertThat(MailFolder.count(plain)).isEqualTo(5).isEqualTo(files(plain).size());
		assertThat(MailFolder.count(fromHtml)).isEqualTo(6).isEqualTo(files(fromHtml).size());
	}

	@Test
	void theFactsWorthSearchingAndTheMailsNameAreInMetaYaml() throws IOException {
		// f28 step 3 (D7): beside every header in headers.yaml
		assertThat(text(files(read("plain.eml")), "meta.yaml")).isEqualTo("original-name: " + MAIL + """

				type: message/rfc822
				subject: Grüße aus Berlin
				from: Jürgen Müller <jm@example.com>
				to: "Alice <alice@example.com>, bob@example.com"
				cc: carol@example.com
				date: 2026-11-30T10:15:00+01:00
				""");
	}

	@Test
	void anAttachmentNamedMetaYamlIsNumbered() {
		final MailParts mail = mail("Meta", Optional.of("text"), Optional.empty(), List.of(part("meta.yaml", "text/plain")));

		assertThat(files(mail)).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml",
				"meta (2).yaml");
	}

	@Test
	void theReadmeOfAPlainMail() throws IOException {
		final List<MailFile> files = files(read("plain.eml"));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml");
		assertThat(text(files, "README.md")).isEqualTo("""
				# Grüße aus Berlin

				- **From:** Jürgen Müller \\<jm@example.com>
				- **To:** Alice \\<alice@example.com>, bob@example.com
				- **Cc:** carol@example.com
				- **Date:** 2026-11-30 10:15

				Hallo Alice,

				schöne Grüße!
				Jürgen
				""");
	}

	@Test
	void allHeadersInOrderARepeatedOneAsAList() throws IOException {
		assertThat(text(files(read("plain.eml")), "headers.yaml")).startsWith("""
				From: "Jürgen Müller <jm@example.com>"
				To: "Alice <alice@example.com>, bob@example.com"
				Cc: "carol@example.com"
				Subject: "Grüße aus Berlin"
				Date: "Mon, 30 Nov 2026 09:15:00 +0000"
				Message-ID: "<plain-1@example.com>"
				Received:
				- "from a.example by b.example"
				- "from c.example by a.example"
				""");
	}

	@Test
	void anHtmlMailIsConvertedAndItsHtmlKept() throws IOException {
		final List<MailFile> files = files(read("html-only.eml"));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml", "mail.html");
		assertThat(text(files, "README.md")).contains("- **The HTML as sent:** [mail.html](mail.html)\n")
				.endsWith("\n\n# Big sale\n\nAll **half** price.\n");
		assertThat(text(files, "mail.html")).contains("<h1>Big sale</h1>");
	}

	@Test
	void theAttachmentsAreFilesAndLinked() throws IOException {
		final List<MailFile> files = files(read("attachments.eml"));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml", "invoice.pdf",
				"Счёт.pdf", "Übersicht.txt");
		// the plain text is there: no conversion, no mail.html
		assertThat(text(files, "README.md")).contains("- **Attachments:** [invoice.pdf](invoice.pdf), "
				+ "[Счёт.pdf](%D0%A1%D1%87%D1%91%D1%82.pdf), [Übersicht.txt](%C3%9Cbersicht.txt)\n")
				.endsWith("\n\nSee the invoices.\n");
		assertThat(text(files, "invoice.pdf")).isEqualTo("%PDF-1.4\n");
	}

	@Test
	void aPictureInTheTextLeadsToItsFile() throws IOException {
		final List<MailFile> files = files(read("inline-picture.eml"));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml", "mail.html",
				"part-1.png");
		assertThat(text(files, "README.md")).endsWith("\n\nOur logo: ![Logo](<part-1.png>)\n");
	}

	@Test
	void aForwardedMailIsAnEmlNamedByItsSubject() throws IOException {
		final List<MailFile> files = files(read("forwarded.eml"));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml", "Plan.eml");
		assertThat(text(files, "Plan.eml")).contains("Subject: Plan");
	}

	@Test
	void whatCouldNotBeReadIsSaid() throws IOException {
		assertThat(text(files(read("odd-parts.eml")), "README.md"))
				.contains("- **Could not be read:** text/plain; charset=x-unknown, application/octet-stream; name=\"data.bin\"\n");
	}

	@Test
	void namesAreMadePlainAndNeverTakenTwice() {
		final List<MailFile> files = files(mail("x", Optional.of("t"), Optional.empty(), List.of(
				part("../../etc/passwd", "text/plain"), part(".htaccess", "text/plain"), part("README.md", "text/markdown"),
				part("a:b?.pdf", "application/pdf"), part("a b.pdf", "application/pdf"), part("A b.PDF", "application/pdf"),
				part(MAIL, "message/rfc822"), part(null, "application/x-unknown"), part("  ", "image/jpeg"),
				part("x".repeat(200) + ".jpeg", "image/jpeg"), part("Plan.eml", "message/rfc822"))));

		assertThat(files).extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml",
				"etc passwd", "htaccess", "README (2).md", "a b .pdf", "a b.pdf", "A b (2).PDF",
				"2026-11-30 1015 Grüße aus Berlin (2).eml", "part-8.bin", "part-9.jpg", "x".repeat(MailFolder.NAME_LENGTH - 5) + ".jpeg", "Plan.eml");
	}

	@Test
	void theMarkupOfAMailStaysText() {
		final List<MailFile> files = MailFolder.files(new MailParts(List.of(), "**Win** <b>now</b> [x](javascript:y)",
				"<script>", "", "", Optional.of(Instant.parse("2026-12-01T23:30:00Z")), Optional.of("text"),
				Optional.empty(), List.of(), List.of()), MAIL, BERLIN);

		assertThat(text(files, "README.md")).startsWith("""
				# \\*\\*Win\\*\\* \\<b>now\\</b> [x\\](javascript:y)

				- **From:** \\<script>
				- **Date:** 2026-12-02 00:30
				""");
	}

	@Test
	void withoutSubjectTextOrPeopleItStillHasItsHeading() {
		assertThat(text(MailFolder.files(new MailParts(List.of(), "", "", "", "", Optional.empty(), Optional.empty(),
				Optional.empty(), List.of(), List.of()), MAIL, BERLIN), "README.md")).isEqualTo("# (no subject)\n");
	}

	@Test
	void aLongNameIsCutToItsLengthKeepingItsStartAndEnding() {
		final String fits = "a" + "x".repeat(MailFolder.NAME_LENGTH - 6) + " .pdf";
		final String over = "b" + "x".repeat(MailFolder.NAME_LENGTH - 4) + ".pdf";
		final String tenLong = "c" + "x".repeat(MailFolder.NAME_LENGTH) + ".abcdefghi";
		final String elevenLong = "d" + "x".repeat(MailFolder.NAME_LENGTH) + ".abcdefghij";

		assertThat(files(mail("x", Optional.of("t"), Optional.empty(), List.of(part(fits, "application/pdf"),
				part(over, "application/pdf"), part(tenLong, "text/plain"), part(elevenLong, "text/plain")))))
				.extracting(MailFile::name).containsExactly("README.md", "headers.yaml", "meta.yaml", fits,
						"b" + "x".repeat(MailFolder.NAME_LENGTH - 5) + ".pdf",
						"c" + "x".repeat(MailFolder.NAME_LENGTH - 11) + ".abcdefghi",
						"d" + "x".repeat(MailFolder.NAME_LENGTH - 1));
	}

	@Test
	void aShortNameTakenKeepsItsEnding() {
		assertThat(files(mail("x", Optional.of("t"), Optional.empty(), List.of(part("a.pdf", "application/pdf"),
				part("a.pdf", "application/pdf"))))).extracting(MailFile::name)
				.containsExactly("README.md", "headers.yaml", "meta.yaml", "a.pdf", "a (2).pdf");
	}
}
