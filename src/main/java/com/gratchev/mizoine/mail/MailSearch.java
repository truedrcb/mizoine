package com.gratchev.mizoine.mail;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * f15 step 109 (D147): all of a user's mail accounts searched at once, one list of the newest 50 matches, newest first.
 * An account that fails says why; the others still answer.
 */
public class MailSearch {

	private static final Logger LOG = LoggerFactory.getLogger(MailSearch.class);

	/** D147: the newest this many matches, over all accounts. */
	static final int LIMIT = 50;

	/** One account's answer: what it found, or why not. */
	private sealed interface Answer {
	}

	private record Searched(MailServers.Found found) implements Answer {
	}

	/** An account that could not be searched, and why in words. */
	public record Failure(String account, String reason) implements Answer {
	}

	/**
	 * @param mails the newest matches of all accounts, newest first
	 * @param total how many matched in all, also beyond {@link #LIMIT}
	 */
	public record Listed(List<MailSummary> mails, int total, List<Failure> failed) {
	}

	private final MailAccounts accounts;
	private final MailServers servers;

	public MailSearch(final MailAccounts accounts, final MailServers servers) {
		this.accounts = accounts;
		this.servers = servers;
	}

	/** D145: the mails holding every word; without words the newest. */
	public Listed search(final String user, final String words) {
		return search(user, words, step -> {
		});
	}

	/**
	 * f25 step 1: the same, each step told when it is done.
	 *
	 * @param steps called from several threads at once; ends the search by a {@link CancellationException}
	 */
	public Listed search(final String user, final String words, final Consumer<MailStep> steps) {
		final List<MailAccount> mine = accounts.of(user);
		steps.accept(new MailStep.Started(mine.stream().map(MailAccount::name).toList()));
		final List<Future<Answer>> asked;
		try (ExecutorService each = Executors.newVirtualThreadPerTaskExecutor()) {
			asked = mine.stream().map(account -> each.submit(() -> answer(account, words, steps))).toList();
		}
		// closing waits for every account; each answers within the mail timeout, and never with an exception
		return merged(asked.stream().map(Future::resultNow).toList());
	}

	private Answer answer(final MailAccount account, final String words, final Consumer<MailStep> steps) {
		try {
			final Answer answer = asked(account, words, steps);
			steps.accept(answer instanceof Failure(String name, String reason) ? new MailStep.Failed(name, reason)
					: new MailStep.Done(account.name()));
			return answer;
		} catch (final CancellationException e) {
			return new Failure(account.name(), "the search was stopped");
		}
	}

	private Answer asked(final MailAccount account, final String words, final Consumer<MailStep> steps) {
		final StepTimes times = new StepTimes(account.name());
		try (MailServers.Open mailbox = servers.open(account)) {
			times.took("logged in");
			final MailServers.Found found = mailbox.search(words, LIMIT, step -> {
				times.took(step.getClass().getSimpleName().toLowerCase(Locale.ROOT));
				steps.accept(step);
			});
			times.took("done");
			return new Searched(found);
		} catch (final MailException e) {
			return new Failure(account.name(), e.getMessage());
		} catch (final CancellationException e) {
			throw e;
		} catch (final RuntimeException e) {
			// the mail library failing (on a mail it cannot read, say): the cause for the log, the account says so
			LOG.warn("Searching the mail account '{}' failed", account.name(), e);
			return new Failure(account.name(), "the server answered with an error");
		} finally {
			LOG.debug("{}", times);
		}
	}

	/** f25 step 1 (D4): how long each step of one account took, for the log; never the words or a mail. */
	private static final class StepTimes {

		private final StringBuilder said;
		private long last = System.nanoTime();

		StepTimes(final String account) {
			said = new StringBuilder("Mail account '" + account + "':");
		}

		void took(final String step) {
			final long now = System.nanoTime();
			said.append(' ').append(step).append(' ').append((now - last) / 1_000_000).append(" ms,");
			last = now;
		}

		@Override
		public String toString() {
			return said.toString();
		}
	}

	private static Listed merged(final List<Answer> answers) {
		final List<MailServers.Found> found = answers.stream().filter(Searched.class::isInstance).map(Searched.class::cast)
				.map(Searched::found).toList();
		final List<MailSummary> newest = MailServers.newestFirst(found.stream().flatMap(each -> each.mails().stream()).toList())
				.stream().limit(LIMIT).toList();
		final List<Failure> failed = answers.stream().filter(Failure.class::isInstance).map(Failure.class::cast).toList();
		return new Listed(newest, found.stream().mapToInt(MailServers.Found::total).sum(), failed);
	}
}
