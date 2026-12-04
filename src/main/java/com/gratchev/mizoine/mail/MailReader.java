package com.gratchev.mizoine.mail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

import jakarta.mail.Header;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.ParseException;

/**
 * f17 step 1 (D9): a mail ({@code .eml}) read into its parts, with Jakarta Mail (f15 D142). A part that cannot be
 * decoded is named, the rest is read. Pure: bytes in, parts out.
 */
final class MailReader {

	/** What was read. */
	sealed interface Read {

		record Mail(MailParts parts) implements Read {
		}

		/** Not even a header: no mail. */
		record NotAMail() implements Read {
		}
	}

	/** Parts in parts read to this depth; deeper is "could not be read" (no mail nests so deep; the stack holds). */
	static final int MAX_DEPTH = 50;

	private static final Session SESSION = Session.getInstance(new Properties());
	/** A header's name (RFC 5322): printable ASCII without ':' and space. */
	private static final Pattern NAME = Pattern.compile("[!-9;-~]+");

	private MailReader() {
	}

	static Read read(final byte[] source) {
		try {
			final MimeMessage message = new MimeMessage(SESSION, new ByteArrayInputStream(source));
			final List<MailHeader> headers = headers(message);
			if (headers.isEmpty()) {
				return new Read.NotAMail();
			}
			final Walk walk = new Walk();
			walk.part(message, 0);
			return new Read.Mail(new MailParts(headers, header(message, "Subject"), header(message, "From"),
					header(message, "To"), header(message, "Cc"), Optional.ofNullable(message.getSentDate()).map(Date::toInstant),
					walk.text, walk.html, List.copyOf(walk.parts), List.copyOf(walk.unreadable)));
		} catch (final MessagingException e) {
			return new Read.NotAMail();
		}
	}

	private static List<MailHeader> headers(final MimeMessage message) throws MessagingException {
		return Collections.list(message.getAllHeaders()).stream().filter(header -> NAME.matcher(header.getName()).matches())
				.map(MailReader::header).toList();
	}

	private static MailHeader header(final Header header) {
		return new MailHeader(header.getName(), MailText.value(String.valueOf(header.getValue())));
	}

	/** All values of a header, joined as one; empty without it. */
	private static String header(final MimeMessage message, final String name) throws MessagingException {
		return Optional.ofNullable(message.getHeader(name, ", ")).map(MailText::value).orElse("");
	}

	/** The parts, depth first: the first plain text and HTML that are no attachment, then everything else. */
	private static final class Walk {

		private Optional<String> text = Optional.empty();
		private Optional<String> html = Optional.empty();
		private final List<MailPart> parts = new ArrayList<>();
		private final List<String> unreadable = new ArrayList<>();

		void part(final Part part, final int depth) throws MessagingException {
			try {
				if (part.isMimeType("multipart/*")) {
					nested(part, depth);
				} else if (text.isEmpty() && isBody(part, "text/plain")) {
					text = Optional.of((String) part.getContent());
				} else if (html.isEmpty() && isBody(part, "text/html")) {
					html = Optional.of((String) part.getContent());
				} else {
					parts.add(new MailPart(Optional.ofNullable(part.getFileName()).map(MailText::decoded), type(part),
							contentId(part), part.getInputStream().readAllBytes()));
				}
			} catch (final IOException | MessagingException e) {
				unreadable.add(part.getContentType());
			}
		}

		/** The parts in a part, one level deeper; too deep is unreadable (MAX_DEPTH). */
		private void nested(final Part part, final int depth) throws MessagingException, IOException {
			if (depth >= MAX_DEPTH) {
				unreadable.add(part.getContentType());
				return;
			}
			final Multipart multipart = (Multipart) part.getContent();
			for (int i = 0; i < multipart.getCount(); i++) {
				part(multipart.getBodyPart(i), depth + 1);
			}
		}

		/** A text of the mail itself: of that type, no attachment, no file name. */
		private static boolean isBody(final Part part, final String type) throws MessagingException {
			return part.isMimeType(type) && !Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())
					&& part.getFileName() == null;
		}

		private static String type(final Part part) throws MessagingException {
			try {
				return new ContentType(part.getContentType()).getBaseType().toLowerCase(Locale.ROOT);
			} catch (final ParseException e) {
				return "application/octet-stream";
			}
		}

		private static Optional<String> contentId(final Part part) throws MessagingException {
			return Optional.ofNullable(part.getHeader("Content-ID")).map(ids -> ids[0].strip().replaceAll("^<|>$", ""));
		}
	}
}
