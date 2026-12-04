package com.gratchev.mizoine.git;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * f22 step 1: reads {@code git log -z --format=}{@link #FORMAT}: per commit five fields, each ended by NUL (the
 * last one by {@code -z}'s separator), so any subject or name stays intact. Pure, no Git needed.
 */
final class GitLogParser {

	/** Hash, short hash, author, author date (ISO 8601), subject. */
	static final String FORMAT = "%H%x00%h%x00%an%x00%aI%x00%s";

	private static final int FIELDS = 5;

	private GitLogParser() {
	}

	/** @param notPushed the hashes the upstream does not have (D2) */
	static List<Commit> parse(final String output, final Set<String> notPushed) {
		final String trimmed = output.endsWith("\0") ? output.substring(0, output.length() - 1) : output;
		if (trimmed.isEmpty()) {
			return List.of();
		}
		final String[] fields = trimmed.split("\0", -1);
		if (fields.length % FIELDS != 0) {
			throw new GitException("Unexpected output of git log: " + fields.length + " fields");
		}
		final List<Commit> commits = new ArrayList<>();
		for (int start = 0; start < fields.length; start += FIELDS) {
			final String[] commit = Arrays.copyOfRange(fields, start, start + FIELDS);
			commits.add(new Commit(commit[0], commit[1], commit[2], OffsetDateTime.parse(commit[3]).toInstant(), commit[4],
					notPushed.contains(commit[0])));
		}
		return List.copyOf(commits);
	}
}
