package com.gratchev.mizoine.repositories;

import java.util.List;
import java.util.stream.Stream;

/**
 * f30 (D1–D4, D7): what stands for a folder's subfolders in its list on the page. A subfolder without a file this user
 * may see (a bare one) gives its place to the paths of its own subfolders ({@code projects/house}). Used by all that
 * goes by "what the folder's page shows": its cards, its previews, its missing facts.
 */
public final class ShownFolders {

	private final RepositoryFiles files;
	private final Inbox inbox;

	public ShownFolders(final RepositoryFiles files, final Inbox inbox) {
		this.files = files;
		this.inbox = inbox;
	}

	/**
	 * @return the paths to show, below {@code folder}, by name; a subfolder shown itself is a path of one name
	 * @throws RepositoryFiles.NotVisibleException for a folder the user may not enter
	 */
	public List<List<String>> in(final String user, final String repository, final List<String> folder) {
		final GrantedRepository granted = files.enterable(user, repository, folder);
		return subfolders(granted, folder).flatMap(subfolder -> shown(granted, subfolder, true))
				.map(path -> path.subList(folder.size(), path.size())).toList();
	}

	/** @param first whether it is directly in the listed folder: then all its subfolders take its place (D1) */
	private Stream<List<String>> shown(final GrantedRepository granted, final List<String> folder, final boolean first) {
		if (inbox.isInbox(folder) || !RepositoryFiles.isBare(granted.config(), granted.access(), folder)
				|| isLink(granted, folder)) {
			return Stream.of(folder);
		}
		final List<List<String>> subfolders = subfolders(granted, folder).toList();
		// D2: deeper down only a single way, or the ways to the grants
		final boolean passed = first || subfolders.size() == 1 || !granted.access().canReadIn(folder);
		return subfolders.isEmpty() || !passed ? Stream.of(folder)
				: subfolders.stream().flatMap(subfolder -> shown(granted, subfolder, false));
	}

	/** Never passed: a link up would make a path without an end. */
	private static boolean isLink(final GrantedRepository granted, final List<String> folder) {
		return !RepositoryPaths.realSegments(granted.config().root(), folder)
				.equals(RepositoryPaths.realEntry(granted.config().root(), folder));
	}

	private static Stream<List<String>> subfolders(final GrantedRepository granted, final List<String> folder) {
		return RepositoryFiles.visibleFolders(granted.config(), granted.access(), folder).stream()
				.map(name -> RepositoryFiles.child(folder, name));
	}
}
