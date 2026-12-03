package com.gratchev.mizoine.mail;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.GreenMailUtil;

/** f15: mails and accounts for the tests, against GreenMail's IMAP server on this machine. */
final class TestMail {

	/** GreenMail's certificate is its own: trusted here only, never in {@link MailServers#MailServers(Duration)}. */
	static final Map<String, String> TRUST_GREENMAIL = Map.of("ssl.trust", "*", "ssl.checkserveridentity", "false");

	static final MailServers SERVERS = new MailServers(Duration.ofSeconds(5), TRUST_GREENMAIL);

	private TestMail() {
	}

	static MailAccount account(final String name, final int port, final String login, final String password) {
		return new MailAccount(name, "127.0.0.1", port, MailAccount.Security.TLS, login, new MailPassword(password),
				"INBOX");
	}

	/** The source of a plain text mail, with CRLF line ends as on the wire. */
	static String source(final String from, final String subject, final String body, final Instant date) {
		return "From: " + from + "\r\n"
				+ "To: alice@example.com\r\n"
				+ "Subject: " + subject + "\r\n"
				+ "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(date.atOffset(ZoneOffset.UTC)) + "\r\n"
				+ "Message-ID: <" + date.toEpochMilli() + "@example.com>\r\n"
				+ "MIME-Version: 1.0\r\n"
				+ "Content-Type: text/plain; charset=UTF-8\r\n"
				+ "\r\n"
				+ body + "\r\n";
	}

	static byte[] deliver(final GreenMailUser user, final String from, final String subject, final String body,
			final Instant date) {
		final String source = source(from, subject, body, date);
		user.deliver(GreenMailUtil.newMimeMessage(source));
		return source.getBytes(StandardCharsets.UTF_8);
	}
}
