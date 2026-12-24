package com.gratchev.mizoine.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import com.gratchev.mizoine.files.FileNames;

/**
 * f15 step 110 (D149): the name of an imported mail's file, {@code YYYY-MM-DD HHMM subject.eml}. It starts with the
 * date, so it is never hidden; the subject keeps no separator, {@code %}, control or format character, nor a
 * character Windows forbids in names.
 */
final class MailFileName {

	/** D149: the subject's most characters in the name. */
	static final int SUBJECT_LENGTH = 80;

	private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm");

	private MailFileName() {
	}

	static String of(final Instant date, final String subject, final ZoneId zone) {
		final String cut = plain(subject).codePoints().limit(SUBJECT_LENGTH)
				.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
		return MINUTE.format(date.atZone(zone)) + " " + (cut.isEmpty() ? "(no subject)" : cut) + ".eml";
	}

	/** A text as a name: each run of the characters a name keeps not is one space; stripped. */
	static String plain(final String text) {
		return FileNames.words(text);
	}
}
