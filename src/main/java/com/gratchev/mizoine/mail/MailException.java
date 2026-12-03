package com.gratchev.mizoine.mail;

/** f15 step 108: a mail server that could not be used; the message is the reason in words, for the user. */
public class MailException extends Exception {

	private static final long serialVersionUID = 1L;

	public MailException(final String reason) {
		super(reason);
	}
}
