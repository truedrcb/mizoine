package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.gratchev.mizoine.mail.MailImport.Imported;
import com.gratchev.mizoine.mail.MailImport.Requested;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryChange;
import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.ServerSetupTest;

/**
 * f15 step 110 (D143, D149, D150, D151): chosen mails written whole into the repository's one inbox, as any upload
 * there: the same writer, checks and change event, never over an existing file. Only from the user's own accounts.
 * <ul>
 * <li>{@code notes}: alice and bob everything, with the inbox</li>
 * <li>{@code bare}: alice everything, no inbox folder</li>
 * <li>alice's accounts: {@code home} and {@code broken} (a wrong password); bob's: {@code work}</li>
 * </ul>
 */
@ExtendWith(OutputCaptureExtension.class)
class MailImportTest {

	private static final Instant MONDAY = Instant.parse("2026-11-30T09:15:00Z");
	private static final long LIMIT = 10_000;

	@RegisterExtension
	static final GreenMailExtension GREENMAIL = new GreenMailExtension(ServerSetupTest.IMAPS.dynamicPort())
			.withPerMethodLifecycle(true);

	private final Path inboxDir;
	private final Path accountsDir;
	private final RepositoryFiles files;
	private final Inbox inbox;
	private final List<RepositoryChange> changes = new ArrayList<>();
	private GreenMailUser alice;
	private GreenMailUser bob;

	MailImportTest(@TempDir final Path base) throws IOException {
		this.inboxDir = Files.createDirectories(base.resolve("repos/notes/inbox"));
		Files.createDirectories(base.resolve("repos/bare"));
		Files.writeString(base.resolve("repos/notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/\"]\n");
		Files.writeString(base.resolve("repos/bare.yaml"), "path: bare\naccess:\n  alice: [\"/\"]\n");
		this.accountsDir = Files.createDirectories(base.resolve("accounts"));
		this.files = new RepositoryFiles(new RepositoryRegistry(base.resolve("repos"), new RepositoryFileParser(),
				user -> true, null), new RepositoryWriter(), changes::add);
		this.inbox = new Inbox(files, "inbox");
	}

	@BeforeEach
	void mailboxesAndAccounts() throws IOException {
		alice = GREENMAIL.setUser("alice@example.com", "alice", "secret");
		bob = GREENMAIL.setUser("bob@example.com", "bob", "pw");
		Files.writeString(accountsDir.resolve("alice.yaml"), "accounts:\n" + account("home", "alice", "secret")
				+ account("broken", "alice", "wrong"));
		Files.writeString(accountsDir.resolve("bob.yaml"), "accounts:\n" + account("work", "bob", "pw"));
	}

	private static String account(final String name, final String login, final String password) {
		return "  - {name: %s, host: 127.0.0.1, port: %d, login: %s, password: %s}\n".formatted(name,
				GREENMAIL.getImaps().getPort(), login, password);
	}

	private MailImport mailImport(final long maxFileSize) {
		return new MailImport(new MailAccounts(accountsDir, List::of), TestMail.SERVERS, files, inbox, maxFileSize,
				ZoneOffset.UTC);
	}

	/** The ids of the mails in that mailbox, newest first, as the list shows them. */
	private static List<MailId> ids(final String login, final String password) throws MailException {
		try (MailServers.Open open = TestMail.SERVERS.open(TestMail.account("any", GREENMAIL.getImaps().getPort(), login,
				password))) {
			return open.search("", 50).mails().stream().map(MailSummary::id).toList();
		}
	}

	private Optional<List<Imported>> importAs(final String user, final String repository, final Requested... mails) {
		return mailImport(LIMIT).importMails(user, repository, List.of(mails));
	}

	@Test
	void theMailIsWrittenExactlyAsStoredIntoTheInbox() throws Exception {
		final byte[] source = deliver(alice, "carol@example.com", "Holiday photos", "Look!", MONDAY);

		final Optional<List<Imported>> imported = importAs("alice", "notes", new Requested("home", ids("alice", "secret").getFirst()));

		final String name = "2026-11-30 0915 Holiday photos.eml";
		assertThat(imported).contains(List.of(new Imported.Done(name, "/notes/inbox/2026-11-30%200915%20Holiday%20photos.eml")));
		assertThat(Files.readAllBytes(inboxDir.resolve(name))).isEqualTo(source);
		// as any upload into the inbox: the search index is told, and the frame counts it
		assertThat(changes).extracting(RepositoryChange::path).containsExactly(List.of("inbox", name));
		assertThat(inbox.find("alice", "notes")).hasValueSatisfying(found -> assertThat(found.items()).isEqualTo(1));
	}

	@Test
	void aNameAlreadyInTheInboxIsSkippedAndSaidSo() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "first", MONDAY);
		Files.writeString(inboxDir.resolve("2026-11-30 0915 Holiday.eml"), "kept");

