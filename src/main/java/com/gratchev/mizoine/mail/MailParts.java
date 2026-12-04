package com.gratchev.mizoine.mail;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * f17 step 1 (D9): a mail read into its parts. Everything is decoded and untrusted.
 *
 * @param headers all, in order, also repeated ones
 * @param subject empty without one; {@code from}, {@code to}, {@code cc} likewise, as written
 * @param date when it was sent (its {@code Date} header)
 * @param text its first plain text that is no attachment
 * @param html its first HTML that is no attachment
 * @param parts every other part, in order
 * @param unreadable the content types of the parts that could not be decoded
 */
public record MailParts(List<MailHeader> headers, String subject, String from, String to, String cc,
		Optional<Instant> date, Optional<String> text, Optional<String> html, List<MailPart> parts,
		List<String> unreadable) {
}
