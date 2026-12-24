package com.gratchev.mizoine.tools.migrate;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitException;

/**
 * f29 (D7): the old repository as a Git working tree, or a folder in one: when its files came, and moves that Git
 * records. Never commits.
 *
 * @param tracked the files Git knows; only those it can move
 * @param added the day each file was first committed at its path, in its author's time
 */
record WorkingTree(Path root, GitCommands git, Set<String> tracked, Map<String, LocalDate> added) {

	/** Before each commit's date in the log: no path begins with it. */
	private static final String COMMIT = "\u0001";

	/**
	 * @return empty if the folder is in no working tree
	 * @throws GitException if it is in one that Git cannot read: moved without Git, its history would be lost
	 */
	static Optional<WorkingTree> of(final Path root, final GitCommands git) {
		if (!isInRepository(root)) {
			return Optional.empty();
		}
		return Optional.of(new WorkingTree(root, git, Set.of(run(root, git, "ls-files", "-z").split("\0")), added(root, git)));
	}

	private static boolean isInRepository(final Path root) {
		for (Path folder = root.toAbsolutePath().normalize(); folder != null; folder = folder.getParent()) {
			if (Files.exists(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
				return true;
			}
		}
		return false;
	}

	/** One run of Git for all files. The newest commit comes first, so a file's oldest date stays. */
	private static Map<String, LocalDate> added(final Path root, final GitCommands git) {
		final Map<String, LocalDate> added = new HashMap<>();
		if (git.run(root, List.of("rev-parse", "--verify", "-q", "HEAD")).exitCode() != 0) {
			// no commit yet
			return added;
		}
		LocalDate day = null;
		for (final String part : run(root, git, "log", "--no-renames", "--diff-filter=A", "--name-only", "--relative", "-z",
				"--format=%x01%aI").split("\0")) {
			final String text = part.startsWith("\n") ? part.substring(1) : part;
			if (text.startsWith(COMMIT)) {
				day = OffsetDateTime.parse(text.substring(1).strip()).toLocalDate();
			} else {
				added.put(text, day);
			}
		}
		return added;
	}

	void move(final String from, final String to) {
		run(root, git, "mv", "--", from, to);
	}

	private static String run(final Path root, final GitCommands git, final String... arguments) {
		final GitCommands.Result result = git.run(root, List.of(arguments));
		if (result.exitCode() != 0) {
			throw new GitException(result.errors().strip());
		}
		return result.output();
	}
}
