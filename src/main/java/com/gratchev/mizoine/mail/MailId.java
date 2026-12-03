package com.gratchev.mizoine.mail;

import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * f15 step 108: a mail in one mailbox, as IMAP names it for good: the mailbox's UIDVALIDITY and the mail's UID. When
 * the mailbox is made anew, its UIDVALIDITY changes and every old id names nothing. As text (step 111, also in JSON):
 * {@code <uidvalidity>-<uid>}.
 */
public record MailId(long uidValidity, long uid) {

	private static final Pattern TEXT = Pattern.compile("(\\d{1,18})-(\\d{1,18})");

	/** @throws IllegalArgumentException unless it is the text of an id */
	@JsonCreator
	public static MailId parse(final String text) {
		final var matcher = TEXT.matcher(text);
		if (!matcher.matches()) {
			throw new IllegalArgumentException("not a mail id");
		}
		return new MailId(Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2)));
	}

	@JsonValue
	public String text() {
		return uidValidity + "-" + uid;
	}
}
