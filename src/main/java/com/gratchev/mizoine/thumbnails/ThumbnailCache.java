package com.gratchev.mizoine.thumbnails;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.files.PathSegments;
import com.gratchev.mizoine.search.ApiCode;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Step 100 (D137): the thumbnails on disk, a cache outside the repositories: deleting it is always safe. Laid out by
 * repository and the file's real path, readable by eye: {@code <dir>/<repository>/<path of the file>/.1.jpg}, …, and
 * {@code .pages.json} with the version of the file they were made from. The cache's own names start with a dot, as no
 * name in a repository does (D3), so a folder of the same name as a file once was never clashes with them.
 * <p>
 * f21 step 2 (D4): each page's large image beside its thumbnail ({@code .1.large.jpg}), made with it; the description
 * says so, and pages made before without them count as out of date.
 */
public class ThumbnailCache {

	/** What is known about a file's thumbnails, without reading the file. */
	@Schema(description = "State of a file's thumbnails")
	public enum State implements ApiCode {
		/** None made yet. */
		MISSING,
		/** Made from the file as it is. */
		READY,
		/** Made from an earlier version of the file: shown until made again. */
		OUT_OF_DATE,
		/** Could not be made from this version of the file; the reason is given. */
		FAILED
	}

	/** The two images of a page (f21). */
	public enum Size {
		/** The thumbnail (D134). */
		THUMBNAIL(".jpg"),
		/** The large image for the lightbox (f21 D2). */
		LARGE(".large.jpg");

		private final String ending;

		Size(final String ending) {
			this.ending = ending;
		}

		String name(final int page) {
			return "." + page + ending;
		}
	}

	/** @param page from 1 */
	@Schema(description = "One page's thumbnail: its number and size in pixels")
	public record Page(int page, int width, int height) {
	}

	/**
	 * @param total the pages of the document; more than {@code pages} when only the first ones are made (D138)
	 * @param reason why they could not be made ({@code FAILED})
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Pages(State state, List<Page> pages, int total, String reason) {

		static final Pages MISSING = new Pages(State.MISSING, List.of(), 0, null);
	}

	/**
	 * The description on disk.
	 *
	 * @param version the file's {@link FileVersion#etag()} when they were made
	 * @param large whether each page's large image was made with it (f21); missing in descriptions made before
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	record Description(String version, List<Page> pages, int total, String failed, Boolean large) {
	}

	/**
	 * Step 106: how much space a repository's thumbnails take.
	 *
	 * @param files the files with thumbnails (or a failure) kept
	 * @param unused of those, the ones whose file is gone
	 */
	@Schema(description = "The space a repository's thumbnails take")
	public record Usage(@Schema(description = "Bytes") long bytes,
			@Schema(description = "Files with thumbnails kept") int files,
			@Schema(description = "Of those, the ones whose file is gone (moved, renamed or deleted)") int unused) {
	}

	private static final String DESCRIPTION = ".pages.json";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final Path dir;

	public ThumbnailCache(final Path dir) {
		this.dir = dir.toAbsolutePath().normalize();
	}

	/** Whether the cache lies in this folder or is it: then it must not be used for that folder's files. */
	public boolean isInside(final Path folder) {
		return dir.startsWith(folder.toAbsolutePath().normalize());
	}

	/** @param file the file's real path below the repository's root, as segments */
	public Pages pages(final String repository, final List<String> file, final FileVersion version) {
		return description(folder(repository, file)).map(known -> pages(known, version)).orElse(Pages.MISSING);
	}

	private static Pages pages(final Description known, final FileVersion version) {
		if (known.failed() != null && known.version().equals(version.etag())) {
			return new Pages(State.FAILED, known.pages(), known.total(), known.failed());
		}
		// a changed file, or pages made before the large images (f21): made again, shown meanwhile
		final boolean ready = known.version().equals(version.etag()) && Boolean.TRUE.equals(known.large());
		return new Pages(ready ? State.READY : State.OUT_OF_DATE, known.pages(), known.total(), null);
	}

	/** An image of a page, if made (a failure or fewer pages made since removed the images). */
	public Optional<Path> image(final String repository, final List<String> file, final int page, final Size size) {
		final Path folder = folder(repository, file);
		return description(folder).map(known -> folder.resolve(size.name(page))).filter(Files::isRegularFile);
	}

