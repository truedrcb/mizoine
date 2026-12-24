package com.gratchev.mizoine.repositories;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;


/**
 * Steps 80–81 (D102): a repository's inbox, where new things arrive unsorted (upload links, agents). It is the folder
 * of one name ({@code mizoine.inbox-folder}, default {@code inbox}) directly below the root, an ordinary folder with
 * the same permissions as any other: whoever may write in it may move items out of it.
 */
public final class Inbox {

	/**
	 * The inbox of a repository, where the user may write in it.
	 *
	 * @param url its folder URL (encoded, ending with '/')
	 * @param items its subfolders and files; its own tags file is no item
	 */
	public record Found(String url, int items) {
	}

	private final RepositoryFiles files;
	private final List<String> segments;

	/** @throws IllegalArgumentException if the name is no plain folder name (hidden, a path, empty) */
	public Inbox(final RepositoryFiles files, final String name) {
		if (!FolderNames.isPlainFolder(name)) {
			throw new IllegalArgumentException("mizoine.inbox-folder must be a plain folder name, not a path or a "
					+ "hidden name: '" + name + "'");
		}
		this.files = files;
		this.segments = List.of(name);
	}

	/** @return the repository's inbox, if it exists and the user may write in it; never an exception */
	public Optional<Found> find(final String user, final String repository) {
		final OptionalInt items = files.items(user, repository, segments);
		return items.isPresent() ? Optional.of(new Found(RepositoryUrls.url(repository, segments, true), items.getAsInt()))
				: Optional.empty();
	}

	/** @return the place of a file of that name directly in the inbox, as segments below the root */
	public List<String> file(final String name) {
		return Stream.concat(segments.stream(), Stream.of(name)).toList();
	}

	/** @return whether the folder (segments below the root) is the inbox itself */
	public boolean isInbox(final List<String> folder) {
		return segments.equals(folder);
	}
}
