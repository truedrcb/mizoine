package com.gratchev.mizoine.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** f22 step 1: the recent commits, read from {@code git log -z} output (recorded here, no Git needed). */
class GitLogParserTest {

	private static final String A = "a".repeat(40);
	private static final String B = "b".repeat(40);

	private static String record(final String hash, final String author, final String date, final String subject) {
		return String.join("\0", hash, hash.substring(0, 7), author, date, subject);
	}

	@Test
	void eachCommitWithItsHashAuthorDateAndSubject() {
		final String output = record(A, "Artem Ü", "2026-12-04T18:30:00+01:00", "Notes: «ä» & <b>")
				+ "\0" + record(B, "Test", "2026-12-03T07:00:00Z", "first");

		assertThat(GitLogParser.parse(output, Set.of())).containsExactly(
				new Commit(A, "aaaaaaa", "Artem Ü", Instant.parse("2026-12-04T17:30:00Z"), "Notes: «ä» & <b>", false),
				new Commit(B, "bbbbbbb", "Test", Instant.parse("2026-12-03T07:00:00Z"), "first", false));
	}

	@Test
	void commitsTheUpstreamDoesNotHaveAreMarked() {
		final String output = record(A, "x", "2026-12-04T18:30:00Z", "new") + "\0" + record(B, "x", "2026-12-03T07:00:00Z", "old");

		assertThat(GitLogParser.parse(output, Set.of(A))).extracting(Commit::notPushed).containsExactly(true, false);
	}

	@Test
	void aTrailingSeparatorAndAnEmptySubjectAreFine() {
		assertThat(GitLogParser.parse(record(A, "x", "2026-12-04T18:30:00Z", "") + "\0", Set.of()))
				.extracting(Commit::subject).containsExactly("");
	}

	@Test
	void noOutputIsNoCommit() {
		assertThat(GitLogParser.parse("", Set.of())).isEmpty();
	}

	@Test
	void outputOfAnotherFormIsAnError() {
		assertThatThrownBy(() -> GitLogParser.parse(A + "\0aaaaaaa\0x", Set.of())).isInstanceOf(GitException.class);
	}
}
