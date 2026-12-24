package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.repositories.RepositoryFiles.below;
import static com.gratchev.mizoine.repositories.RepositoryFiles.child;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.repositories.FolderListing;
import com.gratchev.mizoine.repositories.RepositoryChange;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.repositories.RepositoryFiles.RealFile;
import com.gratchev.mizoine.repositories.ShownFolders;
import com.gratchev.mizoine.tags.TagsFile;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.Page;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.Pages;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.State;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Steps 99–106: the thumbnails of pictures and PDFs, what a user may see of them and what a job makes. Access as for
 * the file, checked on every request and again for each file of a job (D2, D132). A layer on top of the files: they
 * know nothing of it, and without it nothing else changes (BACKLOG §3).
 */
public class Thumbnails {

	private static final Logger log = LoggerFactory.getLogger(Thumbnails.class);

	/** Pictures that Java reads itself (step 99); WebP, HEIC and SVG keep their icon. */
	private static final Set<String> PICTURES = Set.of("jpg", "jpeg", "png", "gif", "bmp", "tif", "tiff");

	/** What a file's thumbnails are made from. */
	enum Kind {
		PICTURE, DOCUMENT
	}

	@Schema(description = "One page's thumbnail")
	public record PageImage(@Schema(description = "From 1") int page,
			@Schema(description = "The image's address") String image,
			@Schema(description = "Width in pixels") int width,
			@Schema(description = "Height in pixels") int height,
			@Schema(description = "The address of the page's large image, at most 1600 pixels on its longer side, to "
					+ "show the page about as large as the window") String large) {
	}

	@Schema(description = "The thumbnails of a file: a picture has one page, a PDF one per page up to a limit")
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record FileThumbnails(
			@Schema(description = "missing: none made yet; ready; out-of-date: made from an earlier version of the "
					+ "file, shown until made again; failed: could not be made, see reason") State state,
			@Schema(description = "The pages made, in order") List<PageImage> pages,
			@Schema(description = "The pages of the document; more than those made when only the first ones are")
			int total,
			@Schema(description = "Why they could not be made") String reason) {

		/** Out of date or missing: a job would make them. */
		public boolean wanted() {
			return state == State.MISSING || state == State.OUT_OF_DATE;
		}

		/** Step 103: what the page says about them; nothing when all pages are there. */
		public String words() {
			return switch (state) {
				case MISSING -> "No preview yet.";
				case OUT_OF_DATE -> "Preview out of date.";
				case FAILED -> "No preview: " + reason + ".";
				case READY -> total > pages.size() ? "The first " + pages.size() + " of " + total + " pages." : null;
			};
		}
	}

	@Schema(description = "The previews of a folder's page")
	public record FolderThumbnails(
			@Schema(description = "Its pictures and PDFs, by name") Map<String, FileThumbnails> files,
			@Schema(description = "Its subfolders of only pictures, each shown as one document: their pictures by "
					+ "name, in order; one below subfolders with nothing else in them by its path, as projects/scans")
			Map<String, Map<String, FileThumbnails>> folders) {

		/** Whether a job would make anything here. */
		public boolean wanted() {
			return Stream.concat(files.values().stream(), folders.values().stream().flatMap(folder -> folder.values().stream()))
					.anyMatch(FileThumbnails::wanted);
		}
	}

	/** An image to send, with its version for the browser's cache. */
	public record Image(Path path, String etag) {
	}

	/** What a job does with an item. */
	enum Work {
		/** Makes a file's thumbnails. */
		THUMBNAILS,
		/** f28 step 4: adds the facts of an unpacked folder to its {@code meta.yaml}. */
		FACTS
	}

	/** One file or folder of a job: its place below the repository, its name as the job reports it, and the work. */
	record Item(List<String> segments, String name, Work work) {

		Item(final List<String> segments, final String name) {
			this(segments, name, Work.THUMBNAILS);
		}
	}

	private final RepositoryFiles files;
	private final ShownFolders shownFolders;
	private final ThumbnailCache cache;
	private final ThumbnailMaker maker;
	private final long maxFileSize;

	public Thumbnails(final RepositoryFiles files, final ShownFolders shownFolders, final ThumbnailCache cache,
			final ThumbnailMaker maker, final long maxFileSize) {
		this.files = files;
		this.shownFolders = shownFolders;
		this.cache = cache;
		this.maker = maker;
		this.maxFileSize = maxFileSize;
	}

	/** By its name's extension: the pictures of {@link #PICTURES} and PDFs; anything else has none. */
	static Optional<Kind> kind(final String name) {
		final String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		if (PICTURES.contains(extension)) {
			return Optional.of(Kind.PICTURE);
		}
		return "pdf".equals(extension) ? Optional.of(Kind.DOCUMENT) : Optional.empty();
	}

