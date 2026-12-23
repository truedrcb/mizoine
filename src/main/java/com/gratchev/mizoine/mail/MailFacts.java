package com.gratchev.mizoine.mail;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;

import com.gratchev.mizoine.facts.Facts;

/** f28 step 2 (D2, D7): the facts of a mail worth searching; every header stays in {@code headers.yaml}. Pure. */
public final class MailFacts {

	private MailFacts() {
	}

	/**
	 * @param zone the time zone of its date, as in the unpacked mail's {@code README.md}
	 * @return empty for something that is no mail
	 */
	public static Optional<Facts> of(final byte[] mail, final ZoneId zone) {
		return switch (MailReader.read(mail)) {
			case MailReader.Read.NotAMail _ -> Optional.empty();
			case MailReader.Read.Mail read -> Optional.of(of(read.parts(), zone));
		};
	}

	static Facts of(final MailParts parts, final ZoneId zone) {
		return Facts.builder()
				.text("type", "message/rfc822")
				.text("subject", parts.subject())
				.text("from", parts.from())
				.text("to", parts.to())
				.text("cc", parts.cc())
				.time("date", parts.date().map(date -> OffsetDateTime.ofInstant(date, zone)).orElse(null))
				.build();
	}
}
