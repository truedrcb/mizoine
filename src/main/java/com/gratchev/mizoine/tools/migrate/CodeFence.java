package com.gratchev.mizoine.tools.migrate;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** f29: follows a Markdown text line by line and knows which lines are fenced code: nothing in them is Markdown. */
final class CodeFence {

	private static final Pattern FENCE = Pattern.compile("\\s*(?<fence>`{3,}|~{3,})(?<rest>.*)");

	/** The fence that opened the code; empty outside code. */
	private String open = "";

	/** Whether this line, the next of the text, is code or a fence. */
	boolean isCode(final String line) {
		final Matcher matcher = FENCE.matcher(line.stripTrailing());
		if (!matcher.matches()) {
			return !open.isEmpty();
		}
		final String fence = matcher.group("fence");
		if (open.isEmpty()) {
			open = fence;
		} else if (fence.startsWith(open) && matcher.group("rest").isEmpty()) {
			open = "";
		}
		return true;
	}
}
