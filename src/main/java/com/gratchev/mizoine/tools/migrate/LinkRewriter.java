package com.gratchev.mizoine.tools.migrate;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * f29 (D8): rewrites the links and pictures of a Markdown text that lead to the old places, also to the old pages'
 * addresses, as relative links to the new ones. Links to elsewhere stay; code stays; what looks like a link of this
 * repository and leads nowhere stays too, and is named.
 */
record LinkRewriter(OldPlaces places) {

	/** @param unresolved the links left as they are because they lead nowhere, as written */
	record Rewritten(String text, List<String> unresolved) {
	}

	private static final String TARGET = "<[^<>]*>|[^\\s()<>]*(?:\\([^\\s()]*\\)[^\\s()]*)*";
	private static final String TITLE = "(?:\\s+(?:\"[^\"]*\"|'[^']*'))?\\s*";
	/** In this order: a code span; a definition; a link or picture in its forms; the end of a link around a picture; HTML. */
	private static final Pattern LINK = Pattern.compile("(?<ticks>`+).*?(?<!`)\\k<ticks>(?!`)"
			+ "|^ {0,3}\\[(?<label>[^\\[\\]]+)]:\\s*(?<defined>\\S+)"
			+ "|(?<bang>!?)\\[(?<text>[^\\[\\]]*)](?:\\((?<target>" + TARGET + ")(?<title>" + TITLE + ")\\)|\\[(?<id>[^\\[\\]]*)])?"
			+ "|]\\((?<around>" + TARGET + ")" + TITLE + "\\)"
			+ "|\\b(?:href|src)=\"(?<html>[^\"]*)\"");
	private static final Pattern DEFINITION = Pattern.compile(" {0,3}\\[([^\\[\\]]+)]:.*");
	/** A scheme, another server, or a place in the same text. */
	private static final Pattern ELSEWHERE = Pattern.compile("(?:[a-zA-Z][a-zA-Z0-9+.-]*:|//|#).*|");
	private static final Pattern PICTURE = Pattern.compile("(?i).*\\.(?:avif|bmp|gif|jpe?g|png|svg|webp)");

	Rewritten rewrite(final String text, final String oldPath, final String newPath) {
		final Work work = new Work(oldPath, newPath, definitions(text));
		final StringBuilder result = new StringBuilder();
		final CodeFence fence = new CodeFence();
		// the line ends stay as they are
		for (final String line : text.split("(?<=\n)")) {
			result.append(fence.isCode(line) ? line : LINK.matcher(line)
					.replaceAll(link -> Matcher.quoteReplacement(work.link(link))));
		}
		return new Rewritten(result.toString(), work.unresolved);
	}

	private static Set<String> definitions(final String text) {
		final Set<String> labels = new HashSet<>();
		text.lines().map(DEFINITION::matcher).filter(Matcher::matches).forEach(line -> labels.add(folded(line.group(1))));
		return labels;
	}

	private static String folded(final String label) {
		return label.strip().toLowerCase(Locale.ROOT);
	}

	/** One text being rewritten. */
	private final class Work {

		private final String oldPath;
		private final String newPath;
		private final Set<String> defined;
		private final List<String> unresolved = new ArrayList<>();

		private Work(final String oldPath, final String newPath, final Set<String> defined) {
			this.oldPath = oldPath;
			this.newPath = newPath;
			this.defined = defined;
		}

		/** What stands in place of one match of {@link #LINK}. */
		private String link(final MatchResult link) {
			final String whole = link.group();
			if (link.group("ticks") != null) {
				return whole;
			}
			for (final String group : List.of("defined", "around", "html")) {
				final String target = link.group(group);
				if (target != null) {
					return moved(target, "").map(place -> replaced(link, group, href(place, target))).orElse(whole);
				}
			}
			return link.group("target") == null ? byId(link) : inline(link);
		}

