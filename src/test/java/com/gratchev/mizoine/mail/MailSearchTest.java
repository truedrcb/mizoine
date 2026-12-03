package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.ServerSetupTest;

/**
 * f15 step 109 (D147): all of a user's accounts searched at once, in one list, newest first, the newest 50; an
 * account that fails says why, and the others still answer.
 */
@ExtendWith(OutputCaptureExtension.class)
class MailSearchTest {

	private static final Instant MONDAY = Instant.parse("2026-11-30T09:15:00Z");

	@RegisterExtension
	static final GreenMailExtension GREENMAIL = new GreenMailExtension(ServerSetupTest.IMAPS.dynamicPort())
			.withPerMethodLifecycle(true);

	private final Path dir;
	private GreenMailUser home;
	private GreenMailUser work;

	MailSearchTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	@BeforeEach
	void twoMailboxes() {
		home = GREENMAIL.setUser("alice@example.com", "alice", "secret");
		work = GREENMAIL.setUser("alice@work.example", "alice-work", "other");
	}

	private MailSearch search(final String accounts) throws IOException {
		Files.writeString(dir.resolve("alice.yaml"), "accounts:\n" + accounts);
		return new MailSearch(new MailAccounts(dir, List::of), TestMail.SERVERS);
	}

	private String account(final String name, final String login, final String password) {
		return "  - {name: %s, host: 127.0.0.1, port: %d, login: %s, password: %s}\n".formatted(name,
				GREENMAIL.getImaps().getPort(), login, password);
	}

	private Instant day(final int days) {
		return MONDAY.plus(Duration.ofDays(days));
	}

	@Test
	void theAccountsAreOneListNewestFirst() throws IOException {
		deliver(home, "bob@example.com", "Holiday", "x", day(0));
		deliver(work, "boss@work.example", "Meeting", "x", day(1));
		deliver(home, "carol@example.com", "Invoice", "x", day(2));

		final MailSearch.Listed listed = search(account("home", "alice", "secret") + account("work", "alice-work", "other"))
				.search("alice", "");

		assertThat(listed.mails()).extracting(MailSummary::subject).containsExactly("Invoice", "Meeting", "Holiday");
		assertThat(listed.mails()).extracting(MailSummary::account).containsExactly("home", "work", "home");
		assertThat(listed.total()).isEqualTo(3);
		assertThat(listed.failed()).isEmpty();
	}

	@Test
	void theNewestFiftyOfAll() throws IOException {
		for (int i = 0; i < 30; i++) {
			deliver(home, "bob@example.com", "home " + i, "x", day(0).plusSeconds(i * 120L));
			deliver(work, "boss@work.example", "work " + i, "x", day(0).plusSeconds(i * 120L + 60));
		}

		final MailSearch.Listed listed = search(account("home", "alice", "secret") + account("work", "alice-work", "other"))
				.search("alice", "");

		assertThat(listed.total()).isEqualTo(60);
		assertThat(listed.mails()).hasSize(50);
		assertThat(listed.mails().getFirst().subject()).isEqualTo("work 29");
		// 25 pairs, newest first: work 29, home 29, …, work 5, home 5
		assertThat(listed.mails().getLast().subject()).isEqualTo("home 5");
		assertThat(listed.mails()).extracting(MailSummary::date).isSortedAccordingTo(java.util.Comparator.reverseOrder());
	}

	@Test
	void anAccountThatFailsSaysWhyAndTheOthersAnswer() throws IOException {
		deliver(home, "bob@example.com", "Holiday", "x", day(0));

		final MailSearch.Listed listed = search(account("home", "alice", "secret") + account("work", "alice-work", "wrong"))
				.search("alice", "");

		assertThat(listed.mails()).extracting(MailSummary::subject).containsExactly("Holiday");
		assertThat(listed.failed()).containsExactly(new MailSearch.Failure("work", "the login was refused"));
	}

	@Test
	void anAccountThatFailsUnexpectedlySaysSoTooAndItsCauseIsLogged(final CapturedOutput output) throws IOException {
		deliver(home, "bob@example.com", "Holiday", "x", day(0));
		Files.writeString(dir.resolve("alice.yaml"), "accounts:\n" + account("home", "alice", "secret")
				+ account("work", "alice-work", "other"));
		// as the library may fail on a mail it cannot read
		final MailServers failing = new MailServers(Duration.ofSeconds(5)) {
			@Override
			public Open open(final MailAccount account) throws MailException {
				if ("work".equals(account.name())) {
					throw new IllegalStateException("a mail the library cannot read");
				}
				return TestMail.SERVERS.open(account);
			}
		};

		final MailSearch.Listed listed = new MailSearch(new MailAccounts(dir, List::of), failing).search("alice", "");

		assertThat(listed.mails()).extracting(MailSummary::subject).containsExactly("Holiday");
		assertThat(listed.failed()).containsExactly(new MailSearch.Failure("work", "the server answered with an error"));
		assertThat(output).contains("work").contains("IllegalStateException: a mail the library cannot read");
	}

	@Test
	void wordsAreSearchedInEveryAccount() throws IOException {
		deliver(home, "bob@example.com", "Invoice for the flat", "x", day(0));
		deliver(work, "boss@work.example", "Invoice approved", "x", day(1));
		deliver(work, "boss@work.example", "Meeting", "x", day(2));

		final MailSearch.Listed listed = search(account("home", "alice", "secret") + account("work", "alice-work", "other"))
				.search("alice", "invoice");

		assertThat(listed.mails()).extracting(MailSummary::subject).containsExactly("Invoice approved", "Invoice for the flat");
		assertThat(listed.total()).isEqualTo(2);
	}

	@Test
	void aUserWithoutAccountsHasAnEmptyList() throws IOException {
		final MailSearch.Listed listed = search("").search("bob", "");

		assertThat(listed.mails()).isEmpty();
		assertThat(listed.failed()).isEmpty();
	}
}
