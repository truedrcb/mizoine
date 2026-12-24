package com.gratchev.mizoine.tools.migrate;

/** f29: one change of a migration. Paths are of the repository, with {@code /} between names. */
sealed interface Step {

	/** A new text for a file, there already or not; what it held is in the text. */
	record Write(String path, String text) implements Step {
	}

	/** @param to a path nothing is at */
	record Move(String from, String to) implements Step {
	}

	/** @param path a file, or a folder with all that is in it */
	record Delete(String path, String reason) implements Step {
	}
}