		private String inline(final MatchResult link) {
			final String target = link.group("target");
			return moved(target, link.group("text")).map(place -> bang(link, place) + "[" + link.group("text") + "]("
					+ href(place, target) + link.group("title") + ")").orElse(link.group());
		}

		/** {@code ![text][id]}, {@code [text][id]}, {@code ![id]}, {@code [id]}, where the text does not define the id. */
		private String byId(final MatchResult link) {
			final String text = link.group("text");
			final boolean named = link.group("id") != null && !link.group("id").isEmpty();
			final String id = named ? link.group("id") : text;
			if (defined.contains(folded(id))) {
				return link.group();
			}
			final Optional<String> place = places.attachment(id, oldPath);
			if (place.isEmpty()) {
				if (named || !link.group("bang").isEmpty()) {
					unresolved.add("[" + id + "]");
				}
				return link.group();
			}
			final String label = named ? text : name(place.get()).replaceAll("[\\[\\]\\\\]", "\\\\$0");
			return bang(link, place.get()) + "[" + label + "](" + href(place.get(), "") + ")";
		}

		/** The new place a target leads to; empty where the link stays as it is. */
		private Optional<String> moved(final String written, final String text) {
			final String target = written.replaceFirst("^<(.*)>$", "$1");
			if (ELSEWHERE.matcher(target).matches()) {
				return Optional.empty();
			}
			final String path = decoded(target.substring(0, target.length() - suffix(target).length()));
			if (!path.startsWith("/") && places.leadsSomewhere(path, newPath)) {
				// rewritten already, by a migration cut off
				return Optional.empty();
			}
			final Optional<String> place = place(path, text);
			if (place.isEmpty()) {
				unresolved.add(written);
			}
			return place;
		}

		private Optional<String> place(final String path, final String text) {
			if (path.startsWith("/")) {
				return places.page(path);
			}
			return places.relative(path, oldPath).or(() -> path.equals("issue") ? places.issue(text)
					: path.startsWith("issue-") ? places.issue(path.substring("issue-".length())) : Optional.empty());
		}

		/** The new link, with the old one's place in the text ({@code #…}). */
		private String href(final String place, final String written) {
			final String suffix = suffix(written.replaceFirst(">$", ""));
			return relative(place) + (suffix.startsWith("#") ? suffix : "");
		}

		private String relative(final String place) {
			final Path from = Path.of("/" + newPath).getParent();
			final String path = String.join("/", OldPlaces.names(from.relativize(Path.of("/" + place))).stream()
					.map(LinkRewriter::encoded).toList());
			return path.isEmpty() ? "./" : path + (place.endsWith("/") ? "/" : "");
		}
	}

	/** Only a picture can be shown as one; the old pages showed a preview of the rest. */
	private static String bang(final MatchResult link, final String place) {
		return PICTURE.matcher(place).matches() ? link.group("bang") : "";
	}

	private static String name(final String place) {
		return place.substring(place.lastIndexOf('/') + 1);
	}

	private static String replaced(final MatchResult link, final String group, final String text) {
		return link.group().substring(0, link.start(group) - link.start()) + text
				+ link.group().substring(link.end(group) - link.start());
	}

	/** From the first {@code ?} or {@code #} on. */
	private static String suffix(final String target) {
		return target.replaceFirst("^[^?#]*", "");
	}

	private static String decoded(final String path) {
		try {
			return URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
		} catch (final IllegalArgumentException _) {
			return path;
		}
	}

	/** A name in a link: letters of any alphabet stay readable, what Markdown or a URL reads otherwise is encoded. */
	private static String encoded(final String name) {
		final StringBuilder encoded = new StringBuilder();
		name.codePoints().forEach(character -> {
			if (Character.isLetterOrDigit(character) || "-_.,~!$&=@+;'".indexOf(character) >= 0) {
				encoded.appendCodePoint(character);
			} else {
				for (final byte part : Character.toString(character).getBytes(StandardCharsets.UTF_8)) {
					encoded.append(String.format("%%%02X", part));
				}
			}
		});
		return encoded.toString();
	}
}
