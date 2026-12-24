package com.gratchev.mizoine.repositories;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.gratchev.mizoine.tags.Tags;
import com.gratchev.mizoine.tags.TagsFile;

/**
 * A repository that the logged-in user has at least one grant in, and what this user may do in it. Unknown repository,
 * unreadable repository file and no grant all give the same 404 (D2, D7).
 *
 * <p>The access rule for every operation: the grants hold for the requested path and for the place it really touches.
 * Without the second check a link in a granted folder would lead to any folder of the repository. Reading and writing
 * follow every link (a file is written through a link to it); deleting and moving act on the entry itself, a link stays
 * a link (RepositoryWriter).
 */
record GrantedRepository(RepositoryConfig config, RepositoryAccess access) {

	/** @return the repository, if the user has at least one grant in it */
	static Optional<GrantedRepository> find(final RepositoryRegistry registry, final String name, final String user) {
		return registry.find(name)
				.map(config -> new GrantedRepository(config, RepositoryAccess.of(config, user)))
				.filter(granted -> granted.access().hasAccess());
	}

	boolean hasProblems() {
		return !config.problems().isEmpty();
	}

	/** The one "not found" for everything a user may not see (D2). */
	static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND);
	}

	String name() {
		return config.name();
	}

	Path root() {
		return config.root();
	}

	/** Where a path really leads, links followed. */
	List<String> realSegments(final List<String> segments) {
		return RepositoryPaths.realSegments(root(), segments);
	}

	/** An existing folder the user may enter. */
	boolean mayEnter(final List<String> segments) {
		return allowed(RepositoryPaths.resolveFolder(root(), segments), access::canEnter, segments).isPresent();
	}

	/** An existing folder the user may read in: inside a grant, also where it really is (links followed). */
	Optional<Path> readableFolder(final List<String> segments) {
		return allowed(RepositoryPaths.resolveFolder(root(), segments), access::canReadIn, segments);
	}

	/** The real path of an existing file the user may read. */
	Optional<Path> readableFile(final List<String> segments) {
		return allowed(RepositoryPaths.resolveFile(root(), segments), access::canReadFile, segments);
	}

	/** An existing folder the user may enter, and write in at this path. */
	boolean isWritableFolder(final List<String> segments) {
		return access.canWriteIn(segments) && mayEnter(segments);
	}

	/** An existing folder the user may create files in, also where it really is. */
	boolean mayCreateIn(final List<String> folder) {
		return RepositoryPaths.resolveFolder(root(), folder).isPresent()
				&& holds(access::canWriteIn, folder, realSegments(folder));
	}

	/** @param real the place the change really touches: where the path leads (writing), or the entry itself (deleting, moving) */
	boolean mayChange(final List<String> requested, final List<String> real) {
		return holds(access::canChange, requested, real);
	}

	/** The root or the top of a grant, also when reached through a link: never deleted or moved (step 32). */
	boolean isGrantedFolder(final List<String> requested, final List<String> real) {
		return access.isGrantedFolder(requested) || access.isGrantedFolder(real);
	}

	/** The names of the subfolders the user may see in a folder already checked, sorted. */
	List<String> visibleFolders(final List<String> segments) {
		return access.visibleChildren(segments, RepositoryPaths.childFolders(root(), segments)).stream()
				.filter(name -> mayEnter(RepositoryFiles.child(segments, name))).toList();
	}

	/** The files the user may see in a folder already checked, by name, each with its real path. */
	Map<String, Path> visibleFiles(final List<String> segments) {
		final Map<String, Path> files = new LinkedHashMap<>();
		access.visibleFiles(segments, RepositoryPaths.childFiles(root(), segments))
				.forEach(name -> readableFile(RepositoryFiles.child(segments, name)).ifPresent(file -> files.put(name, file)));
		return files;
	}

	/** Whether a folder has a file the user may see with such a name; looks no further than the first. */
	boolean hasVisibleFile(final List<String> segments, final Predicate<String> named) {
		return RepositoryPaths.hasChildFile(root(), segments,
				name -> named.test(name) && readableFile(RepositoryFiles.child(segments, name)).isPresent());
	}

	/** f30 (D3): without a file the user may see; {@code .tags} and {@code meta.yaml} are files too. */
	boolean isBare(final List<String> segments) {
		return !hasVisibleFile(segments, name -> true);
	}

	/** The tags of a folder the user may read in; empty for any other. */
	Optional<Tags> tags(final List<String> folder) {
		return readableFolder(folder).map(TagsFile::read);
	}

	/** @param found the real path these segments lead to, kept only if the rule holds for both */
	private Optional<Path> allowed(final Optional<Path> found, final Predicate<List<String>> rule,
			final List<String> segments) {
		return found.filter(real -> holds(rule, segments, RepositoryPaths.below(root(), real)));
	}

	private static boolean holds(final Predicate<List<String>> rule, final List<String> requested, final List<String> real) {
		return rule.test(requested) && rule.test(real);
	}
}