	/** @throws NotVisibleException also for a file of a kind without thumbnails */
	public FileThumbnails file(final String user, final String repository, final List<String> segments) {
		final RealFile real = thumbnailed(user, repository, segments);
		final FileVersion version = FileVersion.of(real.path()).orElseThrow(() -> notVisible(repository, segments));
		final Pages pages = cache.pages(repository, real.segments(), version);
		return new FileThumbnails(pages.state(), pages.pages().stream().map(page -> image(repository, segments, page)).toList(),
				pages.total(), pages.reason());
	}

	private static PageImage image(final String repository, final List<String> segments, final Page page) {
		final List<String> address = Stream.concat(Stream.of(".thumbnail", Integer.toString(page.page())), segments.stream()).toList();
		final String image = RepositoryFiles.url(repository, address, false);
		// f21 (D3): the large image at the thumbnail's address
		return new PageImage(page.page(), image, page.width(), page.height(), image + "?size=large");
	}

	/**
	 * All previews of a folder's page: its pictures and PDFs, and its subfolders of only pictures (D140), by their
	 * paths (f30).
	 */
	public FolderThumbnails folder(final String user, final String repository, final List<String> folder) {
		final FolderListing listing = files.listFolder(user, repository, folder);
		final Map<String, FileThumbnails> own = new LinkedHashMap<>();
		for (final String name : thumbnailed(listing.files())) {
			visibleFile(user, repository, child(folder, name)).ifPresent(thumbnails -> own.put(name, thumbnails));
		}
		final Map<String, Map<String, FileThumbnails>> folders = new LinkedHashMap<>();
		for (final List<String> shown : shownFolders.in(user, repository, folder)) {
			final String path = String.join("/", shown);
			pictureFolder(user, repository, below(folder, path)).ifPresent(pictures -> folders.put(path, pictures));
		}
		return new FolderThumbnails(own, folders);
	}

	private Optional<FileThumbnails> visibleFile(final String user, final String repository, final List<String> segments) {
		try {
			return Optional.of(file(user, repository, segments));
		} catch (final NotVisibleException e) {
			return Optional.empty();
		}
	}

	/**
	 * D140: only pictures (besides {@code .tags} and, f28, {@code meta.yaml}), at least one, no subfolders; a README makes
	 * it an ordinary folder.
	 */
	private Optional<Map<String, FileThumbnails>> pictureFolder(final String user, final String repository,
			final List<String> folder) {
		final Optional<List<String>> onlyPictures;
		try {
			onlyPictures = files.filesIfAll(user, repository, folder, name -> isOfFolder(name)
					|| kind(name).filter(Kind.PICTURE::equals).isPresent());
		} catch (final NotVisibleException e) {
			return Optional.empty();
		}
		final List<String> content = onlyPictures.orElse(List.of()).stream().filter(name -> !isOfFolder(name)).toList();
		if (content.isEmpty()) {
			return Optional.empty();
		}
		final Map<String, FileThumbnails> pictures = new LinkedHashMap<>();
		for (final String name : content) {
			visibleFile(user, repository, child(folder, name)).ifPresent(thumbnails -> pictures.put(name, thumbnails));
		}
		return Optional.of(pictures);
	}

	/** A folder's own tags and facts, no content of it. */
	private static boolean isOfFolder(final String name) {
		return TagsFile.NAME.equals(name) || MetaFile.NAME.equals(name);
	}

	/** An image of a page (its thumbnail, or its large image, f21), if made from the file and not failed since. */
	public Optional<Image> image(final String user, final String repository, final int page, final List<String> segments,
			final ThumbnailCache.Size size) {
		final RealFile real = thumbnailed(user, repository, segments);
		return cache.image(repository, real.segments(), page, size)
				.flatMap(path -> FileVersion.of(path).map(version -> new Image(path, version.etag())));
	}

	/**
	 * What a job for this file or folder makes: the file; or what the folder's page shows (its pictures and PDFs, and
	 * the pictures of its picture folders), nothing deeper than what is shown there (f30).
	 *
	 * @throws NotVisibleException as for reading them
	 */
	List<Item> items(final String user, final String repository, final List<String> segments, final boolean folder) {
		if (!folder) {
			thumbnailed(user, repository, segments);
			return List.of(new Item(segments, segments.getLast()));
		}
		final FolderThumbnails previews = folder(user, repository, segments);
		final List<Item> items = new ArrayList<>();
		previews.files().keySet().forEach(name -> items.add(new Item(child(segments, name), name)));
		previews.folders().forEach((name, pictures) -> pictures.keySet()
				.forEach(picture -> items.add(new Item(child(below(segments, name), picture), name + "/" + picture))));
		return items;
	}

	/**
	 * Makes a file's thumbnails, with the access of the user who asked, checked again now (D132); unless they are
	 * ready, or failed for this version already.
	 *
	 * @return whether the file has its thumbnails now
	 */
	boolean make(final String user, final String repository, final List<String> segments) {
		final RealFile real;
		try {
			real = thumbnailed(user, repository, segments);
		} catch (final NotVisibleException e) {
			return false;
		}
		return make(repository, real);
	}

