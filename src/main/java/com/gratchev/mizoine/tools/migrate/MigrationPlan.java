package com.gratchev.mizoine.tools.migrate;

import java.util.List;

/**
 * f29 step 1: all that a migration changes, in the order it is done: texts, moves, deletions. So a migration cut off
 * finds the rest where it was, and what it needs to know about it ({@code meta.json}) until the end.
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
