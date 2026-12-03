package com.gratchev.mizoine.mail;

import java.io.ByteArrayInputStream;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryWriter.Precondition;
import com.gratchev.mizoine.repositories.RepositoryWriter.Result;

/**
 * f15 step 110 (D143, D149, D150, D151): chosen mails, each written whole (its source exactly as stored) into the
 * repository's one inbox, the same for all users. An imported mail is an upload like any other there: the same
 * writer, checks and change event, never over an existing file; nothing remembers what was imported. Only from the
 * user's own accounts.
 */
public class MailImport {

	private static final Logger LOG = LoggerFactory.getLogger(MailImport.class);

	/** A mail the user chose: which of their accounts, and which mail in its mailbox. */
	public record Requested(String account, MailId id) {
	}

	/** What became of one chosen mail. */
	public sealed interface Imported {

		/** @param url the new file's address */
		record Done(String name, String url) implements Imported {
		}

		/** D150: a file or folder of that name is in the inbox already; it is kept. */
		record Exists(String name) implements Imported {
		}

		/** Larger than the largest file that may be written; not even fetched. */
		record TooLarge() implements Imported {
		}

		record Failed(String reason) implements Imported {
		}
	}

	/** An account's mailbox for this import: open, or why not. */
	private sealed interface Mailbox {
	}

	private record Opened(MailServers.Open open) implements Mailbox {
	}

	private record Refused(String reason) implements Mailbox {
	}

	private final MailAccounts accounts;
	private final MailServers servers;
	private final RepositoryFiles files;
	private final Inbox inbox;
	private final long maxFileSize;
	private final ZoneId zone;

	/**
	 * @param maxFileSize the largest file that may be written, as for every upload
	 * @param zone the server's time zone, for the time in a file's name
	 */
	public MailImport(final MailAccounts accounts, final MailServers servers, final RepositoryFiles files,
			final Inbox inbox, final long maxFileSize, final ZoneId zone) {
		this.accounts = accounts;
		this.servers = servers;
		this.files = files;
		this.inbox = inbox;
		this.maxFileSize = maxFileSize;
		this.zone = zone;
	}

	/** D151: whether the user has mail accounts and may write in the repository's inbox; never an exception. */
	public boolean available(final String user, final String repository) {
		return !accounts.of(user).isEmpty() && inbox.find(user, repository).isPresent();
	}

	/** Step 112: whether a folder's page offers Mail: the inbox itself, where mail is available (D151). */
	public boolean offeredIn(final String user, final String repository, final List<String> folder) {
		return inbox.isInbox(folder) && available(user, repository);
	}

	/**
	 * @return what became of each mail, in the order asked; empty (nothing done) unless every account is one of the
	 *         user's own and the user may write in the repository's inbox (D151)
	 */
	public Optional<List<Imported>> importMails(final String user, final String repository, final List<Requested> mails) {
		final Map<String, MailAccount> mine = accounts.of(user).stream()
				.collect(Collectors.toMap(MailAccount::name, Function.identity()));
		if (!available(user, repository) || !mails.stream().map(Requested::account).allMatch(mine::containsKey)) {
			return Optional.empty();
		}
		// one connection per account, for all of its mails
		final Map<String, Mailbox> open = new HashMap<>();
		try {
			return Optional.of(mails.stream().map(mail -> importOne(user, repository, mail,
					open.computeIfAbsent(mail.account(), name -> open(mine.get(name))))).toList());
		} finally {
			open.values().stream().filter(Opened.class::isInstance).forEach(mailbox -> ((Opened) mailbox).open().close());
		}
	}

	private Mailbox open(final MailAccount account) {
		try {
			return new Opened(servers.open(account));
		} catch (final MailException e) {
			return new Refused(e.getMessage());
		} catch (final RuntimeException e) {
			return new Refused(unexpected(account.name(), e));
		}
	}

	private Imported importOne(final String user, final String repository, final Requested mail, final Mailbox mailbox) {
		return switch (mailbox) {
			case Refused refused -> new Imported.Failed(refused.reason());
			case Opened opened -> fetched(user, repository, opened.open(), mail);
		};
	}

	private Imported fetched(final String user, final String repository, final MailServers.Open mailbox,
			final Requested requested) {
		try {
			return switch (mailbox.fetch(requested.id(), maxFileSize)) {
				case MailServers.Fetched.Mail mail -> write(user, repository, mail);
				case MailServers.Fetched.TooLarge large -> new Imported.TooLarge();
				case MailServers.Fetched.Gone gone -> new Imported.Failed("the mail is no longer in the mailbox");
			};
		} catch (final MailException e) {
			return new Imported.Failed(e.getMessage());
		} catch (final RuntimeException e) {
			return new Imported.Failed(unexpected(requested.account(), e));
		}
	}

	/** The mail library failing (on a mail it cannot read, say): the cause for the log, the mail says so. */
	private static String unexpected(final String account, final RuntimeException e) {
		LOG.warn("Importing from the mail account '{}' failed", account, e);
		return "the server answered with an error";
	}

	private Imported write(final String user, final String repository, final MailServers.Fetched.Mail mail) {
		final String name = MailFileName.of(mail.date(), mail.subject(), zone);
		final List<String> file = inbox.file(name);
		try {
			return switch (files.write(user, repository, file, new ByteArrayInputStream(mail.source()), maxFileSize,
					Precondition.CREATE_ONLY)) {
				case Result.Created created -> {
					LOG.info("Imported a mail into the inbox of {}: {}", repository, name);
					yield new Imported.Done(name, RepositoryFiles.url(repository, file, false));
				}
				// a file or a folder of that name
				case Result.PreconditionFailed failed -> new Imported.Exists(name);
				case Result.IsFolder folder -> new Imported.Exists(name);
				case Result.TooLarge large -> new Imported.TooLarge();
				// the inbox gone meanwhile; never a replace with create-only
				default -> new Imported.Failed("the inbox cannot be written");
			};
		} catch (final RepositoryFiles.NotVisibleException e) {
			// the user may no longer write in the inbox
			return new Imported.Failed("the inbox cannot be written");
		}
	}
}
