package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitException;

/**
 * f29 step 3: {@code java -jar mizoine-tools.jar migrate-0.1 <folder> [--apply]}. Without {@code --apply} it reports
 * what it would do (D2). The report goes to standard output, what is wrong to standard error.
 */
public record MigrateCommand(GitCommands git, PrintStream out, PrintStream err) {

	public static final String NAME = "migrate-0.1";
	public static final String USAGE = NAME + " <folder> [--apply]";

	private static final String APPLY = "--apply";
	private static final int FAILED = 1;
	private static final int WRONG_USE = 2;
	/** For one run of Git, over a whole history. */
	private static final Duration TIMEOUT = Duration.ofMinutes(10);
	private static final int MAX_OUTPUT = 1 << 28;

	public static MigrateCommand fromSystem() {
		return new MigrateCommand(new GitCommands("git", TIMEOUT, MAX_OUTPUT, System.getenv()), System.out, System.err);
	}

	/** @return process exit code: 0 on success, 1 if something is in the way or went wrong, 2 for wrong arguments */
	public int run(final List<String> arguments) {
		final List<String> folders = arguments.stream().filter(argument -> !argument.equals(APPLY)).toList();
		if (folders.size() != 1 || folders.getFirst().startsWith("--")) {
			err.println("Usage: " + USAGE);
			return WRONG_USE;
		}
		final Path root = Path.of(folders.getFirst());
		if (!Files.isDirectory(root)) {
			err.println("Not a folder: " + root);
			err.println("Usage: " + USAGE);
			return WRONG_USE;
		}
		try {
			return migrate(root.toRealPath(), arguments.contains(APPLY));
		} catch (final IOException | UncheckedIOException | GitException | Migration.Stopped e) {
			err.println(e.getMessage());
			return FAILED;
		}
	}

	private int migrate(final Path root, final boolean apply) throws IOException, Migration.Stopped {
		final Migration migration = Migration.of(root, git);
		final MigrationPlan plan = migration.plan();
		if (plan.isEmpty()) {
			out.println("Nothing to do: no projects of Mizoine 0.1 in " + root);
			return 0;
		}
		out.println("Migration of " + root + " from Mizoine 0.1" + (apply ? "" : ": dry run, nothing is changed"));
		report(plan);
		if (!plan.conflicts().isEmpty()) {
			err.println("In the way (" + plan.conflicts().size() + "), nothing is changed until this is solved:");
			plan.conflicts().forEach(conflict -> err.println("  " + conflict));
			return FAILED;
		}
		out.println();
		if (apply) {
			migration.apply(plan);
			out.println("Done: " + plan.steps().size() + " changes. " + (migration.tree().isPresent()
					? "Nothing is committed: look at the result, then commit it." : "Look at the result."));
		} else {
			out.println("To change the files, run it again with --apply (" + (migration.tree().isPresent()
					? "on a copy or a committed repository first" : "on a copy first; cp -a keeps the files' dates") + ").");
		}
		return 0;
	}

	private void report(final MigrationPlan plan) {
		section("Texts written", plan.steps(Step.Write.class), Step.Write::path);
		section("Moved", plan.steps(Step.Move.class), move -> move.from() + System.lineSeparator() + "    -> " + move.to());
		section("Deleted", plan.steps(Step.Delete.class), delete -> delete.path() + " (" + delete.reason() + ")");
		section("To look at", plan.notes(), Function.identity());
	}

	private <T> void section(final String title, final List<T> entries, final Function<T, String> line) {
		if (!entries.isEmpty()) {
			out.println();
			out.println(title + " (" + entries.size() + "):");
			entries.forEach(entry -> out.println("  " + line.apply(entry)));
		}
	}
}
