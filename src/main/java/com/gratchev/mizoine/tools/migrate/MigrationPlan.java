package com.gratchev.mizoine.tools.migrate;

import java.util.List;

/**
 * f29 step 1: all that a migration changes, in the order it is done: texts; caches and unknown files; then one thing
 * after the other, each {@code meta.json} after what it is about. So a migration cut off finds what it needs to know
 * about the rest.
 *
 * @param notes what the user should know or look at
 * @param conflicts what stands in the way: with any, nothing is changed
 */
record MigrationPlan(List<Step> steps, List<String> notes, List<String> conflicts) {

	boolean isEmpty() {
		return steps.isEmpty() && conflicts.isEmpty();
	}

	<S extends Step> List<S> steps(final Class<S> kind) {
		return steps.stream().filter(kind::isInstance).map(kind::cast).toList();
	}
}
