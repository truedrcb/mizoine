package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * f29: the files below {@code projects/} of an old repository, by their path in it with {@code /} between names.
 * Links are not followed. Folders are known by their files only: Git knows no others either.
 */
final class OldFiles {

	private static final String CACHE = ".mizoine";

	private final Path root;
	private final NavigableSet<String> files = new TreeSet<>();
	private final SortedSet<String> caches = new TreeSet<>();

	private OldFiles(final Path root) {
		this.root = root;
	}

	static OldFiles read(final Path root) throws IOException {
		final OldFiles old = new OldFiles(root);
		if (Files.isDirectory(root.resolve(CACHE), LinkOption.NOFOLLOW_LINKS)) {
			old.caches.add(CACHE);
		}
		final Path projects = root.resolve("projects");
		if (Files.isDirectory(projects, LinkOption.NOFOLLOW_LINKS)) {
			Files.walkFileTree(projects, old.new Visitor());
		}
		return old;
	}

	private final class Visitor extends SimpleFileVisitor<Path> {

		@Override
		public FileVisitResult preVisitDirectory(final Path folder, final BasicFileAttributes attributes) {
			if (folder.getFileName().toString().equals(CACHE)) {
				caches.add(path(folder));
				return FileVisitResult.SKIP_SUBTREE;
			}
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFile(final Path file, final BasicFileAttributes attributes) {
			files.add(path(file));
			return FileVisitResult.CONTINUE;
		}

		private String path(final Path file) {
			return String.join("/", OldPlaces.names(root.relativize(file)));
		}
	}

	/** The folders of what the old Mizoine made for itself (previews, search index), the repository's own first. */
	SortedSet<String> caches() {
		return caches;
	}

	/** All files below a folder. */
	SortedSet<String> below(final String folder) {
		return files.subSet(folder + "/", folder + "0");
	}

	/** The names of a folder's own files. */
	List<String> filesIn(final String folder) {
		return below(folder).stream().map(path -> path.substring(folder.length() + 1)).filter(name -> !name.contains("/"))
				.toList();
	}

	/** The names of a folder's subfolders. */
	List<String> foldersIn(final String folder) {
		return below(folder).stream().map(path -> path.substring(folder.length() + 1)).filter(name -> name.contains("/"))
				.map(name -> name.substring(0, name.indexOf('/'))).distinct().toList();
	}

	/** Whether it is a file, no link. */
	boolean has(final String path) {
		return files.contains(path) && Files.isRegularFile(root.resolve(path), LinkOption.NOFOLLOW_LINKS);
	}

	/** @return empty if it is not UTF-8 */
	Optional<String> text(final String path) throws IOException {
		return text(root.resolve(path));
	}

	static Optional<String> text(final Path file) throws IOException {
		try {
			return Optional.of(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString());
		} catch (final CharacterCodingException _) {
			return Optional.empty();
		}
	}

	boolean isCopy(final String path, final String other) throws IOException {
		return Files.mismatch(root.resolve(path), root.resolve(other)) < 0;
	}
}
