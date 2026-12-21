package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.ServerSetupTest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;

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

	/** f25 step 1: every account is named first; a slow one holds up neither the others nor their mails. */
	@Test
	void aFastAccountTellsItsStepsWhileASlowOneIsHeldBack() throws Exception {
		deliver(home, "bob@example.com", "Holiday", "x", day(0));
		deliver(work, "boss@work.example", "Meeting", "x", day(1));
		Files.writeString(dir.resolve("alice.yaml"), "accounts:\n" + account("work", "alice-work", "other")
				+ account("home", "alice", "secret"));
		final CountDownLatch homeIsDone = new CountDownLatch(1);
		final MailServers slowWork = new MailServers(Duration.ofSeconds(5)) {
			@Override
			public Open open(final MailAccount account) throws MailException {
				if ("work".equals(account.name())) {
					try {
						assertThat(homeIsDone.await(10, TimeUnit.SECONDS)).isTrue();
					} catch (final InterruptedException e) {
						throw new IllegalStateException(e);
					}
				}
				return TestMail.SERVERS.open(account);
			}
		};
		final List<MailStep> steps = new CopyOnWriteArrayList<>();

		final MailSearch.Listed listed = new MailSearch(new MailAccounts(dir, List::of), slowWork).search("alice", "", step -> {
			steps.add(step);
			if (step.equals(new MailStep.Done("home"))) {
				homeIsDone.countDown();
			}
		});

		assertThat(steps).hasSize(9);
		assertThat(steps.getFirst()).isEqualTo(new MailStep.Started(List.of("work", "home")));
		assertThat(steps.subList(1, 3)).containsExactly(new MailStep.Opened("home", 1), new MailStep.Matched("home", 1));
		assertThat(steps.get(4)).isEqualTo(new MailStep.Done("home"));
		assertThat(steps.get(5)).isEqualTo(new MailStep.Opened("work", 1));
		assertThat(steps.getLast()).isEqualTo(new MailStep.Done("work"));
		// the list as a whole is the same
		assertThat(listed.mails()).extracting(MailSummary::subject).containsExactly("Meeting", "Holiday");
	}

	@Test
	void anAccountThatFailsTellsItsReasonAsItsLastStep() throws IOException {
		final List<MailStep> steps = new CopyOnWriteArrayList<>();

		search(account("work", "alice-work", "wrong")).search("alice", "", steps::add);

		assertThat(steps).containsExactly(new MailStep.Started(List.of("work")),
				new MailStep.Failed("work", "the login was refused"));
	}

	/** f25 step 2: nobody listens any more (the browser is gone): the search stops, and this is no failure to log. */
	@Test
	void theSearchStopsWhenNobodyListens(final CapturedOutput output) throws IOException {
		deliver(home, "bob@example.com", "Holiday", "x", day(0));
		final List<MailStep> steps = new CopyOnWriteArrayList<>();

		search(account("home", "alice", "secret")).search("alice", "", step -> {
			steps.add(step);
			if (step instanceof MailStep.Opened) {
				throw new CancellationException();
			}
		});

		assertThat(steps).containsExactly(new MailStep.Started(List.of("home")), new MailStep.Opened("home", 1));
		assertThat(output).doesNotContain("failed");
	}

	/** f25 step 1 (D4): how long each step took, to decide by the real accounts what is worth making faster. */
	@Test
	void theTimeOfEachStepIsLoggedForDebuggingWithoutTheWords(final CapturedOutput output) throws IOException {
		final Logger logger = (Logger) LoggerFactory.getLogger(MailSearch.class);
		logger.setLevel(Level.DEBUG);
		try {
			search(account("home", "alice", "secret")).search("alice", "confidential");
		} finally {
			logger.setLevel(null);
		}

		assertThat(output.getAll()).containsPattern("'home': logged in \\d+ ms, opened \\d+ ms, matched \\d+ ms, done \\d+ ms")
				.doesNotContain("confidential");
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
