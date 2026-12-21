package com.gratchev.mizoine.mail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Consumer;

import javax.net.ssl.SSLException;

import org.eclipse.angus.mail.imap.IMAPFolder;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.FolderNotFoundException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.MailDateFormat;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.BodyTerm;
import jakarta.mail.search.FromStringTerm;
import jakarta.mail.search.OrTerm;
import jakarta.mail.search.RecipientStringTerm;
import jakarta.mail.search.SearchTerm;
import jakarta.mail.search.SubjectTerm;

/**
 * f15 step 108 (D142, D144, D145, D147, D148): the mailboxes of mail accounts over IMAP. A mailbox is opened read-only,
 * so nothing in it changes, not even a mail's "read" flag. The connection is protected by TLS, or by STARTTLS made
 * mandatory, with the server's certificate and name checked; a failure becomes a reason in words.
 */
public class MailServers {

	/** The newest matching mails, newest first, and how many matched in all. */
	public record Found(List<MailSummary> mails, int total) {
	}

	/** A mail fetched whole, or why not. */
	public sealed interface Fetched {

		/** @param source the mail exactly as the server stores it */
		record Mail(byte[] source, Instant date, String subject) implements Fetched {
		}

		record TooLarge() implements Fetched {
		}

		/** The id names no mail: deleted meanwhile, or the mailbox made anew. */
		record Gone() implements Fetched {
		}
	}

	/** The headers a line of the list needs; read from the mail itself, never from the server's summary of it. */
	private static final String DATE = "Date";
	private static final String FROM = "From";
	private static final String SUBJECT = "Subject";

	/** f25 (D2): how many mails' headers are read at a time: soon something to see, and few round trips. */
	private static final int BATCH = 10;

	private final Duration timeout;
	private final Map<String, String> testOnly;

	public MailServers(final Duration timeout) {
		this(timeout, Map.of());
	}

	/** @param testOnly more session settings, without the protocol's prefix: in the tests, to trust GreenMail */
	MailServers(final Duration timeout, final Map<String, String> testOnly) {
		this.timeout = timeout;
		this.testOnly = testOnly;
	}

	/** @throws MailException with the reason in words when the server cannot be used */
	public Open open(final MailAccount account) throws MailException {
		try {
			final Store store = Session.getInstance(properties(account)).getStore(protocol(account));
			store.connect(account.host(), account.port(), account.login(), account.password().reveal());
			return new Open(account, store);
		} catch (final MessagingException e) {
			throw new MailException(reason(e));
		}
	}

	Properties properties(final MailAccount account) {
		final String prefix = "mail." + protocol(account) + ".";
		final Properties properties = new Properties();
		final String millis = Long.toString(timeout.toMillis());
		properties.put(prefix + "connectiontimeout", millis);
		properties.put(prefix + "timeout", millis);
		properties.put(prefix + "writetimeout", millis);
		properties.put(prefix + "ssl.checkserveridentity", "true");
		// fetching a mail never sets its \Seen flag, also where a server would ignore read-only (D148)
		properties.put(prefix + "peek", "true");
		if (account.security() == MailAccount.Security.STARTTLS) {
			properties.put(prefix + "starttls.enable", "true");
			properties.put(prefix + "starttls.required", "true");
		}
		testOnly.forEach((key, value) -> properties.put(prefix + key, value));
		return properties;
	}

	private static String protocol(final MailAccount account) {
		return account.security() == MailAccount.Security.TLS ? "imaps" : "imap";
	}

	/** The reason for the user; never the server's own words, which may quote what was sent. */
	static String reason(final MessagingException e) {
		if (e instanceof AuthenticationFailedException) {
			return "the login was refused";
		}
		if (causedBy(e, GeneralSecurityException.class)) {
			return "no secure connection: the server's certificate is not trusted";
		}
		if (causedBy(e, SSLException.class)) {
			return "no secure connection: the server offers no TLS on this port";
		}
		if (String.valueOf(e.getMessage()).contains("STARTTLS")) {
			return "no secure connection: the server offers no STARTTLS";
		}
		if (causedBy(e, ConnectException.class) || causedBy(e, UnknownHostException.class)
				|| causedBy(e, NoRouteToHostException.class) || causedBy(e, SocketTimeoutException.class)) {
			return "the server cannot be reached";
		}
		return "the server answered with an error";
	}

