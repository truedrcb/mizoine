package com.gratchev.mizoine.repositories;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * One writer at a time per repository: a long Git pull in one holds up no other. Repositories whose folders overlap (the
 * same root, or one inside the other, links followed) share files, so they take turns too. A turn is not reentrant.
 */
final class RepositoryTurns {

	/** The roots, as they really are, of the repositories written now; no two of them overlap. */
	private final Set<Path> taken = new HashSet<>();

	/** A turn, until closed. */
	interface Turn extends AutoCloseable {

		@Override
		void close();
	}

	/** Waits until nobody writes in this repository, nor in one that shares files with it. */
	Turn take(final Path root) {
		final Path real = real(root);
		await(real);
		return () -> giveBack(real);
	}

	private synchronized void await(final Path real) {
		boolean interrupted = false;
		while (taken.stream().anyMatch(other -> other.startsWith(real) || real.startsWith(other))) {
			try {
				wait();
			} catch (final InterruptedException e) {
				// as a lock: the turn is still waited for, and the caller sees the interrupt afterwards
				interrupted = true;
			}
		}
		taken.add(real);
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private synchronized void giveBack(final Path real) {
		taken.remove(real);
		notifyAll();
	}

	private static Path real(final Path root) {
		try {
			return root.toRealPath();
		} catch (final IOException e) {
			// gone: whatever is done there fails by itself
			return root.toAbsolutePath().normalize();
		}
	}
}