	/** Keeps the pages made from this version of the file, each with its large image, instead of any made before. */
	public void store(final String repository, final List<String> file, final FileVersion version,
			final List<ThumbnailMaker.PageImages> drawn, final int total) throws IOException {
		final Path folder = folder(repository, file);
		Files.createDirectories(folder);
		removeImages(folder);
		for (int page = 1; page <= drawn.size(); page++) {
			Files.write(folder.resolve(Size.THUMBNAIL.name(page)), drawn.get(page - 1).thumbnail().jpeg());
			Files.write(folder.resolve(Size.LARGE.name(page)), drawn.get(page - 1).large().jpeg());
		}
		final List<Page> pages = IntStream.rangeClosed(1, drawn.size())
				.mapToObj(page -> new Page(page, drawn.get(page - 1).thumbnail().width(),
						drawn.get(page - 1).thumbnail().height()))
				.toList();
		describe(folder, new Description(version.etag(), pages, total, null, true));
	}

	/** Keeps that this version of the file failed, and why; the pages made before are removed. */
	public void fail(final String repository, final List<String> file, final FileVersion version, final String reason)
			throws IOException {
		final Path folder = folder(repository, file);
		Files.createDirectories(folder);
		removeImages(folder);
		describe(folder, new Description(version.etag(), List.of(), 0, reason, null));
	}

	/** @param exists whether a file, by its real path below the root, is still there */
	public Usage usage(final String repository, final Predicate<List<String>> exists) throws IOException {
		final Path base = dir.resolve(plain(repository));
		if (!Files.isDirectory(base)) {
			return new Usage(0, 0, 0);
		}
		long bytes = 0;
		final List<Path> described = new ArrayList<>();
		try (Stream<Path> all = Files.walk(base)) {
			for (final Path file : all.filter(Files::isRegularFile).toList()) {
				bytes += Files.size(file);
				if (DESCRIPTION.equals(file.getFileName().toString())) {
					described.add(file.getParent());
				}
			}
		}
		final long unused = described.stream().filter(folder -> !exists.test(PathSegments.below(base, folder))).count();
		return new Usage(bytes, described.size(), (int) unused);
	}

	/**
	 * Step 106: removes the thumbnails of files that are gone, and the folders left empty.
	 *
	 * @return how many files' thumbnails were removed
	 */
	public int removeUnused(final String repository, final Predicate<List<String>> exists) throws IOException {
		final Path base = dir.resolve(plain(repository));
		if (!Files.isDirectory(base)) {
			return 0;
		}
		final List<Path> unused;
		try (Stream<Path> all = Files.walk(base)) {
			unused = all.filter(file -> DESCRIPTION.equals(file.getFileName().toString())).map(Path::getParent)
					.filter(folder -> !exists.test(PathSegments.below(base, folder))).toList();
		}
		for (final Path folder : unused) {
			removeOwn(folder);
			removeEmpty(folder, base);
		}
		return unused.size();
	}

	/** The cache's own files of one file: those starting with a dot; a folder's thumbnails inside stay. */
	private static void removeOwn(final Path folder) throws IOException {
		try (Stream<Path> files = Files.list(folder)) {
			for (final Path own : files.filter(path -> path.getFileName().toString().startsWith(".")).toList()) {
				Files.delete(own);
			}
		}
	}

	private static void removeEmpty(final Path folder, final Path base) throws IOException {
		Path current = folder;
		try {
			while (!current.equals(base)) {
				Files.delete(current);
				current = current.getParent();
			}
		} catch (final DirectoryNotEmptyException e) {
			// in use further up: it stays
		}
	}

	private Optional<Description> description(final Path folder) {
		final Path file = folder.resolve(DESCRIPTION);
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}
		try {
			return Optional.of(JSON.readValue(file.toFile(), Description.class));
		} catch (final JacksonException e) {
			return Optional.empty();
		}
	}

	/** Written beside and moved in place, so a reader sees the old or the new description, never a part. */
	private static void describe(final Path folder, final Description description) throws IOException {
		final Path written = folder.resolve(DESCRIPTION + ".new");
		Files.writeString(written, JSON.writeValueAsString(description));
		Files.move(written, folder.resolve(DESCRIPTION), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static void removeImages(final Path folder) throws IOException {
		try (Stream<Path> files = Files.list(folder)) {
			for (final Path image : files.filter(path -> path.getFileName().toString().matches("\\.\\d+(\\.large)?\\.jpg")).toList()) {
				Files.delete(image);
			}
		}
	}

	/** The cache's folder of a file; only plain names, so nothing outside the cache can be reached. */
	private Path folder(final String repository, final List<String> file) {
		if (file.isEmpty()) {
			throw new IllegalArgumentException("no file named");
		}
		Path folder = dir.resolve(plain(repository));
		for (final String name : file) {
			folder = folder.resolve(plain(name));
		}
		return folder;
	}

	private static String plain(final String name) {
		if (name.isEmpty() || name.startsWith(".") || name.contains("/") || name.contains("\\")) {
			throw new IllegalArgumentException("not a plain name: " + name);
		}
		return name;
	}
}
