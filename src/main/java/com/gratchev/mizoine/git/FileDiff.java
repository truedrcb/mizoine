package com.gratchev.mizoine.git;

import java.util.List;
import java.util.Optional;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * f22 step 3: what changed in one file, as {@code git diff} shows it: its hunks of lines, or why they are not shown
 * (D5). Never both: a diff that is not shown has no hunks.
 *
 * @param renamedFrom the old path of a file renamed in the index
 * @param notShown why there are no lines to show; empty when shown
 */
@Schema(description = "What changed in one file: its lines removed and added, or why they are not shown")
public record FileDiff(
		@Schema(description = "From the repository root, with '/'") String path,
		@Schema(description = "The old path of a renamed file; null otherwise", nullable = true) Optional<String> renamedFrom,
		@Schema(description = "What is compared") Compared compared,
		@Schema(description = "The changed parts, each with a few lines around; empty when not shown") List<Hunk> hunks,
		@Schema(description = "Why the lines are not shown; null when they are", nullable = true)
		Optional<NotShown> notShown) {

	public FileDiff {
		hunks = List.copyOf(hunks);
		if (notShown.isPresent() && !hunks.isEmpty()) {
			throw new IllegalArgumentException("A diff not shown has no hunks");
		}
	}

	/** What is compared with what (D4). */
	public enum Compared {
		/** The index with the last commit: what the next commit takes. */
		STAGED("Staged: what the next commit takes, against the last commit."),
		/** The working tree with the index: changes not staged yet. */
		NOT_STAGED("Not staged yet: the file as it is now, against its staged state."),
		/** A file Git does not track yet: all its lines added. */
		NEW("New file: not in Git yet, all its lines added."),
		/** A file in conflict: the working tree, with Git's conflict markers, against the last commit. */
		CONFLICT("Conflict: the file with Git's conflict markers, against the last commit; to be resolved on the server.");

		private final String words;

		Compared(final String words) {
			this.words = words;
		}

		/** What the diff page says it shows. */
		public String words() {
			return words;
		}
	}

	/** D5: why a diff is not shown. */
	public enum Reason {
		BINARY, TOO_LARGE, NOT_UTF8, NO_LINES
	}

	@Schema(description = "Why the lines of a diff are not shown")
	public record NotShown(
			@Schema(description = "binary, too large, not UTF-8, or no lines (only the mode changed, an empty file, or no difference)")
			Reason reason,
			@Schema(description = "The same in words, e.g. 'Binary file: not shown (12 KB → 15 KB).'") String message) {
	}

	/** @param header Git's hunk line, e.g. "@@ -1,3 +1,4 @@ # Plan" */
	@Schema(description = "One changed part of the file")
	public record Hunk(
			@Schema(description = "Git's line for it, e.g. '@@ -1,3 +1,4 @@ # Plan'") String header,
			@Schema(description = "Its lines in order") List<Line> lines) {

		public Hunk {
			lines = List.copyOf(lines);
		}
	}

	public enum LineKind {
		CONTEXT, ADDED, REMOVED, NOTE
	}

	/**
	 * One line of a hunk.
	 *
	 * @param oldNumber its number before, or {@code null} for an added line or a note
	 * @param newNumber its number after, or {@code null} for a removed line or a note
	 */
	@Schema(description = "One line of a changed part")
	public record Line(
			@Schema(description = "context (unchanged), added, removed, or a note of Git's such as 'No newline at end of file'")
			LineKind kind,
			@Schema(description = "Its number before; null for an added line or a note", nullable = true) Integer oldNumber,
			@Schema(description = "Its number after; null for a removed line or a note", nullable = true) Integer newNumber,
			@Schema(description = "The text, without the line break") String text) {

		static Line context(final int oldNumber, final int newNumber, final String text) {
			return new Line(LineKind.CONTEXT, oldNumber, newNumber, text);
		}

		static Line added(final int newNumber, final String text) {
			return new Line(LineKind.ADDED, null, newNumber, text);
		}

		static Line removed(final int oldNumber, final String text) {
			return new Line(LineKind.REMOVED, oldNumber, null, text);
		}

		static Line note(final String text) {
			return new Line(LineKind.NOTE, null, null, text);
		}
	}
}