		final Optional<List<Imported>> imported = importAs("alice", "notes", new Requested("home", ids("alice", "secret").getFirst()));

		assertThat(imported).contains(List.of(new Imported.Exists("2026-11-30 0915 Holiday.eml")));
		assertThat(inboxDir.resolve("2026-11-30 0915 Holiday.eml")).hasContent("kept");
	}

	@Test
	void aFolderOfThatNameIsKeptToo() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "first", MONDAY);
		Files.createDirectory(inboxDir.resolve("2026-11-30 0915 Holiday.eml"));

		final Optional<List<Imported>> imported = importAs("alice", "notes", new Requested("home", ids("alice", "secret").getFirst()));

		assertThat(imported).contains(List.of(new Imported.Exists("2026-11-30 0915 Holiday.eml")));
		assertThat(inboxDir.resolve("2026-11-30 0915 Holiday.eml")).isEmptyDirectory();
	}

	@Test
	void importingTheSameMailTwiceKeepsTheFirst() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "x", MONDAY);
		final Requested mail = new Requested("home", ids("alice", "secret").getFirst());

		final Optional<List<Imported>> imported = importAs("alice", "notes", mail, mail);

		assertThat(imported).hasValueSatisfying(results -> assertThat(results).extracting(Object::getClass)
				.containsExactly(Imported.Done.class, Imported.Exists.class));
	}

	@Test
	void aMailLargerThanTheLimitIsNotImported() throws Exception {
		deliver(alice, "carol@example.com", "Large", "x".repeat(500), MONDAY);

		final Optional<List<Imported>> imported = mailImport(300).importMails("alice", "notes",
				List.of(new Requested("home", ids("alice", "secret").getFirst())));

		assertThat(imported).contains(List.of(new Imported.TooLarge()));
		assertThat(inboxDir).isEmptyDirectory();
	}

	@Test
	void onlyFromTheUsersOwnAccounts() throws Exception {
		deliver(bob, "boss@example.com", "Secret plan", "x", MONDAY);
		final MailId bobs = ids("bob", "pw").getFirst();

		assertThat(importAs("alice", "notes", new Requested("work", bobs))).isEmpty();
		assertThat(importAs("alice", "notes", new Requested("nowhere", bobs))).isEmpty();
		assertThat(importAs("carol", "notes", new Requested("work", bobs))).isEmpty();
		assertThat(inboxDir).isEmptyDirectory();
	}

	@Test
	void onlyIntoAnInboxTheUserMayWriteIn() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "x", MONDAY);
		final MailId id = ids("alice", "secret").getFirst();

		assertThat(importAs("alice", "bare", new Requested("home", id))).isEmpty();
		assertThat(importAs("alice", "missing", new Requested("home", id))).isEmpty();
	}

	@Test
	void twoUsersImportIntoTheOneInbox() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "x", MONDAY);
		deliver(bob, "boss@example.com", "Meeting", "x", MONDAY.plusSeconds(60));

		importAs("alice", "notes", new Requested("home", ids("alice", "secret").getFirst()));
		importAs("bob", "notes", new Requested("work", ids("bob", "pw").getFirst()));

		assertThat(inboxDir.toFile().list()).containsExactlyInAnyOrder("2026-11-30 0915 Holiday.eml",
				"2026-11-30 0916 Meeting.eml");
	}

	@Test
	void eachMailSaysWhyItFailedAndTheOthersAreImported() throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "x", MONDAY);
		final MailId id = ids("alice", "secret").getFirst();

		final Optional<List<Imported>> imported = importAs("alice", "notes", new Requested("broken", id),
				new Requested("home", new MailId(id.uidValidity(), id.uid() + 1)), new Requested("home", id));

		assertThat(imported).contains(List.of(new Imported.Failed("the login was refused"),
				new Imported.Failed("the mail is no longer in the mailbox"),
				new Imported.Done("2026-11-30 0915 Holiday.eml", "/notes/inbox/2026-11-30%200915%20Holiday.eml")));
	}

	@Test
	void anAccountThatFailsUnexpectedlySaysSoAndItsCauseIsLogged(final CapturedOutput output) throws Exception {
		deliver(alice, "carol@example.com", "Holiday", "x", MONDAY);
		final MailId id = ids("alice", "secret").getFirst();
		// as the library may fail on a mail it cannot read
		final MailServers failing = new MailServers(Duration.ofSeconds(5)) {
			@Override
			public Open open(final MailAccount account) {
				throw new IllegalStateException("a mail the library cannot read");
			}
		};

		final Optional<List<Imported>> imported = new MailImport(new MailAccounts(accountsDir, List::of), failing, files,
				inbox, LIMIT, ZoneOffset.UTC).importMails("alice", "notes", List.of(new Requested("home", id)));

		assertThat(imported).contains(List.of(new Imported.Failed("the server answered with an error")));
		assertThat(output).contains("home").contains("IllegalStateException: a mail the library cannot read");
	}
}
