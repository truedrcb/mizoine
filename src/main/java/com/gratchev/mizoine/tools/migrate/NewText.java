package com.gratchev.mizoine.tools.migrate;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * f29 (D4, D5): the Markdown text of a migrated description, comment or note, from the old text and its
 * {@code meta.json}. Applied to its own result it changes nothing, so that a migration cut off can go on.
 */
final class NewText {

	private static final Pattern HEADING = Pattern.compile(" {0,3}#{1,6}[ \\t]+(?<text>\\S.*?)(?:[ \\t]+#+)?[ \\t]*");
	private static final Pattern UNDERLINE = Pattern.compile(" {0,3}=+[ \\t]*");
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");

	private NewText() {
	}

	/** D4: a project's or issue's text; its title is the heading of a text without one (and in {@code meta.yaml}). */
	static String description(final String text, final OldMeta meta) {
		return headed(text, meta.title());
	}

	/** D5: author and time as the first line; what else {@code meta.json} knew as a list at the end. */
	static String comment(final String text, final OldMeta meta) {
		final String signature = signature(meta);
		final String body = !signature.isEmpty() && text.startsWith(signature)
				? text.substring(signature.length()).stripLeading() : text;
		final String signed = withRest(body, meta.title(), meta.rest());
		return signature.isEmpty() ? signed : signature + (signed.isEmpty() ? "\n" : "\n\n" + signed);
	}

	/** D5: the note beside an attachment; empty for none. A title that only repeats the file's name is no title. */
	static String note(final String text, final OldMeta meta) {
		return withRest(text, meta.isNamedAsItsFile() ? Optional.empty() : meta.title(), meta.rest());
	}

	/** The first heading of a text. */
	static Optional<String> heading(final String text) {
		return headings(text).stream().findFirst();
	}

	private static String signature(final OldMeta meta) {
		final List<String> parts = new ArrayList<>();
		meta.creator().map(creator -> creator.replace("*", "\\*")).ifPresent(parts::add);
		meta.created().map(TIME::format).ifPresent(parts::add);
		return parts.isEmpty() ? "" : "*" + String.join(", ", parts) + "*";
	}

	private static String headed(final String text, final Optional<String> title) {
		if (title.isEmpty() || !headings(text).isEmpty()) {
			return text;
		}
		return "# " + title.get() + (text.isBlank() ? "\n" : "\n\n" + text);
	}

	private static String withRest(final String text, final Optional<String> title, final Map<String, Object> rest) {
		final String headed = headed(text, title);
		final Map<String, Object> left = new LinkedHashMap<>();
		title.filter(name -> !headings(headed).contains(name)).ifPresent(name -> left.put("title", name));
		left.putAll(rest);
		if (left.isEmpty()) {
			return headed;
		}
		final String list = left.entrySet().stream().map(entry -> "- " + entry.getKey() + ": " + entry.getValue() + "\n")
				.collect(Collectors.joining("", "---\n\n", ""));
		if (headed.endsWith(list)) {
			return headed;
		}
		return headed.isBlank() ? list : headed.stripTrailing() + "\n\n" + list;
	}

	/** The texts of the headings outside code; an underlined one ({@code ===}) by the line above. */
	private static List<String> headings(final String text) {
		final List<String> headings = new ArrayList<>();
		final CodeFence fence = new CodeFence();
		String above = "";
		for (final String line : text.lines().toList()) {
			if (fence.isCode(line)) {
				above = "";
				continue;
			}
			final Matcher heading = HEADING.matcher(line);
			if (heading.matches()) {
				headings.add(heading.group("text"));
			} else if (!above.isBlank() && UNDERLINE.matcher(line).matches()) {
				headings.add(above.strip());
			}
			above = line;
		}
		return headings;
	}
}
