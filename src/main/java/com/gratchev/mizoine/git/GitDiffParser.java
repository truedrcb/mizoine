package com.gratchev.mizoine.git;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.gratchev.mizoine.git.FileDiff.Hunk;
import com.gratchev.mizoine.git.FileDiff.Line;

/**
 * f22 step 3: reads the {@code git diff} of one file (unified, as Git writes it) and its {@code --numstat}. Pure,
 * no Git needed. Inside a hunk every line starts with its kind (' ', '+', '-', '\'), so a line of text never passes
 * for a header.
 */
final class GitDiffParser {

	private static final Pattern HUNK = Pattern.compile("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@.*$");

	private GitDiffParser() {
	}

	/** The lines added and removed; for a binary file, as Git says it ("-"), none. */
	record Counts(int added, int removed) {

		int changed() {
			return added + removed;
		}
	}

	/** @param numstat {@code git diff --numstat} of one file; nothing for no change */
	static Optional<Counts> counts(final String numstat) {
		if (numstat.isBlank()) {
			return Optional.of(new Counts(0, 0));
		}
		final String[] fields = numstat.split("\t", 3);
		return "-".equals(fields[0]) ? Optional.empty()
				: Optional.of(new Counts(Integer.parseInt(fields[0]), Integer.parseInt(fields[1])));
	}

	/** @return the hunks in order; none where only the mode changed, or for an empty file */
	static List<Hunk> hunks(final String diff) {
		final List<Hunk> hunks = new ArrayList<>();
		Reading reading = null;
		for (final String line : lines(diff)) {
			if (line.startsWith("@@")) {
				if (reading != null) {
					hunks.add(reading.hunk());
				}
				reading = Reading.of(line);
			} else if (reading != null) {
				reading.add(line);
			}
		}
		if (reading != null) {
			hunks.add(reading.hunk());
		}
		return List.copyOf(hunks);
	}

	/** Before the first hunk Git says "old mode": the mode changed (with no hunks: only the mode). */
	static boolean modeOnly(final String diff) {
		return lines(diff).stream().takeWhile(line -> !line.startsWith("@@")).anyMatch(line -> line.startsWith("old mode "));
	}

	/** Git's lines, without the empty one after the last line break. */
	private static List<String> lines(final String diff) {
		final List<String> lines = List.of(diff.split("\n", -1));
		return diff.endsWith("\n") ? lines.subList(0, lines.size() - 1) : lines;
	}

	/** One hunk while its lines are read: the next number before and after. */
	private static final class Reading {
		private final String header;
		private final List<Line> lines = new ArrayList<>();
		private int oldNumber;
		private int newNumber;

		private Reading(final String header, final int oldNumber, final int newNumber) {
			this.header = header;
			this.oldNumber = oldNumber;
			this.newNumber = newNumber;
		}

		static Reading of(final String header) {
			final Matcher matcher = HUNK.matcher(header);
			if (!matcher.matches()) {
				throw new GitException("Unexpected hunk in git diff: " + header);
			}
			return new Reading(header, Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
		}

		void add(final String line) {
			final String text = line.isEmpty() ? "" : line.substring(1);
			switch (line.isEmpty() ? ' ' : line.charAt(0)) {
				case '+' -> lines.add(Line.added(newNumber++, text));
				case '-' -> lines.add(Line.removed(oldNumber++, text));
				case '\\' -> lines.add(Line.note(text.strip()));
				case ' ' -> lines.add(Line.context(oldNumber++, newNumber++, text));
				default -> throw new GitException("Unexpected line in git diff: " + line);
			}
		}

		Hunk hunk() {
			return new Hunk(header, lines);
		}
	}
}
