package com.gratchev.mizoine.repositories;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.repositories.RepositoryWriter.DeleteResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.FolderResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.MoveResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.Precondition;
import com.gratchev.mizoine.repositories.RepositoryWriter.Result;
import com.gratchev.mizoine.tags.Tags;
import com.gratchev.mizoine.tags.TagsFile;

/**
 * What a user may do with repository files, the same for every way in: the HTTP file API, the MCP tools for agents.
 * Access follows the grants: read and write inside a granted folder, folders above it only show the way down (D4),
 * hidden names never (D3). Paths are segments below the repository root, already split from a URL or a tool
 * argument and not yet checked: everything is checked here, by the rule in {@link GrantedRepository}.
 */
public class RepositoryFiles {

	/** Missing, hidden, outside the grants, or an unknown repository: one answer, so nothing is revealed (D2). */
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public static final class NotVisibleException extends RuntimeException {

		NotVisibleException(final String repository, final List<String> segments) {
			super("Not found: " + repository + "/" + String.join("/", segments));
		}
	}

	/** The one "not found" for layers on top of the files, e.g. a file without thumbnails (D2). */
	public static NotVisibleException notVisible(final String repository, final List<String> segments) {
		return new NotVisibleException(repository, segments);
	}

	/** The repository file is readable, but the repository is configured wrongly (D8). */
	@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
	public static final class MisconfiguredException extends RuntimeException {

		MisconfiguredException(final String repository) {
			super("Repository " + repository + " is configured wrongly; see its repository file");
		}
	}

	private final RepositoryRegistry registry;
	private final RepositoryWriter writer;
	private final Consumer<RepositoryChange> changes;

	public RepositoryFiles(final RepositoryRegistry registry, final RepositoryWriter writer) {
		this(registry, writer, change -> { });
	}

	/** @param changes told of every write, new folder, delete and move, after it is done (step 56) */
	public RepositoryFiles(final RepositoryRegistry registry, final RepositoryWriter writer,
			final Consumer<RepositoryChange> changes) {
		this.registry = registry;
		this.writer = writer;
		this.changes = changes;
	}

	/** A path below a repository as text ({@code knowledge/ideas.md}, {@code inbox/topic/}, {@code /}) → segments. */
	public static List<String> segments(final String path) {
		return RepositoryUrls.segments(path.startsWith("/") ? path : "/" + path);
	}

	/** Whether a path as text names a folder: it ends with '/' (D5). */
	public static boolean isFolder(final String path) {
		return RepositoryUrls.isFolder(path);
	}

	/** @return names of the repositories the user has a grant in, sorted */
	public List<String> repositories(final String user) {
		return registry.all().stream()
				.filter(config -> RepositoryAccess.of(config, user).hasAccess())
				.map(RepositoryConfig::name)
				.toList();
	}

	public FolderListing listFolder(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = enterable(user, repository, segments);
		return FolderLister.list(granted, segments);
	}

	/**
	 * Step 80 (D102): the listing of an existing folder the user may write in; else empty, never an exception, so a
	 * page can ask about a folder it does not show.
	 */
	public Optional<FolderListing> writableFolder(final String user, final String repository, final List<String> segments) {
		return GrantedRepository.find(registry, repository, user)
				.filter(granted -> granted.mayEnter(segments))
				.map(granted -> FolderLister.list(granted, segments))
				.filter(FolderListing::writable);
	}

	/**
	 * Whether this is an existing folder the user may write in; never an exception, and nothing in it is read, so a page
	 * can ask it about every subfolder.
	 */
	public boolean isWritableFolder(final String user, final String repository, final List<String> segments) {
		return GrantedRepository.find(registry, repository, user)
				.filter(granted -> granted.isWritableFolder(segments)).isPresent();
	}

