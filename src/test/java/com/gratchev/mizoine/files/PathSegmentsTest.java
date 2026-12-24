package com.gratchev.mizoine.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/** A path below a base and its names from there are two ways of writing the same place. */
class PathSegmentsTest {

	private static final Path BASE = Path.of("data", "notes");

	@Test
	void namesAPathBelowTheBase() {
		assertThat(PathSegments.below(BASE, BASE.resolve("photos").resolve("cat.jpg"))).containsExactly("photos", "cat.jpg");
	}

	@Test
	void resolvesNamesBelowTheBase() {
		assertThat(PathSegments.resolve(BASE, List.of("photos", "cat.jpg"))).isEqualTo(BASE.resolve("photos/cat.jpg"));
	}

	@Test
	void noNamesAreTheBase() {
		assertThat(PathSegments.resolve(BASE, List.of())).isEqualTo(BASE);
	}

	/** Java's own answer would be one empty name. */
	@Test
	void theBaseItselfHasNoNames() {
		assertThat(PathSegments.below(BASE, BASE)).isEmpty();
	}

	@Test
	void theWaysAreEachOthersReverse() {
		final List<String> names = List.of("a", "b", "c");

		assertThat(PathSegments.below(BASE, PathSegments.resolve(BASE, names))).isEqualTo(names);
	}
}
