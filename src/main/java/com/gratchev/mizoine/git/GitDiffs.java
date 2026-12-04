package com.gratchev.mizoine.git;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.gratchev.mizoine.files.FileSizes;
import com.gratchev.mizoine.git.FileDiff.Hunk;
import com.gratchev.mizoine.git.FileDiff.Reason;
import com.gratchev.mizoine.git.GitDiffParser.Counts;

/**
 * f22 step 3: the diff of one changed file, read with {@link GitCommands} (D4), or why it is not shown (D5): first
 * {@code --numstat}, so a binary or very long diff is never read; then the diff itself, checked for its size and
 * for UTF-8. Git's own diff only: no external diff tools, no text conversion filters, no colours.
 */
final class GitDiffs {

	/** D5: more changed lines than this, or more bytes of diff, are not shown. */
	static final int MOST_LINES = 2000;
	static final int MOST_BYTES = 512 * 1024;

	private static final List<String> DIFF = List.of("diff", "--no-color", "--no-ext-diff", "--no-textconv");

	private final GitCommands git;
	private final Path root;

	GitDiffs(final GitCommands git, final Path root) {
		this.git = git;
		this.root = root;
	}

	FileDiff of(final DiffTarget target) {
		final List<String> arguments = arguments(target);
		final GitCommands.Result numstat = git.run(root, with(arguments, "--numstat"));
		check(target, numstat.exitCode(), numstat.errors());
		final Optional<Counts> counts = GitDiffParser.counts(numstat.output());
		if (counts.isEmpty()) {
			return target.notShown(Reason.BINARY, "Binary file: not shown" + sizes(target) + ".");
		}
		final String tooLarge = "Too large to show here: " + counts.get().added() + " lines added, " + counts.get().removed()
				+ " removed.";
		if (counts.get().changed() > MOST_LINES) {
			return target.notShown(Reason.TOO_LARGE, tooLarge);
		}
		final GitCommands.Output output = git.output(root, arguments);
		check(target, output.exitCode(), output.errors());
		if (output.bytes().length > MOST_BYTES) {
			return target.notShown(Reason.TOO_LARGE, tooLarge);
		}
		return utf8(output.bytes()).map(diff -> shown(target, diff))
				.orElseGet(() -> target.notShown(Reason.NOT_UTF8, "Not UTF-8 text: not shown."));
	}

	private static FileDiff shown(final DiffTarget target, final String diff) {
		final List<Hunk> hunks = GitDiffParser.hunks(diff);
		if (!hunks.isEmpty()) {
			return target.shown(hunks);
		}
		return target.notShown(Reason.NO_LINES, noLines(diff));
	}

	/** No hunks: the mode alone changed, an empty file, or nothing at all (a binary conflict keeps this side's file). */
	private static String noLines(final String diff) {
		if (diff.isBlank()) {
			return "No difference in the content.";
		}
		return GitDiffParser.modeOnly(diff) ? "Only the file's mode changed." : "No lines to show: the file is empty.";
	}

	/** D4: what is compared with what; the paths after "--". */
	private static List<String> arguments(final DiffTarget target) {
		final List<String> arguments = new ArrayList<>(DIFF);
		switch (target.compared()) {
			case STAGED -> {
				arguments.addAll(List.of("--cached", "-M", "--", target.path()));
				target.renamedFrom().ifPresent(arguments::add);
			}
			case NOT_STAGED -> arguments.addAll(List.of("--", target.path()));
			case NEW -> arguments.addAll(List.of("--no-index", "--", "/dev/null", target.path()));
			case CONFLICT -> arguments.addAll(List.of("HEAD", "--", target.path()));
		}
		return arguments;
	}

	/** The same diff with one more option, before the paths. */
	private static List<String> with(final List<String> arguments, final String option) {
		final List<String> more = new ArrayList<>(arguments);
		more.add(more.indexOf("--"), option);
		return more;
	}

	/**
	 * Git's diff exits with 0; without the index ({@code --no-index}) with 1 when the files differ, and also when it
	 * cannot read one (a file gone meanwhile): then with a message.
	 */
	private static void check(final DiffTarget target, final int exitCode, final String errors) {
		final boolean differs = target.compared() == FileDiff.Compared.NEW && exitCode == 1 && errors.isBlank();
		if (exitCode != 0 && !differs) {
			throw new GitException(errors.strip());
		}
	}

	private static Optional<String> utf8(final byte[] bytes) {
		try {
			return Optional.of(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString());
		} catch (final CharacterCodingException e) {
			return Optional.empty();
		}
	}

	/** " (5 B → 2 KB)", " (new, 3 B)", " (deleted, 5 B)": the sizes before and after, where there is a file. */
	private String sizes(final DiffTarget target) {
		final Optional<Long> before = switch (target.compared()) {
			case STAGED -> blob("HEAD:" + target.renamedFrom().orElse(target.path()));
			case NOT_STAGED -> blob(":" + target.path());
			case NEW -> Optional.empty();
			case CONFLICT -> blob("HEAD:" + target.path());
		};
		final Optional<Long> after = target.compared() == FileDiff.Compared.STAGED ? blob(":" + target.path())
				: file(target.path());
		if (before.isPresent() && after.isPresent()) {
			return " (" + FileSizes.words(before.get()) + " → " + FileSizes.words(after.get()) + ")";
		}
		return after.map(size -> " (new, " + FileSizes.words(size) + ")")
				.or(() -> before.map(size -> " (deleted, " + FileSizes.words(size) + ")")).orElse("");
	}

	/** The size of a file as Git keeps it ("HEAD:path" in the last commit, ":path" in the index), if there. */
	private Optional<Long> blob(final String object) {
		final GitCommands.Result result = git.run(root, List.of("cat-file", "-s", object));
		return result.exitCode() == 0 ? Optional.of(Long.parseLong(result.output().strip())) : Optional.empty();
	}

	private Optional<Long> file(final String path) {
		final Path file = root.resolve(path);
		try {
			return Files.isRegularFile(file) ? Optional.of(Files.size(file)) : Optional.empty();
		} catch (final IOException e) {
			return Optional.empty();
		}
	}
}