	/**
	 * Step 104 (D141): the file Mizoine just wrote, if it is a picture or PDF that is there (a change is also either
	 * side of a move, or a delete). Its access was checked by that write.
	 */
	Optional<RealFile> written(final RepositoryChange change) {
		if (change.path().isEmpty() || kind(change.path().getLast()).isEmpty()) {
			return Optional.empty();
		}
		final Path path = change.root().resolve(String.join("/", change.path()));
		return Files.isRegularFile(path) ? Optional.of(new RealFile(change.root(), change.path(), path)) : Optional.empty();
	}

	/**
	 * Makes a file's thumbnails, its access already checked (step 104: Mizoine's own write of it), and its kind a
	 * picture or PDF; a file gone meanwhile has none.
	 */
	boolean make(final String repository, final RealFile real) {
		return FileVersion.of(real.path()).map(version -> make(repository, real, version)).orElse(false);
	}

	/** Made from this version unless already made or failed: whether it has its thumbnails now. */
	private boolean make(final String repository, final RealFile real, final FileVersion version) {
		final State state = cache.pages(repository, real.segments(), version).state();
		if (state == State.READY || state == State.FAILED) {
			return state == State.READY;
		}
		try {
			checkMayMake(real, version);
			store(repository, real, version, kind(real.path().getFileName().toString()).orElseThrow());
			return true;
		} catch (final ThumbnailException e) {
			failed(repository, real, version, e.getMessage());
			return false;
		} catch (final IOException e) {
			log.error("Thumbnails of {} {} could not be kept: {}", repository, String.join("/", real.segments()), e.toString());
			return false;
		}
	}

	/** D138, step 100: not over the size limit, and never into the repository (wrongly set, the folder may be in it). */
	private void checkMayMake(final RealFile real, final FileVersion version) throws ThumbnailException {
		if (isCacheInside(real.root())) {
			throw new ThumbnailException("the thumbnails folder lies inside this repository: none are made");
		}
		if (version.size() > maxFileSize) {
			throw new ThumbnailException("too large");
		}
	}

	private void store(final String repository, final RealFile real, final FileVersion version, final Kind kind)
			throws ThumbnailException, IOException {
		if (kind == Kind.PICTURE) {
			cache.store(repository, real.segments(), version, List.of(maker.picture(real.path())), 1);
		} else {
			final ThumbnailMaker.Document document = maker.document(real.path());
			cache.store(repository, real.segments(), version, document.pages(), document.total());
		}
	}

	private void failed(final String repository, final RealFile real, final FileVersion version, final String reason) {
		log.info("No thumbnails of {} {}: {}", repository, String.join("/", real.segments()), reason);
		try {
			cache.fail(repository, real.segments(), version, reason);
		} catch (final IOException e) {
			log.error("Thumbnails of {} {} could not be kept: {}", repository, String.join("/", real.segments()), e.toString());
		}
	}

	private boolean isCacheInside(final Path root) {
		try {
			return cache.isInside(root.toRealPath());
		} catch (final IOException e) {
			return cache.isInside(root);
		}
	}

	/** Step 106: what removing the unused did, and the space taken afterwards. */
	@Schema(description = "Thumbnails removed, and the space taken afterwards")
	public record Cleanup(@Schema(description = "Files whose thumbnails were removed") int removed,
			ThumbnailCache.Usage usage) {
	}

	/**
	 * Step 106: the space a repository's thumbnails take; for users with the whole repository (as reindexing, D56).
	 *
	 * @throws NotVisibleException for everyone else
	 */
	public ThumbnailCache.Usage usage(final String user, final String repository) {
		final Path root = files.wholeSearchArea(user, repository).root();
		try {
			return cache.usage(repository, file -> Files.isRegularFile(root.resolve(String.join("/", file))));
		} catch (final IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Step 106: removes the thumbnails of files that are gone (moved, renamed or deleted). */
	public Cleanup removeUnused(final String user, final String repository) {
		final Path root = files.wholeSearchArea(user, repository).root();
		try {
			final int removed = cache.removeUnused(repository, file -> Files.isRegularFile(root.resolve(String.join("/", file))));
			return new Cleanup(removed, usage(user, repository));
		} catch (final IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** A file of a kind with thumbnails that the user may read. */
	private RealFile thumbnailed(final String user, final String repository, final List<String> segments) {
		if (segments.isEmpty() || kind(segments.getLast()).isEmpty()) {
			throw notVisible(repository, segments);
		}
		return files.realFile(user, repository, segments);
	}

	private static List<String> thumbnailed(final List<String> names) {
		return names.stream().filter(name -> kind(name).isPresent()).toList();
	}

	private static NotVisibleException notVisible(final String repository, final List<String> segments) {
		return RepositoryFiles.notVisible(repository, segments);
	}
}
