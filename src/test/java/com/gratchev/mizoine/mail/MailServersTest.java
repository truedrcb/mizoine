package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.mail.TestMail.SERVERS;
import static com.gratchev.mizoine.mail.TestMail.account;
import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.NoRouteToHostException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.gratchev.mizoine.mail.MailServers.Fetched;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;

import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;

/**
 * f15 step 108 (D142, D144, D145, D147, D148): one account's mailbox over IMAP, opened read-only. The list holds only
 * what its headers say, newest first; a mail is fetched whole, exactly as stored; nothing in the mailbox changes.
 */
class MailServersTest {

	private static final Instant MONDAY = Instant.parse("2026-11-30T09:15:00Z");

	@RegisterExtension
	static final GreenMailExtension GREENMAIL = new GreenMailExtension(ServerSetupTest.IMAPS.dynamicPort())
			.withPerMethodLifecycle(true);

	private GreenMailUser alice;
	private MailAccount account;

	@BeforeEach
	void alice() {
		alice = GREENMAIL.setUser("alice@example.com", "alice", "secret");
		account = account("gmail", GREENMAIL.getImaps().getPort(), "alice", "secret");
	}

	private Instant day(final int days) {
		return MONDAY.plus(Duration.ofDays(days));
	}

	private MailServers.Found search(final MailAccount which, final String words, final int limit) throws MailException {
		try (MailServers.Open mailbox = SERVERS.open(which)) {
			return mailbox.search(words, limit);
		}
	}

	@Test
	void withoutWordsTheNewestMailsComeFirstUpToTheLimit() throws MailException {
		deliver(alice, "Bob <bob@example.com>", "Invoice", "the first", day(0));
		deliver(alice, "carol@example.com", "Plan", "the second", day(2));
		deliver(alice, "dave@example.com", "Photos", "the third", day(1));

		final MailServers.Found found = search(account, "", 2);

		assertThat(found.total()).isEqualTo(3);
		assertThat(found.mails()).extracting(MailSummary::subject).containsExactly("Plan", "Photos");
		final MailSummary plan = found.mails().getFirst();
		assertThat(plan.account()).isEqualTo("gmail");
		assertThat(plan.date()).isEqualTo(day(2));
		assertThat(plan.from()).isEqualTo("carol@example.com");
		assertThat(plan.size()).isPositive();
		assertThat(found.mails().get(1).id()).isNotEqualTo(plan.id());
	}

	/** f25 step 1 (D2): how many first, then the newest mails in batches of ten. */
	@Test
	void theStepsAreToldAsTheyAreDone() throws MailException {
		for (int i = 0; i < 25; i++) {
			deliver(alice, "bob@example.com", (i % 2 == 0 ? "even " : "odd ") + i, "x", day(i));
		}
		final List<MailStep> all = new ArrayList<>();
		final List<MailStep> odd = new ArrayList<>();

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			assertThat(mailbox.search("", 22, all::add).mails()).hasSize(22);
			assertThat(mailbox.search("odd", 50, odd::add).total()).isEqualTo(12);
		}

