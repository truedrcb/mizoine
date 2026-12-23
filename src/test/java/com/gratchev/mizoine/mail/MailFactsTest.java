package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** f28 step 2 (D2, D7): the facts of a mail worth searching: who wrote to whom, when, about what. */
class MailFactsTest {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	private static byte[] sample(final String name) throws IOException {
		try (InputStream in = MailFactsTest.class.getResourceAsStream("/mails/" + name)) {
			return in.readAllBytes();
		}
	}

	@Test
	void aMailTellsItsSubjectSendersAndDate() throws IOException {
		assertThat(MailFacts.of(sample("attachments.eml"), BERLIN)).hasValueSatisfying(facts -> assertThat(facts.values())
				.containsExactly(
						Map.entry("type", "message/rfc822"),
						Map.entry("subject", "Invoices"),
						Map.entry("from", "bob@example.com"),
						Map.entry("to", "alice@example.com"),
						Map.entry("date", "2026-12-02T11:00:00+01:00")));
	}

	@Test
	void aCopyIsNamedAndAnEmptyHeaderIsLeftOut() {
		final String mail = "From: Bob <bob@example.com>\r\nTo: alice@example.com\r\nCc: carol@example.com\r\nSubject: \r\n\r\nHi\r\n";

		assertThat(MailFacts.of(mail.getBytes(StandardCharsets.UTF_8), BERLIN).orElseThrow().values()).containsExactly(
				Map.entry("type", "message/rfc822"),
				Map.entry("from", "Bob <bob@example.com>"),
				Map.entry("to", "alice@example.com"),
				Map.entry("cc", "carol@example.com"));
	}

	@Test
	void somethingThatIsNoMailHasNoFacts() {
		assertThat(MailFacts.of(new byte[0], BERLIN)).isEmpty();
	}
}
