package com.gratchev.mizoine.mail;

/**
 * f15 D143: a mail account's password, the first real secret Mizoine holds. It shows as {@code ***} in every
 * {@code toString}, log line and message, and has nothing a JSON writer could read: only the IMAP login asks for it.
 */
public final class MailPassword {

	private final String value;

	MailPassword(final String value) {
		this.value = value;
	}

	/** For the IMAP login only. */
	String reveal() {
		return value;
	}

	@Override
	public String toString() {
		return "***";
	}
}
