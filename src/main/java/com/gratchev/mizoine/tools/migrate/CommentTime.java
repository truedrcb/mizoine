package com.gratchev.mizoine.tools.migrate;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * f29 (D5): when a comment was written. Its id begins with the writer's local time; {@code creationDate} is only
 * second, as early versions wrote it in UTC and on a clock of 12 hours ({@code 14:11} as {@code 01:11}).
 */
final class CommentTime {

	private static final Pattern ID = Pattern.compile("(\\d{4}-\\d\\d-\\d\\d-\\d{6}).*");
	private static final DateTimeFormatter IN_ID = DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss");
	private static final DateTimeFormatter IN_NAME = DateTimeFormatter.ofPattern("uuuu-MM-dd HHmm");

	private CommentTime() {
	}

	/** The comment's {@code meta.json} with the better of the two times. */
	static OldMeta of(final String id, final OldMeta meta) {
		return inId(id).map(meta::createdAt).orElse(meta);
	}

	private static Optional<LocalDateTime> inId(final String id) {
		final Matcher matcher = ID.matcher(id);
		try {
			return matcher.matches() ? Optional.of(LocalDateTime.parse(matcher.group(1), IN_ID)) : Optional.empty();
		} catch (final DateTimeException _) {
			return Optional.empty();
		}
	}

	/** As a name begins. */
	static Optional<String> text(final OldMeta meta) {
		return meta.created().map(IN_NAME::format);
	}
}
