package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.repositories.RepositoryFiles.RealFile;
import com.gratchev.mizoine.thumbnails.ThumbnailCache.State;

/**
 * Steps 100 and 102 (D138): files over the size limit get no thumbnails, and none are made into a repository, which
 * the thumbnails folder must never be inside. Both say why on the file's preview.
 */
@SpringBootTest
class ThumbnailLimitsTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes")
			.folder("holder")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n")
			.repository("holder", "path: holder\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.max-file-size", () -> "1KB");
		// set wrongly: inside the repository "holder"
		registry.add("mizoine.thumbnails.dir", () -> REPOSITORIES.path("holder/thumbnails").toString());
	}

	@BeforeAll
	static void files() throws IOException {
		Files.write(REPOSITORIES.path("notes/small.jpg"), encode(marked(10, 10), "jpg"));
		Files.write(REPOSITORIES.path("notes/large.png"), encode(marked(400, 400), "png"));
		// a picture with zeros after its end, which readers ignore: exactly the limit
		Files.write(REPOSITORIES.path("notes/exact.png"), Arrays.copyOf(encode(marked(10, 10), "png"), 1024));
		Files.write(REPOSITORIES.path("holder/photo.jpg"), encode(marked(10, 10), "jpg"));
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final Thumbnails thumbnails;

	ThumbnailLimitsTest(@Autowired final Thumbnails thumbnails) {
		this.thumbnails = thumbnails;
	}

	@Test
	void aFileOverTheSizeLimitHasNone() throws IOException {
		assertThat(Files.size(REPOSITORIES.path("notes/large.png"))).isGreaterThan(1024);

		assertThat(thumbnails.make(ARTEM, "notes", List.of("small.jpg"))).isTrue();
		assertThat(thumbnails.make(ARTEM, "notes", List.of("large.png"))).isFalse();

		final Thumbnails.FileThumbnails large = thumbnails.file(ARTEM, "notes", List.of("large.png"));
		assertThat(large.state()).isEqualTo(State.FAILED);
		assertThat(large.reason()).isEqualTo("too large");
		assertThat(thumbnails.make(ARTEM, "notes", List.of("exact.png"))).as("exactly the limit").isTrue();
	}

	/**
	 * Made or failed: not again for the same version of the file (its size and last change), the answer as the first
	 * time. Here the content changes behind the version's back: the thumbnail stays the one made first.
	 */
	@Test
	void aFileIsMadeOnlyOnce() throws IOException {
		final Path twice = REPOSITORIES.path("notes/twice.png");
		Files.write(twice, Arrays.copyOf(encode(marked(10, 10), "png"), 1000));
		Files.write(REPOSITORIES.path("notes/twice-large.png"), encode(marked(400, 400), "png"));
		assertThat(thumbnails.make(ARTEM, "notes", List.of("twice.png"))).isTrue();
		assertThat(thumbnails.make(ARTEM, "notes", List.of("twice-large.png"))).isFalse();
		final Path image = REPOSITORIES.path("holder/thumbnails/notes/twice.png/.1.jpg");
		final byte[] first = Files.readAllBytes(image);
		final FileTime changed = Files.getLastModifiedTime(twice);

		Files.write(twice, Arrays.copyOf(encode(marked(20, 10), "png"), 1000));
		Files.setLastModifiedTime(twice, changed);

		assertThat(thumbnails.make(ARTEM, "notes", List.of("twice.png"))).isTrue();
		assertThat(thumbnails.make(ARTEM, "notes", List.of("twice-large.png"))).isFalse();
		assertThat(Files.readAllBytes(image)).isEqualTo(first);
	}

	@Test
	void aFileThatIsNotThereHasNone() {
		assertThat(thumbnails.make(ARTEM, "notes", List.of("gone.jpg"))).isFalse();
		// gone between its check and its making
		final Path root = REPOSITORIES.path("notes");
		assertThat(thumbnails.make("notes", new RealFile(root, List.of("gone.jpg"), root.resolve("gone.jpg")))).isFalse();
	}

	@Test
	void noneAreMadeIntoTheRepositoryThatHoldsTheThumbnailsFolder() {
		assertThat(thumbnails.make(ARTEM, "holder", List.of("photo.jpg"))).isFalse();

		assertThat(thumbnails.file(ARTEM, "holder", List.of("photo.jpg")).reason())
				.isEqualTo("the thumbnails folder lies inside this repository: none are made");
	}
}
