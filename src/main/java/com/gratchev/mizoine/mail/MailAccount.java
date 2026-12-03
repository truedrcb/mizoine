package com.gratchev.mizoine.mail;

/**
 * f15 step 107 (D143, D144, D146): one mail account of a user, as its accounts file gives it.
 *
 * @param name a short word, shown in the list and sent back to import (e.g. {@code gmail})
 * @param host the IMAP server
 * @param port its port (993 for {@link Security#TLS}, 143 for {@link Security#STARTTLS} by default)
 * @param security how the connection is protected; there is no plain connection (D144)
 * @param login the account's login
 * @param password for Gmail an app password; never shown
 * @param mailbox the one folder searched (D146), {@code INBOX} by default
 */
public record MailAccount(String name, String host, int port, Security security, String login, MailPassword password,
		String mailbox) {

	/** D144: TLS from the first byte, or STARTTLS made mandatory; the server's certificate checked either way. */
	public enum Security {
		TLS(993), STARTTLS(143);

		private final int defaultPort;

		Security(final int defaultPort) {
			this.defaultPort = defaultPort;
		}

		int defaultPort() {
			return defaultPort;
		}
	}
}
