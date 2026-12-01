package com.gratchev.mizoine.repositories;

import java.util.ArrayList;
import java.util.List;

/**
 * Steps 84–85 (D110): what a preview shows of a Markdown file: its first five lines with text (the empty lines between
 * them kept), and whether there is more. A pure function on the start of the file ({@link TextFile#start}).
 */
final class Preview {

	/** BACKLOG §4: 3–5 lines; D110: five. */
	static final int LINES = 5;

	/**
	 * @param title for a subfolder: the text of its README's leading heading; else null
	 * @param markdown the lines to render
	 * @param more whether the file has more than these lines
	 */
	record Lines(String title, String markdown, boolean more) {
	}

	private Preview() {
	}

	/** Step 84: a Markdown file's preview; its title is its name, so a heading is one of its lines. */
	static Lines lines(final String text, final boolean cut) {
		return take(null, text.lines().toList(), cut);
	}

	/** Step 85: a subfolder's preview: a leading heading of its README is the title, the lines follow it. */
	static Lines titled(final String text, final boolean cut) {
		final List<String> lines = text.lines().toList();
		final int first = (int) lines.stream().takeWhile(String::isBlank).count();
		if (first < lines.size()) {
			final var heading = MarkdownRenderer.heading(lines.get(first));
			if (heading.isPresent()) {
				return take(heading.get().isEmpty() ? null : heading.get(), lines.subList(first + 1, lines.size()), cut);
			}
		}
		return take(null, lines, cut);
	}

	private static Lines take(final String title, final List<String> lines, final boolean cut) {
		final List<String> taken = new ArrayList<>();
		int withText = 0;
		int next = 0;
		while (next < lines.size() && withText < LINES) {
			final String line = lines.get(next++);
			if (!line.isBlank() || withText > 0) {
				taken.add(line);
			}
			withText += line.isBlank() ? 0 : 1;
		}
		final boolean more = cut || lines.subList(next, lines.size()).stream().anyMatch(line -> !line.isBlank());
		return new Lines(title, String.join("\n", taken).stripTrailing(), more);
	}
}
