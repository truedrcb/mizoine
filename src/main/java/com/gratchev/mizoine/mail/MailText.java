package com.gratchev.mizoine.mail;

import java.io.UnsupportedEncodingException;

import jakarta.mail.internet.MimeUtility;

/** The words of a mail's headers, for people: f15 (the list) and f17 (unpacking). */
final class MailText {

	private MailText() {
	}

	/** Encoded words ({@code =?UTF-8?Q?Gr=C3=BC=C3=9Fe?=}) decoded; as written where they cannot be. */
	static String decoded(final String text) {
		try {
			return MimeUtility.decodeText(text);
		} catch (final UnsupportedEncodingException e) {
			return text;
		}
	}

	/** A header's value on one line, decoded. */
	static String value(final String written) {
		return decoded(MimeUtility.unfold(written).strip());
	}
}
