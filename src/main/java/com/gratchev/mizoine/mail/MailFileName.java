package com.gratchev.mizoine.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/**
 * f15 step 110 (D149): the name of an imported mail's file, {@code YYYY-MM-DD HHMM subject.eml}. It starts with the
 * date, so it is never hidden; the subject keeps no separator, {@code %}, control or format character, nor a
 * character Windows forbids in names.
 */
final class MailFileName {

	/** D149: the subject's most characters in the name. */
	static final int SUBJECT_LENGTH = 80;

	private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm");

	/**
	 * Separators, {@code %} (D3), control and format characters (such as a right-to-left override), spaces, and the
	 * characters Windows forbids in names (so a clone of the repository there holds the file).
	 */
	private static final Pattern NOT_PLAIN = Pattern.compile("[/\\\\%:?*\"<>|\\p{Cc}\\p{Cf}\\p{Z}]+");

	private MailFileName() {
	}

	static String of(final Instant date, final String subject, final ZoneId zone) {
		final String cut = plain(subject).codePoints().limit(SUBJECT_LENGTH)
				.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
		return MINUTE.format(date.atZone(zone)) + " " + (cut.isEmpty() ? "(no subject)" : cut) + ".eml";
	}

	/** A text as a name: each run of the characters a name keeps not is one space; stripped. */
	static String plain(final String text) {
		return NOT_PLAIN.matcher(text).replaceAll(" ").strip();
	}
}
