package com.gratchev.mizoine.thumbnails;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.Page;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.Pages;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.State;

/**
 * Step 100 (D137): the thumbnails on disk, outside the repositories, by repository and the file's real path, with
 * the version of the file they were made from: missing, ready, out of date (found by comparing, without reading the
 * file), failed with its reason.
 */
class ThumbnailCacheTest {

	private static final FileVersion VERSION = new FileVersion(1234, FileTime.from(Instant.parse("2026-12-02T10:00:00Z")));
	private static final FileVersion CHANGED = new FileVersion(1300, FileTime.from(Instant.parse("2026-12-02T11:00:00Z")));
	private static final List<String> LETTER = List.of("letters", "letter.pdf");

	private final Path dir;
	private final ThumbnailCache cache;

	ThumbnailCacheTest(@TempDir final Path dir) {
		this.dir = dir;
		this.cache = new ThumbnailCache(dir);
	}

	private static Thumbnail thumbnail(final int width, final int height) {
		return new Thumbnail(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) width}, width, height);
	}

	/** A page's thumbnail of this size, and its large image (f21), five times larger, its last byte one more. */
	private static ThumbnailMaker.PageImages drawn(final int width, final int height) {
		return new ThumbnailMaker.PageImages(thumbnail(width, height),
				new Thumbnail(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) (width + 1)}, width * 5, height * 5));
	}

	@Test
	void nothingMadeIsMissing() {
		final Pages pages = cache.pages("notes", LETTER, VERSION);

		assertThat(pages.state()).isEqualTo(State.MISSING);
		assertThat(pages.pages()).isEmpty();
		assertThat(cache.image("notes", LETTER, 1, ThumbnailCache.Size.THUMBNAIL)).isEmpty();
	}

	@Test
	void madePagesAreReadyWithTheirSizes() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320), drawn(453, 320)), 7);

		final Pages pages = cache.pages("notes", LETTER, VERSION);
		assertThat(pages.state()).isEqualTo(State.READY);
		assertThat(pages.pages()).containsExactly(new Page(1, 226, 320), new Page(2, 453, 320));
		assertThat(pages.total()).isEqualTo(7);
		assertThat(pages.reason()).isNull();
		assertThat(Files.readAllBytes(cache.image("notes", LETTER, 2, ThumbnailCache.Size.THUMBNAIL).orElseThrow())).containsExactly(0xFF, 0xD8, 453 & 0xFF);
		assertThat(cache.image("notes", LETTER, 3, ThumbnailCache.Size.THUMBNAIL)).isEmpty();
		assertThat(cache.image("notes", LETTER, 0, ThumbnailCache.Size.THUMBNAIL)).isEmpty();
		// readable by eye: by repository and path; the cache's own names start with a dot, as no name in a repository
		assertThat(dir.resolve("notes/letters/letter.pdf/.pages.json")).isRegularFile();
		assertThat(dir.resolve("notes/letters/letter.pdf/.1.jpg")).isRegularFile();
	}

	@Test
	void aChangedFileIsOutOfDateAndKeepsItsOldPagesMeanwhile() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320)), 1);

		final Pages pages = cache.pages("notes", LETTER, CHANGED);
		assertThat(pages.state()).isEqualTo(State.OUT_OF_DATE);
		assertThat(pages.pages()).containsExactly(new Page(1, 226, 320));
	}

	@Test
	void makingAgainReplacesThePagesAlsoWhenThereAreFewer() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320), drawn(226, 320)), 2);

		cache.store("notes", LETTER, CHANGED, List.of(drawn(100, 320)), 1);

		assertThat(cache.pages("notes", LETTER, CHANGED).pages()).containsExactly(new Page(1, 100, 320));
		assertThat(cache.image("notes", LETTER, 2, ThumbnailCache.Size.THUMBNAIL)).isEmpty();
		assertThat(dir.resolve("notes/letters/letter.pdf/.2.jpg")).doesNotExist();
		assertThat(dir.resolve("notes/letters/letter.pdf/.2.large.jpg")).doesNotExist();
	}

	/** f21 step 2 (D4): each page's large image beside its thumbnail, made with it. */
	@Test
	void eachPageHasItsLargeImageBeside() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320), drawn(453, 320)), 2);

		assertThat(Files.readAllBytes(cache.image("notes", LETTER, 2, ThumbnailCache.Size.LARGE).orElseThrow()))
				.containsExactly(0xFF, 0xD8, 454 & 0xFF);
		assertThat(Files.readAllBytes(cache.image("notes", LETTER, 2, ThumbnailCache.Size.THUMBNAIL).orElseThrow()))
				.containsExactly(0xFF, 0xD8, 453 & 0xFF);
		assertThat(cache.image("notes", LETTER, 3, ThumbnailCache.Size.LARGE)).isEmpty();
		assertThat(dir.resolve("notes/letters/letter.pdf/.1.large.jpg")).isRegularFile();
	}

	/** f21 step 2: thumbnails made before the large images: out of date, so Update previews makes them; shown meanwhile. */
	@Test
	void pagesMadeWithoutLargeImagesAreOutOfDate() throws Exception {
		final Path folder = Files.createDirectories(dir.resolve("notes/letters/letter.pdf"));
		Files.write(folder.resolve(".1.jpg"), new byte[] {(byte) 0xFF, (byte) 0xD8});
		Files.writeString(folder.resolve(".pages.json"), "{\"version\":\"" + VERSION.etag().replace("\"", "\\\"")
				+ "\",\"pages\":[{\"page\":1,\"width\":226,\"height\":320}],\"total\":1}");

		final Pages pages = cache.pages("notes", LETTER, VERSION);
		assertThat(pages.state()).isEqualTo(State.OUT_OF_DATE);
		assertThat(pages.pages()).containsExactly(new Page(1, 226, 320));
		assertThat(cache.image("notes", LETTER, 1, ThumbnailCache.Size.THUMBNAIL)).isPresent();
		assertThat(cache.image("notes", LETTER, 1, ThumbnailCache.Size.LARGE)).isEmpty();
	}

	@Test
	void aFailureIsKeptWithItsReasonUntilTheFileChanges() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320)), 1);

		cache.fail("notes", LETTER, VERSION, "the PDF is encrypted");

		assertThat(cache.pages("notes", LETTER, VERSION)).isEqualTo(new Pages(State.FAILED, List.of(), 0, "the PDF is encrypted"));
		assertThat(cache.image("notes", LETTER, 1, ThumbnailCache.Size.THUMBNAIL)).isEmpty();
		// a new version may well work: try again
		assertThat(cache.pages("notes", LETTER, CHANGED)).isEqualTo(new Pages(State.OUT_OF_DATE, List.of(), 0, null));
	}

	@Test
	void aBrokenDescriptionCountsAsMissing() throws Exception {
		Files.createDirectories(dir.resolve("notes/letters/letter.pdf"));
		Files.writeString(dir.resolve("notes/letters/letter.pdf/.pages.json"), "{not json");

		assertThat(cache.pages("notes", LETTER, VERSION).state()).isEqualTo(State.MISSING);
	}

	@Test
	void aPathThatCouldLeaveTheCacheIsRefused() {
		for (final List<String> bad : List.of(List.of("..", "x.jpg"), List.of(".", "x.jpg"), List.of("", "x.jpg"),
				List.of(".hidden.jpg"), List.of("a/b.jpg"), List.<String>of())) {
			assertThatThrownBy(() -> cache.pages("notes", bad, VERSION)).as(bad.toString())
					.isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> cache.pages("..", LETTER, VERSION)).isInstanceOf(IllegalArgumentException.class);
	}

	/** Step 106: how much space a repository's thumbnails take, and those whose file is gone. */
	@Test
	void theUsageCountsFilesBytesAndThoseWhoseFileIsGone() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320), drawn(226, 320)), 2);
		cache.store("notes", List.of("gone.jpg"), VERSION, List.of(drawn(10, 10)), 1);
		cache.store("other", List.of("gone.jpg"), VERSION, List.of(drawn(10, 10)), 1);

		final ThumbnailCache.Usage usage = cache.usage("notes", file -> file.equals(LETTER));

		assertThat(usage.files()).isEqualTo(2);
		assertThat(usage.unused()).isEqualTo(1);
		assertThat(usage.bytes()).isEqualTo(Files.size(dir.resolve("notes/letters/letter.pdf/.pages.json"))
				+ Files.size(dir.resolve("notes/gone.jpg/.pages.json")) + 3 * 3 + 3 * 3);   // thumbnails and large images (f21)
		assertThat(cache.usage("unknown", file -> true)).isEqualTo(new ThumbnailCache.Usage(0, 0, 0));
	}

	@Test
	void removingTheUnusedKeepsTheOthersAndLeavesNoEmptyFolders() throws Exception {
		cache.store("notes", LETTER, VERSION, List.of(drawn(226, 320)), 1);
		cache.store("notes", List.of("old", "deep", "gone.jpg"), VERSION, List.of(drawn(10, 10)), 1);
		cache.fail("notes", List.of("old", "broken.pdf"), VERSION, "broken");

		assertThat(cache.removeUnused("notes", file -> file.equals(LETTER))).isEqualTo(2);

		assertThat(cache.pages("notes", LETTER, VERSION).state()).isEqualTo(State.READY);
		assertThat(dir.resolve("notes/old")).doesNotExist();
		assertThat(cache.usage("notes", file -> true)).satisfies(usage -> assertThat(usage.files()).isEqualTo(1));
		assertThat(cache.removeUnused("unknown", file -> false)).isZero();
	}

	/** A folder of a repository with the name of a file once thumbnailed keeps the thumbnails of its own files. */
	@Test
	void aFolderWhereAFileWasKeepsTheThumbnailsInside() throws Exception {
		cache.store("notes", List.of("x"), VERSION, List.of(drawn(10, 10)), 1);
		cache.store("notes", List.of("x", "inner.jpg"), VERSION, List.of(drawn(10, 10)), 1);

		assertThat(cache.removeUnused("notes", file -> file.equals(List.of("x", "inner.jpg")))).isEqualTo(1);

		assertThat(cache.pages("notes", List.of("x", "inner.jpg"), VERSION).state()).isEqualTo(State.READY);
		assertThat(cache.pages("notes", List.of("x"), VERSION).state()).isEqualTo(State.MISSING);
	}

	/** Checked where a job starts (the repositories can change while Mizoine runs): never into a repository. */
	@Test
	void theCacheKnowsWhetherItIsInsideAFolder(@TempDir final Path other) {
		assertThat(cache.isInside(dir)).isTrue();
		assertThat(cache.isInside(dir.getParent())).isTrue();
		assertThat(cache.isInside(other)).isFalse();
		assertThat(new ThumbnailCache(dir.resolve("thumbnails")).isInside(dir)).isTrue();
	}
}