		assertThat(all.subList(0, 2)).containsExactly(new MailStep.Opened("gmail", 25), new MailStep.Matched("gmail", 25));
		assertThat(batches(all)).hasSize(3);
		assertThat(batches(all).get(0)).hasSize(10).startsWith("even 24", "odd 23").endsWith("odd 15");
		assertThat(batches(all).get(1)).hasSize(10).startsWith("even 14");
		assertThat(batches(all).get(2)).containsExactly("even 4", "odd 3");
		assertThat(odd.subList(0, 2)).containsExactly(new MailStep.Opened("gmail", 25), new MailStep.Matched("gmail", 12));
		assertThat(batches(odd)).extracting(List::size).containsExactly(10, 2);
	}

	private static List<List<String>> batches(final List<MailStep> steps) {
		return steps.stream().filter(MailStep.Read.class::isInstance).map(MailStep.Read.class::cast)
				.map(read -> read.mails().stream().map(MailSummary::subject).toList()).toList();
	}

	@Test
	void theSenderIsShownWithItsName() throws MailException {
		deliver(alice, "=?UTF-8?Q?J=C3=BCrgen_M=C3=BCller?= <jm@example.com>", "=?UTF-8?Q?Gr=C3=BC=C3=9Fe?=", "x", day(0));

		final MailSummary mail = search(account, "", 10).mails().getFirst();

		assertThat(mail.from()).isEqualTo("Jürgen Müller <jm@example.com>");
		assertThat(mail.subject()).isEqualTo("Grüße");
	}

	/** A mail without sender or subject: both empty. (Without a date it gets one on delivery here, so its arrival is untested.) */
	@Test
	void aMailWithoutSenderOrSubjectIsListedToo() throws MailException {
		alice.deliver(GreenMailUtil.newMimeMessage("To: alice@example.com\r\nContent-Type: text/plain\r\n\r\nx\r\n"));

		final MailSummary mail = search(account, "", 10).mails().getFirst();

		assertThat(mail.from()).isEmpty();
		assertThat(mail.subject()).isEmpty();
	}

	/**
	 * Reported in the live check: a sender the server cannot summarise (its IMAP ENVELOPE fails to load) failed the
	 * whole account. The mail's own headers are read instead, so such a mail is listed and fetched like any other.
	 */
	@Test
	void aMailWithAnUnusualOrBrokenSenderIsListedAndFetched() throws MailException {
		deliver(alice, "Undisclosed recipients:;", "Newsletter", "x", day(0));
		deliver(alice, "\"Broken <bob@example.com", "Invoice", "x", day(1));

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			final List<MailSummary> mails = mailbox.search("", 50).mails();

			assertThat(mails).extracting(MailSummary::subject).containsExactly("Invoice", "Newsletter");
			assertThat(mails).extracting(MailSummary::from).containsExactly("\"Broken <bob@example.com",
					"Undisclosed recipients:;");
			assertThat(mails).extracting(MailSummary::date).containsExactly(day(1), day(0));
			assertThat(mailbox.fetch(mails.getFirst().id(), 1_000_000)).isInstanceOfSatisfying(Fetched.Mail.class,
					mail -> assertThat(mail.subject()).isEqualTo("Invoice"));
		}
	}

	/** A date that is no date: when it arrived; a subject in an unknown character set: as written. */
	@Test
	void whatCannotBeReadIsShownAsWellAsItCanBe() throws MailException {
		final Instant before = Instant.now().minusSeconds(60);
		alice.deliver(GreenMailUtil.newMimeMessage("From: bob@example.com\r\nTo: alice@example.com\r\n"
				+ "Subject: =?x-unknown?Q?abc?=\r\nDate: next Tuesday\r\nContent-Type: text/plain\r\n\r\nx\r\n"));

		final MailSummary mail = search(account, "", 10).mails().getFirst();

		assertThat(mail.subject()).isEqualTo("=?x-unknown?Q?abc?=");
		assertThat(mail.date()).isAfter(before).isBefore(Instant.now().plusSeconds(60));
	}

	@Test
	void anEmptyMailboxHasNoMails() throws MailException {
		final MailServers.Found found = search(account, "", 50);

		assertThat(found.mails()).isEmpty();
		assertThat(found.total()).isZero();
	}

	/** D145: every word must be found, in the sender, the recipients, the subject or the body. */
	@Test
	void wordsAreFoundInSenderSubjectAndBody() throws MailException {
		deliver(alice, "bob@example.com", "Invoice November", "please pay", day(0));
		deliver(alice, "carol@shop.example", "Your order", "the invoice is attached", day(1));
		deliver(alice, "dave@example.com", "Holiday", "photos", day(2));

		assertThat(search(account, "invoice", 50).mails()).extracting(MailSummary::subject)
				.containsExactly("Your order", "Invoice November");
		// GreenMail compares whole addresses for FROM; real servers find a part of one too
		assertThat(search(account, "carol@shop.example", 50).mails()).extracting(MailSummary::subject)
				.containsExactly("Your order");
		assertThat(search(account, "invoice  pay", 50).mails()).extracting(MailSummary::subject)
				.containsExactly("Invoice November");
		assertThat(search(account, "nothing-like-this", 50).total()).isZero();
	}

	@Test
	void aWrongPasswordIsRefusedInWords() {
		assertThatThrownBy(() -> SERVERS.open(account("gmail", account.port(), "alice", "wrong")))
				.isInstanceOf(MailException.class).hasMessage("the login was refused");
	}

	@Test
	void aServerThatIsNotThereCannotBeReached() throws Exception {
		final int nobody;
		try (ServerSocket socket = new ServerSocket(0)) {
			nobody = socket.getLocalPort();
		}

		assertThatThrownBy(() -> SERVERS.open(account("gmail", nobody, "alice", "secret")))
				.isInstanceOf(MailException.class).hasMessage("the server cannot be reached");
		final MailAccount unknown = new MailAccount("gmail", "mail.invalid", 993, MailAccount.Security.TLS, "alice",
				new MailPassword("secret"), "INBOX");
		assertThatThrownBy(() -> SERVERS.open(unknown))
				.isInstanceOf(MailException.class).hasMessage("the server cannot be reached");
	}

	/** Causes no test server makes (no route, a timeout, a name that does not resolve here), said in words too. */
	@Test
	void eachCauseIsSaidInWords() {
		assertThat(MailServers.reason(new MessagingException("x", new UnknownHostException("mail.invalid"))))
				.isEqualTo("the server cannot be reached");
		assertThat(MailServers.reason(new MessagingException("x", new NoRouteToHostException())))
				.isEqualTo("the server cannot be reached");
		assertThat(MailServers.reason(new MessagingException("x", new SocketTimeoutException())))
				.isEqualTo("the server cannot be reached");
		// never the server's own words, which may quote what was sent
		assertThat(MailServers.reason(new MessagingException("A1 BAD secret"))).isEqualTo("the server answered with an error");
	}

	/** D144: the certificate is checked; GreenMail's own one is not trusted outside the tests. */
	@Test
	void anUntrustedCertificateIsRefused() {
		final MailServers checking = new MailServers(Duration.ofSeconds(5));

		assertThatThrownBy(() -> checking.open(account))
				.isInstanceOf(MailException.class).hasMessage("no secure connection: the server's certificate is not trusted");
	}

	@Test
	void aMailboxThatIsNotThereIsSaid() {
		final MailAccount archive = new MailAccount("gmail", "127.0.0.1", account.port(), MailAccount.Security.TLS,
				"alice", new MailPassword("secret"), "Archive");

		assertThatThrownBy(() -> search(archive, "", 50))
				.isInstanceOf(MailException.class).hasMessage("there is no mailbox 'Archive'");
	}

	/** D148: opened read-only, so neither the list nor fetching a mail marks it as read. */
	@Test
	void nothingIsMarkedAsRead() throws Exception {
		deliver(alice, "bob@example.com", "Invoice", "please pay", day(0));

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			final MailSummary mail = mailbox.search("", 50).mails().getFirst();
			assertThat(mailbox.fetch(mail.id(), 1_000_000)).isInstanceOf(Fetched.Mail.class);
		}

		assertThat(seen()).containsExactly(false);
	}

	private List<Boolean> seen() throws Exception {
		final Properties properties = new Properties();
		properties.put("mail.imaps.ssl.trust", "*");
		properties.put("mail.imaps.ssl.checkserveridentity", "false");
		try (Store store = Session.getInstance(properties).getStore("imaps")) {
			store.connect("127.0.0.1", account.port(), "alice", "secret");
			final Folder inbox = store.getFolder("INBOX");
			inbox.open(Folder.READ_ONLY);
			try {
				return java.util.Arrays.stream(inbox.getMessages()).map(message -> {
					try {
						return message.isSet(Flags.Flag.SEEN);
					} catch (final jakarta.mail.MessagingException e) {
						throw new IllegalStateException(e);
					}
				}).toList();
			} finally {
				inbox.close(false);
			}
		}
	}

	/** Step 110: the mail exactly as stored, with what its file's name needs. */
	@Test
	void aMailIsFetchedWholeAsStored() throws MailException {
		final byte[] source = deliver(alice, "bob@example.com", "Invoice November", "please pay", day(0));

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			final MailSummary listed = mailbox.search("", 50).mails().getFirst();
			final Fetched fetched = mailbox.fetch(listed.id(), 1_000_000);

			assertThat(fetched).isInstanceOfSatisfying(Fetched.Mail.class, mail -> {
				assertThat(mail.source()).isEqualTo(source);
				assertThat(mail.date()).isEqualTo(day(0));
				assertThat(mail.subject()).isEqualTo("Invoice November");
			});
		}
	}

	@Test
	void aMailLargerThanTheLimitIsNotFetched() throws MailException {
		final byte[] source = deliver(alice, "bob@example.com", "Scan", "x".repeat(2000), day(0));

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			final MailId id = mailbox.search("", 50).mails().getFirst().id();

			assertThat(mailbox.fetch(id, source.length - 1)).isInstanceOf(Fetched.TooLarge.class);
			assertThat(mailbox.fetch(id, source.length)).isInstanceOf(Fetched.Mail.class);
		}
	}

	/** A mail deleted meanwhile, or a mailbox made anew (another UIDVALIDITY): the id names nothing any more. */
	@Test
	void anIdThatNamesNothingIsGone() throws MailException {
		deliver(alice, "bob@example.com", "Invoice", "x", day(0));

		try (MailServers.Open mailbox = SERVERS.open(account)) {
			final MailId id = mailbox.search("", 50).mails().getFirst().id();

			assertThat(mailbox.fetch(new MailId(id.uidValidity(), id.uid() + 100), 1_000_000))
					.isInstanceOf(Fetched.Gone.class);
			assertThat(mailbox.fetch(new MailId(id.uidValidity() + 1, id.uid()), 1_000_000))
					.isInstanceOf(Fetched.Gone.class);
		}
	}

	/** D144: STARTTLS made mandatory (GreenMail offers it on its plain port too); TLS on a plain port fails. */
	@Test
	void starttlsIsUsedAndTlsNeedsATlsPort() throws Exception {
		final GreenMail offering = new GreenMail(ServerSetupTest.IMAP.dynamicPort().startTlsEnabled(true));
		final GreenMail plain = new GreenMail(ServerSetupTest.IMAP.dynamicPort());
		offering.start();
		plain.start();
		try {
			offering.setUser("alice@example.com", "alice", "secret");
			plain.setUser("alice@example.com", "alice", "secret");

			try (MailServers.Open mailbox = SERVERS.open(starttls(offering.getImap().getPort()))) {
				assertThat(mailbox.search("", 50).total()).isZero();
			}
			assertThatThrownBy(() -> SERVERS.open(account("gmail", plain.getImap().getPort(), "alice", "secret")))
					.isInstanceOf(MailException.class).hasMessage("no secure connection: the server offers no TLS on this port");
		} finally {
			offering.stop();
			plain.stop();
		}
	}

	/** D144: a server that offers no STARTTLS is refused, never used in plain text. */
	@Test
	void aServerWithoutStarttlsIsRefused() throws Exception {
		try (ServerSocket server = new ServerSocket(0)) {
			final CompletableFuture<Boolean> loginSent = new CompletableFuture<>();
			Thread.ofVirtual().start(() -> loginSent.complete(answerWithoutStarttls(server)));

			assertThatThrownBy(() -> SERVERS.open(starttls(server.getLocalPort())))
					.isInstanceOf(MailException.class).hasMessage("no secure connection: the server offers no STARTTLS");
			assertThat(loginSent.get(5, TimeUnit.SECONDS)).isFalse();
		}
	}

	/** An IMAP server that greets and tells its capabilities, without STARTTLS; @return whether a login was sent */
	private static boolean answerWithoutStarttls(final ServerSocket server) {
		try (Socket client = server.accept();
				BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
				Writer out = new OutputStreamWriter(client.getOutputStream(), StandardCharsets.US_ASCII)) {
			out.write("* OK fake IMAP server\r\n");
			out.flush();
			for (String line = in.readLine(); line != null; line = in.readLine()) {
				final String tag = line.split(" ")[0];
				if (line.contains("LOGIN") || line.contains("AUTHENTICATE")) {
					return true;
				}
				out.write(line.contains("CAPABILITY") ? "* CAPABILITY IMAP4rev1 AUTH=PLAIN\r\n" + tag + " OK done\r\n"
						: tag + " BAD unknown\r\n");
				out.flush();
			}
		} catch (final IOException e) {
			// the client closed the connection
		}
		return false;
	}

	private static MailAccount starttls(final int port) {
		return new MailAccount("work", "127.0.0.1", port, MailAccount.Security.STARTTLS, "alice",
				new MailPassword("secret"), "INBOX");
	}

	/** D144: besides the certificate, its name must be the server's (no GreenMail certificate can show this). */
	@Test
	void theServersNameIsCheckedAgainstItsCertificate() {
		final MailServers checking = new MailServers(Duration.ofSeconds(5));

		assertThat(checking.properties(account)).containsEntry("mail.imaps.ssl.checkserveridentity", "true")
				.doesNotContainKey("mail.imaps.ssl.trust");
		assertThat(checking.properties(starttls(143))).containsEntry("mail.imap.ssl.checkserveridentity", "true")
				.containsEntry("mail.imap.starttls.required", "true").doesNotContainKey("mail.imap.ssl.trust");
	}
}
