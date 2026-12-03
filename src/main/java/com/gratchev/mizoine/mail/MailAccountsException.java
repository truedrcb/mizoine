package com.gratchev.mizoine.mail;

/** f15 step 107: a mail accounts file that cannot be used; the message never holds a password. */
public class MailAccountsException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public MailAccountsException(final String message) {
		super(message);
	}
}
