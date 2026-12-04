package com.gratchev.mizoine.git;

import java.util.List;
import java.util.Optional;

import com.gratchev.mizoine.git.FileDiff.Compared;
import com.gratchev.mizoine.git.GitStatus.Change;
import com.gratchev.mizoine.git.GitStatus.Kind;

/**
 * f22 step 3 (D4): a file whose diff may be shown: only one in the current status, on the side asked for. Anything
 * else has no diff, so the diff never reads a file that has not changed.
 *
 * @param renamedFrom the old path, for a file renamed in the index
 */
record DiffTarget(String path, Optional<String> renamedFrom, Compared compared) {

	/** @param staged the staged side (index against the last commit); else not staged, new or in conflict */
	static Optional<DiffTarget> of(final GitStatus status, final String path, final boolean staged) {
		if (staged) {
			return find(status.staged(), path).map(change -> new DiffTarget(path,
					change.staged() == Kind.RENAMED ? change.renamedFrom() : Optional.empty(), Compared.STAGED));
		}
		final Optional<DiffTarget> conflict = find(status.conflicts(), path)
				.map(change -> new DiffTarget(path, Optional.empty(), Compared.CONFLICT));
		return conflict.or(() -> find(status.unstaged(), path).map(change -> new DiffTarget(path, Optional.empty(),
				change.unstaged() == Kind.UNTRACKED ? Compared.NEW : Compared.NOT_STAGED)));
	}

	private static Optional<Change> find(final List<Change> changes, final String path) {
		return changes.stream().filter(change -> change.path().equals(path)).findFirst();
	}

	FileDiff notShown(final FileDiff.Reason reason, final String message) {
		return new FileDiff(path, renamedFrom, compared, List.of(), Optional.of(new FileDiff.NotShown(reason, message)));
	}

	FileDiff shown(final List<FileDiff.Hunk> hunks) {
		return new FileDiff(path, renamedFrom, compared, hunks, Optional.empty());
	}
}
