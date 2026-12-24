package com.gratchev.mizoine.files;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A place below a base folder written two ways: as a path, or as its names from the base on (the segments of a URL,
 * of an index entry, of a cache folder). Checking the names is left to the caller.
 */
public final class PathSegments {

	private PathSegments() {
	}

	/** @return the names of a path below the base, from the base on; none for the base itself */
	public static List<String> below(final Path base, final Path path) {
		if (path.equals(base)) {
			return List.of();
		}
		final List<String> names = new ArrayList<>();
		base.relativize(path).forEach(name -> names.add(name.toString()));
		return names;
	}

	/** @return the path these names lead to from the base */
	public static Path resolve(final Path base, final List<String> names) {
		Path path = base;
		for (final String name : names) {
			path = path.resolve(name);
		}
		return path;
	}
}
