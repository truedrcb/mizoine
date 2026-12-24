package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.gratchev.mizoine.files.FileNames;

/** f29: the repository as the migration leaves it: what is there already, and what the plan adds to it. */
final class NewFiles {

	/** Names a folder keeps for its own text, facts and tags. */
	private static final List<String> RESERVED = List.of("readme.md", "meta.yaml", ".tags");

	private final Path root;
	/** By folder, the names in it in lower case, there and planned. */
	private final Map<String, Set<String>> names = new HashMap<>();
	private final Set<String> planned = new HashSet<>();

	NewFiles(final Path root) {
		this.root = root;
	}

	/** A name in a folder, numbered if it is taken; from then on it is. */
	String free(final String folder, final String name) throws IOException {
		return FileNames.free(name, taken(folder));
	}

	private Set<String> taken(final String folder) throws IOException {
		if (!names.containsKey(folder)) {
			final Set<String> taken = new HashSet<>(RESERVED);
			list(folder).forEach(name -> taken.add(name.toLowerCase(Locale.ROOT)));
			names.put(folder, taken);
		}
		return names.get(folder);
	}

	/** An issue's folder there already, from a migration cut off: its key, with any title. */
	Optional<String> folderOf(final String parent, final String key) throws IOException {
		return list(parent).stream().filter(name -> name.equals(key) || name.startsWith(key + " "))
				.filter(name -> Files.isDirectory(root.resolve(parent).resolve(name), LinkOption.NOFOLLOW_LINKS)).findFirst();
	}

	private List<String> list(final String folder) throws IOException {
		final Path path = root.resolve(folder);
		if (!Files.isDirectory(path)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(path)) {
			return files.map(file -> file.getFileName().toString()).sorted().toList();
		}
	}

	/** The text of a file there; empty for none, or for one that is not UTF-8. */
	Optional<String> text(final String path) throws IOException {
		final Path file = root.resolve(path);
		return Files.isRegularFile(file) ? OldFiles.text(file) : Optional.empty();
	}

	/** Plans a file; @return what stands in its way */
	List<String> add(final String path, final String source) {
		final List<String> conflicts = new ArrayList<>();
		if (!planned.add(path.toLowerCase(Locale.ROOT)) || Files.exists(root.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
			conflicts.add("Already there: " + path + " (for " + source + ")");
		}
		for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
			final String folder = path.substring(0, slash);
			final Path there = root.resolve(folder);
			if (Files.exists(there, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(there, LinkOption.NOFOLLOW_LINKS)) {
				conflicts.add("Not a folder: " + folder + " (for " + source + ")");
			}
		}
		return conflicts;
	}

	/** Whether a file or folder will be there. */
	boolean has(final String path) {
		final String folded = path.toLowerCase(Locale.ROOT);
		return Files.exists(root.resolve(path)) || planned.contains(folded)
				|| planned.stream().anyMatch(file -> file.startsWith(folded + "/"));
	}
}
