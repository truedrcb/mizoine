package com.gratchev.mizoine.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.repositories.RepositoryFiles.Visible;

/** The number at the Git link is an extra: a Git that fails or hangs leaves it out, soon. */
class RepositoryBadgesTest {

	private static final Frame.GitLink WITHOUT_NUMBER = new Frame.GitLink("/notes/.git/", null);

	private final Path dir;

	RepositoryBadgesTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	private Optional<Frame.GitLink> link(final String git) {
		return new RepositoryBadges(new GitCommands(git, Duration.ofSeconds(60), 1024, Map.of()), null)
				.git(new Visible("notes", Optional.of(dir)));
	}

	@Test
	void aGitThatIsNotInstalledGivesNoNumber() {
		assertThat(link("no-such-git-program")).contains(WITHOUT_NUMBER);
	}

	@Test
	void aGitThatHangsIsNotWaitedFor() throws IOException {
		final Path git = GitFailsTest.hangingGit(Files.createDirectories(dir.resolve("bin")).resolve("git"));
		final long start = System.nanoTime();

		assertThat(link(git.toString())).contains(WITHOUT_NUMBER);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
	}

	@Test
	void noLinkWithoutGitAccess() {
		assertThat(new RepositoryBadges(new GitCommands("git", Duration.ofSeconds(5), 1024, Map.of()), null)
				.git(new Visible("notes", Optional.empty()))).isEmpty();
	}
}
