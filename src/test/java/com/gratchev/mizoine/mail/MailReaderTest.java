package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.mail.MailReader.Read;

/**
 * f17 step 1 (D9): a mail ({@code .eml}) read into its parts: headers, the text, the HTML, and every other part with
 * its bytes. Sample mails in {@code src/test/resources/mails/}.
 */
class MailReaderTest {

	private static MailParts read(final String sample) throws IOException {
		try (InputStream in = MailReaderTest.class.getResourceAsStream("/mails/" + sample)) {
			final Read read = MailReader.read(in.readAllBytes());
			assertThat(read).isInstanceOf(Read.Mail.class);
			return ((Read.Mail) read).parts();
		}
	}

	private static String text(final MailPart part) {
		return new String(part.content(), StandardCharsets.UTF_8);
	}

	@Test
	void aPlainMailHasItsPeopleDateSubjectAndTextDecoded() throws IOException {
		final MailParts mail = read("plain.eml");

		assertThat(mail.subject()).isEqualTo("Grüße aus Berlin");
		assertThat(mail.from()).isEqualTo("Jürgen Müller <jm@example.com>");
		assertThat(mail.to()).isEqualTo("Alice <alice@example.com>, bob@example.com");
		assertThat(mail.cc()).isEqualTo("carol@example.com");
		assertThat(mail.date()).contains(Instant.parse("2026-11-30T09:15:00Z"));
		assertThat(mail.text()).contains("Hallo Alice,\r\n\r\nschöne Grüße!\r\nJürgen\r\n");
		assertThat(mail.html()).isEmpty();
		assertThat(mail.parts()).isEmpty();
		assertThat(mail.unreadable()).isEmpty();
	}

	@Test
	void everyHeaderInOrderDecodedAlsoRepeatedOnes() throws IOException {
		final List<MailHeader> headers = read("plain.eml").headers();

		assertThat(headers).extracting(MailHeader::name).startsWith("From", "To", "Cc", "Subject", "Date", "Message-ID",
				"Received", "Received", "MIME-Version", "Content-Type", "Content-Transfer-Encoding");
		assertThat(headers.get(3)).isEqualTo(new MailHeader("Subject", "Grüße aus Berlin"));
		assertThat(headers.get(7)).isEqualTo(new MailHeader("Received", "from c.example by a.example"));
	}

	@Test
	void anHtmlOnlyMailHasItsHtml() throws IOException {
		final MailParts mail = read("html-only.eml");

		assertThat(mail.text()).isEmpty();
		assertThat(mail.html()).hasValueSatisfying(html -> assertThat(html).contains("<h1>Big sale</h1>"));
	}

	@Test
	void bothTextAndHtmlAndTheAttachmentsWithTheirNamesInAnyAlphabet() throws IOException {
		final MailParts mail = read("attachments.eml");

		assertThat(mail.text()).contains("See the invoices.");
		assertThat(mail.html()).hasValueSatisfying(html -> assertThat(html).contains("<i>invoices</i>"));
		assertThat(mail.parts()).extracting(MailPart::name).containsExactly(
				java.util.Optional.of("invoice.pdf"), java.util.Optional.of("Счёт.pdf"), java.util.Optional.of("Übersicht.txt"));
		assertThat(mail.parts()).extracting(MailPart::type).containsExactly("application/pdf", "application/pdf", "text/plain");
		assertThat(text(mail.parts().getFirst())).isEqualTo("%PDF-1.4\n");
		// an attached text file stays a file, it is not the mail's text
		assertThat(text(mail.parts().get(2))).isEqualTo("a list");
	}

	@Test
	void anInlinePictureHasItsContentId() throws IOException {
		final MailParts mail = read("inline-picture.eml");

		assertThat(mail.html()).hasValueSatisfying(html -> assertThat(html).contains("cid:logo@example.com"));
		assertThat(mail.parts()).singleElement().satisfies(picture -> {
			assertThat(picture.name()).isEmpty();
			assertThat(picture.type()).isEqualTo("image/png");
			assertThat(picture.contentId()).contains("logo@example.com");
			assertThat(picture.content()).startsWith(0x89, 'P', 'N', 'G');
		});
	}

	@Test
	void aForwardedMailIsAPartOfItsOwnWithItsWholeSource() throws IOException {
		final MailParts mail = read("forwarded.eml");

		assertThat(mail.text()).contains("Have a look.");
		assertThat(mail.parts()).singleElement().satisfies(forwarded -> {
			assertThat(forwarded.type()).isEqualTo("message/rfc822");
			assertThat(forwarded.name()).isEmpty();
			assertThat(text(forwarded)).contains("Subject: Plan").contains("The plan.");
		});
	}

	@Test
	void aPartThatCannotBeReadIsNamedAndTheRestIsRead() throws IOException {
		final MailParts mail = read("odd-parts.eml");

		assertThat(mail.unreadable()).containsExactly("text/plain; charset=x-unknown",
				"application/octet-stream; name=\"data.bin\"");
		assertThat(mail.text()).isEmpty();
		// the line break before a boundary belongs to the boundary
		assertThat(mail.html()).contains("<p>Readable.</p>");
		assertThat(mail.parts()).isEmpty();
	}

	@Test
	void withoutAnyHeaderItIsNoMail() {
		assertThat(MailReader.read("just some text\n".getBytes(StandardCharsets.UTF_8))).isInstanceOf(Read.NotAMail.class);
		assertThat(MailReader.read(new byte[0])).isInstanceOf(Read.NotAMail.class);
	}

	@Test
	void aMailWithoutSubjectOrDateHasNone() {
		final Read read = MailReader.read("From: bob@example.com\r\n\r\nhi\r\n".getBytes(StandardCharsets.UTF_8));

		assertThat(read).isInstanceOfSatisfying(Read.Mail.class, mail -> {
			assertThat(mail.parts().subject()).isEmpty();
			assertThat(mail.parts().to()).isEmpty();
			assertThat(mail.parts().date()).isEmpty();
			assertThat(mail.parts().text()).contains("hi\r\n");
		});
	}

	@Test
	void aMailNestedDeeperThanAnyMailIsReadToThatDepth() {
		// the mail is untrusted: thousands of parts in parts must not take the server down
		final int depth = 5_000;
		final StringBuilder mail = new StringBuilder("From: bob@example.com\r\nSubject: Deep\r\n");
		for (int i = 0; i < depth; i++) {
			mail.append("Content-Type: multipart/mixed; boundary=\"b").append(i).append("\"\r\n\r\n--b").append(i)
					.append("\r\n");
		}
		mail.append("Content-Type: text/plain\r\n\r\ndeep inside\r\n");
		for (int i = depth - 1; i >= 0; i--) {
			mail.append("--b").append(i).append("--\r\n");
		}

		final Read read = MailReader.read(mail.toString().getBytes(StandardCharsets.US_ASCII));

		assertThat(read).isInstanceOfSatisfying(Read.Mail.class, deep -> {
			assertThat(deep.parts().text()).isEmpty();
			assertThat(deep.parts().unreadable()).singleElement().asString()
					.startsWith("multipart/mixed; boundary=\"b" + MailReader.MAX_DEPTH);
		});
	}
}
