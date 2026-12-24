package com.gratchev.mizoine.repositories;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.gratchev.mizoine.files.PathSegments;

/**
 * Turns folder segments (from a URL) into real paths below a repository root — never outside it — and lists
 * the subfolders and files there by the same rules.
 * <ul>
 * <li>Segments must be plain names ({@link FolderNames}): no hidden names (D3), {@code .}, {@code ..},
 * empty names, separators or NUL.</li>
 * <li>Symbolic links are resolved; a link whose target is outside the root, or hidden, counts as not existing.</li>
 * <li>Files are regular files only (no devices, sockets, ...).</li>
 * </ul>
 */
public final class RepositoryPaths {

	private RepositoryPaths() {
	}

	/** @return the real path of an existing folder inside the root, or empty */
	public static Optional<Path> resolveFolder(final Path root, final List<String> segments) {
		if (!segments.stream().allMatch(FolderNames::isPlain)) {
			return Optional.empty();
		}
		try {
			final Path realRoot = root.toRealPath();
			return safe(realRoot, PathSegments.resolve(realRoot, segments), Files::isDirectory);
		} catch (final IOException e) {
			return Optional.empty();
		}
	}

	/** @return the real path of an existing regular file inside the root, or empty; never a hidden one */
	public static Optional<Path> resolveFile(final Path root, final List<String> segments) {
		if (segments.isEmpty() || !FolderNames.isPlain(segments.getLast())) {
			return Optional.empty();
		}
		return resolveFolder(root, segments.subList(0, segments.size() - 1))
				.flatMap(folder -> safe(realRoot(root), folder.resolve(segments.getLast()), Files::isRegularFile));
	}

	/** Where a path just resolved really is below the root, as segments: what {@link #realSegments} finds for it. */
	static List<String> below(final Path root, final Path real) {
		return PathSegments.below(realRoot(root), real);
	}

	/**
	 * Where the segments really lead below the root: links are followed as far as the path exists, the rest is kept.
	 * Access is checked on these segments too, so a link cannot lead around the grants.
	 */
	public static List<String> realSegments(final Path root, final List<String> segments) {
		for (int length = segments.size(); length > 0; length--) {
			final List<String> prefix = segments.subList(0, length);
			final Optional<Path> real = resolveFolder(root, prefix).or(() -> resolveFile(root, prefix));
			if (real.isPresent()) {
				final List<String> result = new ArrayList<>(below(root, real.get()));
				result.addAll(segments.subList(length, segments.size()));
				return List.copyOf(result);
			}
		}
		return segments;
	}

	/** Where the entry itself is: links are followed up to its folder, the entry (also a link) is kept. */
	public static List<String> realEntry(final Path root, final List<String> segments) {
		if (segments.isEmpty()) {
			return segments;
		}
		final List<String> result = new ArrayList<>(realSegments(root, segments.subList(0, segments.size() - 1)));
		result.add(segments.getLast());
		return List.copyOf(result);
	}

	/** The root exists here: a path below it was just resolved. */
	private static Path realRoot(final Path root) {
		try {
			return root.toRealPath();
		} catch (final IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** @return names of the visible subfolders, sorted; empty if the folder is not reachable */
	public static List<String> childFolders(final Path root, final List<String> segments) {
		return children(root, segments, Files::isDirectory);
	}

	/** @return names of the visible regular files, sorted; empty if the folder is not reachable */
	public static List<String> childFiles(final Path root, final List<String> segments) {
		return children(root, segments, Files::isRegularFile);
	}

	/** @return whether one of the visible regular files has such a name; looks no further than the first */
	static boolean hasChildFile(final Path root, final List<String> segments, final Predicate<String> name) {
		return children(root, segments, Files::isRegularFile, names -> names.anyMatch(name)).orElse(false);
	}

	private static List<String> children(final Path root, final List<String> segments, final Predicate<Path> kind) {
		return children(root, segments, kind, names -> names.sorted().toList()).orElse(List.of());
	}

	/** @param use what to make of the names, in no order; empty if the folder is not reachable */
	private static <T> Optional<T> children(final Path root, final List<String> segments, final Predicate<Path> kind,
			final Function<Stream<String>, T> use) {
		final Optional<Path> folder = resolveFolder(root, segments);
		if (folder.isEmpty()) {
			return Optional.empty();
		}
		try (Stream<Path> entries = Files.list(folder.get())) {
			final Path realRoot = root.toRealPath();
			return Optional.of(use.apply(entries
					.filter(entry -> FolderNames.isPlain(entry.getFileName().toString()))
					.filter(entry -> isSafe(realRoot, entry, kind))
					.map(entry -> entry.getFileName().toString())));
		} catch (final IOException e) {
			return Optional.empty();
		}
	}

	/**
	 * The same as {@link #safe} for an entry with a plain name of a folder already resolved: only a link can lead
	 * elsewhere, anything else is where it is listed. Asked for every entry of a folder, so it must be cheap.
	 */
	private static boolean isSafe(final Path realRoot, final Path entry, final Predicate<Path> kind) {
		return Files.isSymbolicLink(entry) ? safe(realRoot, entry, kind).isPresent() : kind.test(entry);
	}

	/** @return the real path, if it is inside the root, not hidden and of the given kind (folder or file) */
	private static Optional<Path> safe(final Path realRoot, final Path path, final Predicate<Path> kind) {
		try {
			final Path real = path.toRealPath();
			if (!real.startsWith(realRoot) || !kind.test(real)) {
				return Optional.empty();
			}
			// the real target must not be hidden either (e.g. a link "git" -> ".git")
			for (final Path name : realRoot.relativize(real)) {
				if (!name.toString().isEmpty() && !FolderNames.isPlain(name.toString())) {
					return Optional.empty();
				}
			}
			return Optional.of(real);
		} catch (final IOException e) {
			return Optional.empty();
		}
	}

}
