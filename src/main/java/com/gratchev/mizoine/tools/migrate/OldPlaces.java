package com.gratchev.mizoine.tools.migrate;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * f29 (D8): where the things of the old repository are after the migration.
 *
 * @param places by old path ({@code /} between names, no {@code /} at the end), the new one; a folder's ends with
 *            {@code /}. An attachment's or comment's old folder leads to its file.
 * @param there whether a path of the new repository exists
 */
record OldPlaces(Map<String, String> places, Predicate<String> there) {

	private static final Pattern IN_ISSUE = Pattern.compile("(projects/[^/]+/issues/[^/]+)(?:/.*)?");
	private static final Pattern IN_ATTACHMENT = Pattern.compile("(projects/[^/]+/issues/[^/]+/attachments/[^/]+)/.+");
	/** The addresses of the old pages. */
	private static final Pattern FILE_PAGE = Pattern.compile("/attachments/(projects/.+)");
	private static final Pattern PROJECT_PAGE = Pattern.compile("/(?:project|issues)/([^/]+)/?");
	private static final Pattern ISSUE_PAGE = Pattern.compile("/issue/([^/]+)-([^/-]+)/?");
	private static final Pattern PART_PAGE = Pattern
			.compile("/(?:issue|attachment)/([^/]+)-([^/-]+)(?:/(?:attachment|comment))?/([^/]+)(?:/.*)?");
	private static final Pattern ISSUE_KEY = Pattern.compile("([^/]+)-([^/-]+)");

	/** An attachment named by its id alone, in a text of its issue; {@code .lg} asked for a larger picture. */
	Optional<String> attachment(final String id, final String oldPath) {
		return issueOf(oldPath).flatMap(issue -> place(issue + "/attachments/" + id.replaceFirst("\\.lg$", "")));
	}

	/** An issue named by its key, {@code DEV-1}. */
	Optional<String> issue(final String key) {
		final Matcher matcher = ISSUE_KEY.matcher(key);
		return matcher.matches() ? place(issuePath(matcher)) : Optional.empty();
	}

	/** @param target a link's path, decoded, starting with {@code /}: an address of the old pages */
	Optional<String> page(final String target) {
		return Stream.of(
				match(FILE_PAGE, target).map(page -> page.group(1)),
				match(PROJECT_PAGE, target).map(page -> "projects/" + page.group(1)),
				match(ISSUE_PAGE, target).map(OldPlaces::issuePath),
				match(PART_PAGE, target).map(page -> issuePath(page) + "/attachments/" + page.group(3)),
				match(PART_PAGE, target).map(page -> issuePath(page) + "/comments/" + page.group(3)))
				.flatMap(Optional::stream).map(this::place).flatMap(Optional::stream).findFirst();
	}

	/** @param target a link's path, decoded, relative to the old text or (as the old pages did) to its attachments */
	Optional<String> relative(final String target, final String oldPath) {
		final Optional<String> attachments = issueOf(oldPath).map(issue -> issue + "/attachments/x");
		return Stream.concat(Stream.of(oldPath), attachments.stream())
				.map(from -> resolve(target, from)).flatMap(Optional::stream).map(this::place).flatMap(Optional::stream).findFirst();
	}

	/** Whether a relative link already leads somewhere from the text's new place. */
	boolean leadsSomewhere(final String target, final String newPath) {
		return resolve(target, newPath).filter(path -> path.isEmpty() || there.test(path)).isPresent();
	}

	private Optional<String> place(final String oldPath) {
		final String path = oldPath.replaceFirst("/+$", "");
		return Optional.ofNullable(places.get(path))
				.or(() -> match(IN_ATTACHMENT, path).map(inside -> places.get(inside.group(1))));
	}

	private static Optional<String> issueOf(final String oldPath) {
		return match(IN_ISSUE, oldPath).map(inside -> inside.group(1));
	}

	private static String issuePath(final Matcher key) {
		return "projects/" + key.group(1) + "/issues/" + key.group(2);
	}

	private static Optional<Matcher> match(final Pattern pattern, final String text) {
		return Optional.of(pattern.matcher(text)).filter(Matcher::matches);
	}

	/** @return empty if the target leaves the repository, or is no path at all */
	private static Optional<String> resolve(final String target, final String from) {
		if (target.indexOf('\0') >= 0) {
			return Optional.empty();
		}
		final Path path = Path.of("/" + from).resolveSibling(target).normalize();
		return Optional.of(String.join("/", names(path)));
	}

	static List<String> names(final Path path) {
		return Stream.iterate(0, index -> index < path.getNameCount(), index -> index + 1)
				.map(index -> path.getName(index).toString()).toList();
	}
}