	/**
	 * Step 81: how many subfolders and files a folder the user may write in has, its own tags file not counted; empty for
	 * any other folder. On every page: counted by name, without what a listing says of each.
	 */
	public OptionalInt items(final String user, final String repository, final List<String> segments) {
		return GrantedRepository.find(registry, repository, user).filter(granted -> granted.isWritableFolder(segments))
				.map(granted -> OptionalInt.of(granted.visibleFolders(segments).size()
						+ (int) granted.visibleFiles(segments).keySet().stream()
								.filter(name -> !TagsFile.NAME.equals(name)).count()))
				.orElse(OptionalInt.empty());
	}

	/**
	 * The files of a folder without visible subfolders, if all of them are as asked: by name, looking no further than the
	 * first that is not. A page asks it about every subfolder.
	 *
	 * @throws NotVisibleException for a folder the user may not enter
	 */
	public Optional<List<String>> filesIfAll(final String user, final String repository, final List<String> segments,
			final Predicate<String> asked) {
		final GrantedRepository granted = enterable(user, repository, segments);
		if (granted.hasVisibleFile(segments, name -> !asked.test(name)) || !granted.visibleFolders(segments).isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(List.copyOf(granted.visibleFiles(segments).keySet()));
	}

	/** Whether the user may read this file: it exists, and is neither hidden nor outside their grants. */
	public boolean isReadableFile(final String user, final String repository, final List<String> segments) {
		return findable(user, repository, segments, false).isPresent();
	}

	/**
	 * Step 36a: a repository the user may see (at least one grant), for the pages' frame.
	 *
	 * @param gitRoot its folder, where the user may use its Git page (D33)
	 */
	public record Visible(String name, Optional<Path> gitRoot) {
	}

	/** @return the repository, if the user may see it; never an exception, so a page can ask about any name */
	public Optional<Visible> visible(final String user, final String repository) {
		return GrantedRepository.find(registry, repository, user).map(granted -> new Visible(granted.name(),
				granted.access().canUseGit() ? Optional.of(granted.root()) : Optional.empty()));
	}

	/** Step 97: the title of a repository's description (its root README's heading), where the user may read it. */
	public Optional<String> title(final String user, final String repository) {
		return GrantedRepository.find(registry, repository, user).filter(granted -> !granted.hasProblems())
				.flatMap(granted -> FolderPage.title(granted, List.of()));
	}

	/**
	 * Step 43, D33: the root of a repository whose Git page the user may use (grant {@code .git} or {@code /}).
	 * Git always acts on the whole repository, so no path is checked here.
	 */
	public Path gitRoot(final String user, final String repository) {
		final GrantedRepository granted = usable(user, repository, List.of(FolderGrant.GIT));
		if (!granted.access().canUseGit()) {
			throw new NotVisibleException(repository, List.of(FolderGrant.GIT));
		}
		return granted.root();
	}

	/**
	 * Step 45: links for the Git page. For a path below the repository root as Git names it ({@code notes/a b.md}),
	 * the URL of the file's page where the user may read it; empty for anything else (no grant, hidden, deleted).
	 */
	public Function<String, Optional<String>> fileLinks(final String user, final String repository) {
		final GrantedRepository granted = usable(user, repository, List.of());
		return path -> granted.readableFile(segments(path))
				.map(file -> RepositoryUrls.url(repository, segments(path), false));
	}

	/**
	 * Step 57, D54: where a user may search in a repository: the granted folders, inside which everything may be
	 * read. Folders above a grant show only the way down (D4) and are not searched.
	 *
	 * @param folders path segments of the granted folders; an empty list for the whole repository
	 */
	public record SearchArea(String repository, Path root, List<List<String>> folders) {

		public boolean wholeRepository() {
			return folders.stream().anyMatch(List::isEmpty);
		}
	}

	/** @throws NotVisibleException without a grant; MisconfiguredException for a repository with problems */
	public SearchArea searchArea(final String user, final String repository) {
		final GrantedRepository granted = usable(user, repository, List.of());
		return new SearchArea(repository, granted.root(), granted.access().readableFolders());
	}

	/**
	 * Step 60, D56: the search area of a user with the whole repository ({@code /}), who may reindex it.
	 *
	 * @throws NotVisibleException for everyone else, as for anything not visible (D2)
	 */
	public SearchArea wholeSearchArea(final String user, final String repository) {
		final SearchArea area = searchArea(user, repository);
		if (!area.wholeRepository()) {
			throw new NotVisibleException(repository, List.of());
		}
		return area;
	}

	/** @return where the user may search in every repository: those with a file grant and without problems */
	public List<SearchArea> searchAreas(final String user) {
		return registry.all().stream()
				.filter(config -> config.problems().isEmpty())
				.map(config -> new SearchArea(config.name(), config.root(), RepositoryAccess.of(config, user).readableFolders()))
				.filter(area -> !area.folders().isEmpty())
				.toList();
	}

	/**
	 * Step 57, D54: a search hit checked again with the rules of reading before it is shown, links followed.
	 *
	 * @return the real path of the file, or of the folder, if the user may read it now
	 */
	public Optional<Path> findable(final String user, final String repository, final List<String> segments,
			final boolean folder) {
		return GrantedRepository.find(registry, repository, user).filter(granted -> !granted.hasProblems())
				.flatMap(granted -> folder ? granted.readableFolder(segments) : granted.readableFile(segments));
	}

	/**
	 * Step 62: a folder's own tags (D64, D68), with the version of its {@code .tags} file, if there is one; also
	 * what a change of them wrote (step 63).
	 *
	 * @param version the ETag of the {@code .tags} file; empty if it does not exist (also after a change to no tags),
	 *                or the folder shows no tags
	 */
	public record FolderTags(Tags tags, Optional<String> version) implements TagsResult {
	}

	/**
	 * @return the tags of a folder the user may read in; none for a folder only on the way to a grant (D4)
	 * @throws NotVisibleException for a folder the user may not enter
	 */
	public FolderTags folderTags(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = enterable(user, repository, segments);
		return granted.readableFolder(segments)
				.map(folder -> new FolderTags(TagsFile.read(folder),
						FileVersion.of(folder.resolve(TagsFile.NAME)).map(FileVersion::etag)))
				.orElse(new FolderTags(Tags.NONE, Optional.empty()));
	}

	/** The URL of a file or folder (folders end with '/', D5), fully encoded. */
	public static String url(final String repository, final List<String> segments, final boolean folder) {
		return RepositoryUrls.url(repository, segments, folder);
	}

	/**
	 * Where a file the user may read really is (steps 99–106: thumbnails are kept by it, D137).
	 *
	 * @param segments the file's place below the root, links followed
	 */
	public record RealFile(Path root, List<String> segments, Path path) {
	}

	/** @throws NotVisibleException as for reading the file (D2) */
	public RealFile realFile(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = usable(user, repository, segments);
		final Path path = granted.readableFile(segments).orElseThrow(() -> new NotVisibleException(repository, segments));
		return new RealFile(granted.root(), granted.realSegments(segments), path);
	}

	/** The real path of a file the user may read. */
	public Path readableFile(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = usable(user, repository, segments);
		return granted.readableFile(segments).orElseThrow(() -> new NotVisibleException(repository, segments));
	}

	/**
	 * A file's content with the version it was read at (step 42): what an agent needs to write back safely; as text
	 * (D21), else as its bytes with its type, the same as for a download (step 74).
	 */
	public sealed interface FileContent {

		record Text(String content, String version) implements FileContent {
		}

		/** @param mimeType from the file's name, as a download's {@code Content-Type} */
		record Bytes(byte[] content, String mimeType, String version) implements FileContent {
		}

		/** Not text, and larger than the caller takes as bytes. */
		record TooLarge(long size) implements FileContent {
		}
	}

	/**
	 * The version is read before the content: if the file changes in between, the version is the older one, and a
	 * write back with it is refused (412) instead of overwriting the change.
	 *
	 * @param maxBytes the largest file given as bytes; text is at most 2 MB anyway (D21)
	 */
	public FileContent readContent(final String user, final String repository, final List<String> segments,
			final long maxBytes) {
		final Path file = readableFile(user, repository, segments);
		final FileVersion version = FileVersion.of(file).orElseThrow(() -> new NotVisibleException(repository, segments));
		final Optional<String> text = TextFile.read(file);
		if (text.isPresent()) {
			return new FileContent.Text(text.get(), version.etag());
		}
		if (version.size() > maxBytes) {
			return new FileContent.TooLarge(version.size());
		}
		try {
			return new FileContent.Bytes(Files.readAllBytes(file), FileDownload.type(segments.getLast()).toString(),
					version.etag());
		} catch (final IOException e) {
			// removed or unreadable since it was resolved
			throw new NotVisibleException(repository, segments);
		}
	}

	/**
	 * Step 77: the user may create files in this existing folder, also when reached through a link (the target of an
	 * upload link, D87).
	 *
	 * @throws NotVisibleException otherwise, as for a file write there
	 */
	public void checkWritableFolder(final String user, final String repository, final List<String> folder) {
		final GrantedRepository granted = usable(user, repository, folder);
		if (!granted.mayCreateIn(folder)) {
			throw new NotVisibleException(repository, folder);
		}
	}

	/** Step 76: a plain name of a file in a folder (D3, D81): no path, not hidden. */
	public static boolean isFileName(final String name) {
		return FolderNames.isPlain(name);
	}

	public Result write(final String user, final String repository, final List<String> segments, final InputStream body,
			final long maxBytes, final Precondition precondition) {
		final GrantedRepository granted = writable(user, repository, segments);
		final Result result = writer.write(granted.root(), segments, body, maxBytes, precondition);
		changed(granted, granted.realSegments(segments));
		return result;
	}

	public FolderResult createFolder(final String user, final String repository, final List<String> segments,
			final boolean createOnly) {
		final GrantedRepository granted = writable(user, repository, segments);
		final FolderResult result = writer.createFolder(granted.root(), segments, createOnly);
		changed(granted, granted.realSegments(segments));
		return result;
	}

	/** @param folder the path names a folder (URL or argument ends with '/'); the entry must be of that kind */
	public DeleteResult delete(final String user, final String repository, final List<String> segments,
			final boolean folder, final Optional<String> ifMatch) {
		final GrantedRepository granted = usable(user, repository, segments);
		final List<String> real = RepositoryPaths.realEntry(granted.root(), segments);
		if (granted.isGrantedFolder(segments, real)) {
			return new DeleteResult.IsGrantedFolder();
		}
		checkChangeable(granted, repository, segments, real);
		final DeleteResult result = writer.delete(granted.root(), segments, folder, ifMatch);
		changed(granted, real);
		return result;
	}

	/**
	 * Step 41: within one repository (D31); source and destination writable for the user (possibly two grants);
	 * never the root or a granted folder; never overwrites (D30).
	 *
	 * @param folder the paths name a folder (end with '/'); the source must be of that kind
	 */
	public MoveResult move(final String user, final String repository, final List<String> from, final List<String> to,
			final boolean folder, final Optional<String> ifMatch) {
		final GrantedRepository granted = usable(user, repository, from);
		final Path root = granted.root();
		final List<String> realFrom = RepositoryPaths.realEntry(root, from);
		if (granted.isGrantedFolder(from, realFrom)) {
			return new MoveResult.IsGrantedFolder();
		}
		checkChangeable(granted, repository, from, realFrom);
		final List<String> realTo = RepositoryPaths.realEntry(root, to);
		checkChangeable(granted, repository, to, realTo);
		final MoveResult result = writer.move(root, from, to, folder, ifMatch);
		changed(granted, realFrom);
		changed(granted, realTo);
		return result;
	}

	/** Also after a refused change: looking again at an unchanged path changes nothing. */
	private void changed(final GrantedRepository granted, final List<String> real) {
		changes.accept(new RepositoryChange(granted.name(), granted.root(), real));
	}

	/** What changing a folder's tags did (step 63): the new tags ({@link FolderTags}), or nothing changed. */
	public sealed interface TagsResult {

		/** {@code If-Match} names another version, or there is no tags file yet. */
		record PreconditionFailed() implements TagsResult {
		}
	}

	/**
	 * Step 63: replaces a folder's own tags, atomically, in its {@code .tags} file; no tags remove the file. Only
	 * where the user may write in the folder (the root needs the whole repository, D68).
	 *
	 * @throws NotVisibleException elsewhere, as for a file write there (D2)
	 */
	public TagsResult setFolderTags(final String user, final String repository, final List<String> folder,
			final Tags tags, final Optional<String> ifMatch) {
		final List<String> file = child(folder, TagsFile.NAME);
		final GrantedRepository granted = writable(user, repository, file);
		final Path root = granted.root();
		if (RepositoryPaths.resolveFolder(root, folder).isEmpty()) {
			throw new NotVisibleException(repository, folder);
		}
		final TagsResult result = tags.isEmpty() ? removeTags(root, folder, ifMatch) : writeTags(repository, root, folder, tags, ifMatch);
		changed(granted, granted.realSegments(file));
		return result;
	}

	private TagsResult removeTags(final Path root, final List<String> folder, final Optional<String> ifMatch) {
		return writer.deleteTags(root, folder, ifMatch) instanceof DeleteResult.PreconditionFailed
				? new TagsResult.PreconditionFailed()
				: new FolderTags(Tags.NONE, Optional.empty());
	}

	private TagsResult writeTags(final String repository, final Path root, final List<String> folder, final Tags tags,
			final Optional<String> ifMatch) {
		return switch (writer.writeTags(root, folder, tags.format(), new Precondition(ifMatch, false))) {
			case Result.Created created -> new FolderTags(tags, Optional.of(created.etag()));
			case Result.Replaced replaced -> new FolderTags(tags, Optional.of(replaced.etag()));
			case Result.PreconditionFailed failed -> new TagsResult.PreconditionFailed();
			// a folder named .tags, or a link in its place: no tags file of this folder
			default -> throw new NotVisibleException(repository, folder);
		};
	}

	/** The place of a file or folder in this folder. */
	public static List<String> child(final List<String> segments, final String name) {
		return Stream.concat(segments.stream(), Stream.of(name)).toList();
	}

	/** The place of what a folder's page shows by its path (f30): a name, or several with {@code /} between. */
	public static List<String> below(final List<String> folder, final String path) {
		return Stream.concat(folder.stream(), segments(path).stream()).toList();
	}

	/** @throws NotVisibleException for a folder the user may not enter */
	GrantedRepository enterable(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = usable(user, repository, segments);
		if (!granted.mayEnter(segments)) {
			throw new NotVisibleException(repository, segments);
		}
		return granted;
	}

	private GrantedRepository usable(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = GrantedRepository.find(registry, repository, user)
				.orElseThrow(() -> new NotVisibleException(repository, segments));
		if (granted.hasProblems()) {
			throw new MisconfiguredException(repository);
		}
		return granted;
	}

	/**
	 * Whether the user may write at this path, before anything is read: an upload already known to be too large
	 * must still get "not found" where the user may not write, not "too large" (D2).
	 */
	public void checkWritable(final String user, final String repository, final List<String> segments) {
		writable(user, repository, segments);
	}

	/** Only inside a granted folder, never hidden; everything else is the same "not found" (D2, D4). */
	private GrantedRepository writable(final String user, final String repository, final List<String> segments) {
		final GrantedRepository granted = usable(user, repository, segments);
		checkChangeable(granted, repository, segments, granted.realSegments(segments));
		return granted;
	}

	private static void checkChangeable(final GrantedRepository granted, final String repository,
			final List<String> requested, final List<String> real) {
		if (!granted.mayChange(requested, real)) {
			throw new NotVisibleException(repository, requested);
		}
	}
}
