package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.stream.Stream;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitException;

/**
 * f29: the migration of one repository of the old Mizoine: its plan, and the plan carried out (step 2). Overwrites
 * nothing, commits nothing. Cut off, it goes on with a new plan.
 *
 * @param tree the Git working tree the folder is in, if it is in one (D7)
 */
record Migration(Path root, Optional<WorkingTree> tree) {

	/** The first error; what was done before it stays done. */
	static final class Stopped extends Exception {

		private static final long serialVersionUID = 1;

		private Stopped(final int done, final MigrationPlan plan, final Exception cause) {
			super("Stopped after " + done + " of " + plan.steps().size() + " changes, at " + name(plan.steps().get(done)) + ": "
					+ cause.getMessage(), cause);
		}

		private static String name(final Step step) {
			return switch (step) {
				case Step.Write write -> "writing " + write.path();
				case Step.Move move -> "moving " + move.from() + " to " + move.to();
				case Step.Delete delete -> "deleting " + delete.path();
			};
		}
	}

	/** @throws GitException if the folder is in a Git repository that Git cannot read */
	static Migration of(final Path root, final GitCommands git) {
		return new Migration(root, WorkingTree.of(root, git));
	}

	MigrationPlan plan() throws IOException {
		return MigrationPlanner.plan(root, this::day);
	}

	/** D5: the day of the file's first commit, else its own date. */
	private LocalDate day(final String path) {
		return tree.map(known -> known.added().get(path)).orElseGet(() -> {
			try {
				return LocalDate.ofInstant(Files.getLastModifiedTime(root.resolve(path)).toInstant(), ZoneId.systemDefault());
			} catch (final IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	/** @throws IllegalArgumentException for a plan with conflicts: nothing is changed */
	void apply(final MigrationPlan plan) throws Stopped {
		if (!plan.conflicts().isEmpty()) {
			throw new IllegalArgumentException("The plan has conflicts.");
		}
		int done = 0;
		for (final Step step : plan.steps()) {
			try {
				change(step);
			} catch (final IOException | GitException e) {
				throw new Stopped(done, plan, e);
			}
			done++;
		}
	}

	private void change(final Step step) throws IOException {
		switch (step) {
			case Step.Write write -> write(root.resolve(write.path()), write.text());
			case Step.Move move -> move(move.from(), move.to());
			case Step.Delete delete -> delete(root.resolve(delete.path()));
		}
	}

	/**
	 * Whole or not at all: a text cut off in the middle would be taken for the old one by the next run. A file there
	 * keeps its date, by which the next run may name it ({@link #day}).
	 */
	private static void write(final Path file, final String text) throws IOException {
		Files.createDirectories(file.getParent());
		final Path temporary = Files.createTempFile(file.getParent(), ".migrate-", ".tmp");
		try {
			Files.writeString(temporary, text);
			if (Files.exists(file)) {
				Files.setLastModifiedTime(temporary, Files.getLastModifiedTime(file));
			}
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	private void move(final String from, final String to) throws IOException {
		final Path target = root.resolve(to);
		if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
			throw new IOException("already there: " + to);
		}
		Files.createDirectories(target.getParent());
		if (tree.isPresent() && tree.get().tracked().contains(from)) {
			tree.get().move(from, to);
		} else {
			Files.move(root.resolve(from), target);
		}
		removeEmptied(root.resolve(from));
	}

	/** A file, or a folder with what is in it; links are deleted, not followed. */
	private void delete(final Path path) throws IOException {
		Files.walkFileTree(path, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(final Path file, final BasicFileAttributes attributes) throws IOException {
				Files.delete(file);
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult postVisitDirectory(final Path folder, final IOException error) throws IOException {
				Files.delete(folder);
				return FileVisitResult.CONTINUE;
			}
		});
		removeEmptied(path);
	}

	/** D6: the old folders go with their last file (Git removes some itself). */
	private void removeEmptied(final Path path) throws IOException {
		for (Path folder = path.getParent(); !folder.equals(root); folder = folder.getParent()) {
			if (Files.exists(folder)) {
				try (Stream<Path> files = Files.list(folder)) {
					if (files.findAny().isPresent()) {
						return;
					}
				}
				Files.delete(folder);
			}
		}
	}
}