	private static boolean causedBy(final Throwable e, final Class<? extends Throwable> kind) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (kind.isInstance(cause)) {
				return true;
			}
		}
		return false;
	}

	/** One account's mailbox, open until closed. */
	public static final class Open implements AutoCloseable {

		private final MailAccount account;
		private final Store store;
		private Folder folder;

		private Open(final MailAccount account, final Store store) {
			this.account = account;
			this.store = store;
		}

		/**
		 * D145, D147: the newest mails that hold every word (in a sender, a recipient, the subject or the body), or the
		 * newest of all without words.
		 */
		public Found search(final String words, final int limit) throws MailException {
			return search(words, limit, step -> {
			});
		}

		/** f25 step 1: the same, each step told when it is done: how many mails, how many match, then the batches (D2). */
		public Found search(final String words, final int limit, final Consumer<MailStep> steps) throws MailException {
			try {
				final Folder open = folder();
				steps.accept(new MailStep.Opened(account.name(), open.getMessageCount()));
				final Message[] matching = words.isBlank() ? open.getMessages() : open.search(term(words));
				steps.accept(new MailStep.Matched(account.name(), matching.length));
				final long validity = ((UIDFolder) open).getUIDValidity();
				final int oldest = Math.max(0, matching.length - limit);
				final List<MailSummary> mails = new ArrayList<>();
				// the mailbox has them in the order they arrived: the newest are at the end
				for (int end = matching.length; end > oldest; end -= BATCH) {
					final List<MailSummary> batch = read(open, Arrays.copyOfRange(matching, Math.max(oldest, end - BATCH), end),
							validity);
					steps.accept(new MailStep.Read(account.name(), batch));
					mails.addAll(batch);
				}
				return new Found(newestFirst(mails), matching.length);
			} catch (final MessagingException e) {
				throw new MailException(reason(e));
			}
		}

		private List<MailSummary> read(final Folder open, final Message[] messages, final long validity) throws MessagingException {
			fetchHeaders(open, messages);
			return newestFirst(Arrays.stream(messages).map(message -> summary(message, validity)).toList());
		}

		/** Step 110: the mail exactly as stored, unless it is larger than the limit (then not even fetched). */
		public Fetched fetch(final MailId id, final long maxBytes) throws MailException {
			try {
				final Folder open = folder();
				final UIDFolder uids = (UIDFolder) open;
				final Message message = uids.getUIDValidity() == id.uidValidity() ? uids.getMessageByUID(id.uid()) : null;
				if (message == null) {
					return new Fetched.Gone();
				}
				fetchHeaders(open, new Message[] {message});
				if (message.getSize() > maxBytes) {
					return new Fetched.TooLarge();
				}
				final ByteArrayOutputStream source = new ByteArrayOutputStream();
				message.writeTo(source);
				return new Fetched.Mail(source.toByteArray(), date(message), subject(message));
			} catch (final MessagingException e) {
				throw new MailException(reason(e));
			} catch (final IOException e) {
				throw new MailException("the mail could not be read");
			}
		}

		private Folder folder() throws MessagingException, MailException {
			if (folder == null) {
				final Folder named = store.getFolder(account.mailbox());
				try {
					named.open(Folder.READ_ONLY);
				} catch (final FolderNotFoundException e) {
					throw new MailException("there is no mailbox '" + account.mailbox() + "'");
				}
				folder = named;
			}
			return folder;
		}

		/**
		 * The headers, size, arrival and UID of these mails, in one request. Not the server's summary of a mail (its IMAP
		 * ENVELOPE): a server may fail to make one for a mail with an unusual or broken sender, which would fail the
		 * whole account (reported in the live check).
		 */
		private static void fetchHeaders(final Folder folder, final Message[] messages) throws MessagingException {
			final FetchProfile profile = new FetchProfile();
			profile.add(DATE);
			profile.add(FROM);
			profile.add(SUBJECT);
			profile.add(FetchProfile.Item.SIZE);
			profile.add(IMAPFolder.FetchProfileItem.INTERNALDATE);
			profile.add(UIDFolder.FetchProfileItem.UID);
			folder.fetch(messages, profile);
		}

		private MailSummary summary(final Message message, final long validity) {
			try {
				return new MailSummary(account.name(), new MailId(validity, ((UIDFolder) message.getFolder()).getUID(message)),
						date(message), from(message), subject(message), Math.max(0, message.getSize()));
			} catch (final MessagingException e) {
				throw new IllegalStateException(e);
			}
		}

		@Override
		public void close() {
			try {
				// closes its open folder too
				store.close();
			} catch (final MessagingException e) {
				// read-only: nothing is lost when closing fails
			}
		}
	}

	/** By the date each was sent, which need not be the order they arrived. */
	static List<MailSummary> newestFirst(final List<MailSummary> mails) {
		return mails.stream().sorted(Comparator.comparing(MailSummary::date).reversed()).toList();
	}

	/** D145: every word, each in a sender, a recipient (To, Cc), the subject or the body. */
	private static SearchTerm term(final String words) {
		final SearchTerm[] each = Arrays.stream(words.trim().split("\\s+")).map(word -> (SearchTerm) new OrTerm(
				new SearchTerm[] {new FromStringTerm(word), new RecipientStringTerm(Message.RecipientType.TO, word),
						new RecipientStringTerm(Message.RecipientType.CC, word), new SubjectTerm(word), new BodyTerm(word)}))
				.toArray(SearchTerm[]::new);
		return new AndTerm(each);
	}

	/** When it was sent (its {@code Date} header), else when it arrived, else never. */
	private static Instant date(final Message message) throws MessagingException {
		return header(message, DATE).flatMap(MailServers::parsedDate).or(() -> received(message))
				.map(java.util.Date::toInstant).orElse(Instant.EPOCH);
	}

	private static Optional<java.util.Date> parsedDate(final String text) {
		try {
			return Optional.of(new MailDateFormat().parse(text));
		} catch (final ParseException e) {
			return Optional.empty();
		}
	}

	private static Optional<java.util.Date> received(final Message message) {
		try {
			return Optional.ofNullable(message.getReceivedDate());
		} catch (final MessagingException e) {
			return Optional.empty();
		}
	}

	/** The sender as written ({@code Jürgen Müller <jm@example.com>}), also where it is no valid address. */
	private static String from(final Message message) throws MessagingException {
		return header(message, FROM).map(MailText::decoded).orElse("");
	}

	private static String subject(final Message message) throws MessagingException {
		return header(message, SUBJECT).map(MailText::decoded).orElse("");
	}

	/** A header's first value, on one line. */
	private static Optional<String> header(final Message message, final String name) throws MessagingException {
		return Optional.ofNullable(message.getHeader(name)).map(values -> MimeUtility.unfold(values[0]).strip());
	}

}
