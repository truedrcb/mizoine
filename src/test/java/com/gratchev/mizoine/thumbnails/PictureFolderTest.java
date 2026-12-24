package com.gratchev.mizoine.thumbnails;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;
import com.gratchev.mizoine.repositories.ShownFolders;

/**
 * D140: which subfolders are shown as one document: those of only pictures, by what the user may see in them. Only names
 * count here, so the files are no real pictures.
 */
class PictureFolderTest {

	private final Path root;
	private final Thumbnails thumbnails;

	PictureFolderTest(@TempDir final Path base) throws IOException {
		this.root = Files.createDirectories(base.resolve("notes")).toRealPath();
		Files.writeString(base.resolve("outside.txt"), "x");
		Files.writeString(base.resolve("notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/letter/deep\"]\n");
		final RepositoryFiles files = new RepositoryFiles(
				new RepositoryRegistry(base, new RepositoryFileParser(), user -> true, null), new RepositoryWriter());
		this.thumbnails = new Thumbnails(files, new ShownFolders(files, new Inbox(files, "inbox")),
				new ThumbnailCache(base.resolve("cache")), ThumbnailMaker.STANDARD, 1000);
	}

	private void letter(final String... names) throws IOException {
		for (final String name : names) {
			Files.createDirectories(root.resolve("letter/" + name).getParent());
			Files.writeString(root.resolve("letter/" + name), "x");
		}
	}

	private Map<String, Map<String, Thumbnails.FileThumbnails>> folders(final String user) {
		return thumbnails.folder(user, "notes", List.of()).folders();
	}

	@Test
	void onlyPicturesBesideTagsAndFactsInTheOrderOfTheirNames() throws IOException {
		letter("2.PNG", "1.jpg", "3.gif", ".tags", "meta.yaml");

		assertThat(folders("alice")).containsOnlyKeys("letter");
		assertThat(folders("alice").get("letter").keySet()).containsExactly("1.jpg", "2.PNG", "3.gif");
	}

	@Test
	void anyOtherFileMakesItAnOrdinaryFolder() throws IOException {
		letter("1.jpg", "README.md");
		assertThat(folders("alice")).isEmpty();
	}

	@Test
	void aPdfMakesItAnOrdinaryFolder() throws IOException {
		letter("1.jpg", "2.pdf");
		assertThat(folders("alice")).isEmpty();
	}

	@Test
	void aSubfolderMakesItAnOrdinaryFolder() throws IOException {
		letter("1.jpg", "deep/2.jpg");
		assertThat(folders("alice")).isEmpty();
	}

	@Test
	void tagsAndFactsAloneAreNoPictures() throws IOException {
		letter(".tags", "meta.yaml");
		assertThat(folders("alice")).isEmpty();
	}

	@Test
	void whatNobodyMaySeeDoesNotCount() throws IOException {
		letter("1.jpg", ".hidden", "50%.txt", ".git/config");
		Files.createSymbolicLink(root.resolve("letter/leak.txt"), root.resolveSibling("outside.txt"));
		Files.createSymbolicLink(root.resolve("letter/gone.txt"), root.resolve("nowhere"));

		assertThat(folders("alice").get("letter").keySet()).containsExactly("1.jpg");
	}

	@Test
	void aLinkToAPictureCounts() throws IOException {
		letter("1.jpg");
		Files.writeString(root.resolve("photo.jpg"), "x");
		Files.createSymbolicLink(root.resolve("letter/2.jpg"), root.resolve("photo.jpg"));

		assertThat(folders("alice").get("letter").keySet()).containsExactly("1.jpg", "2.jpg");
	}

	@Test
	void aFolderOnTheWayToAGrantShowsNothing() throws IOException {
		letter("1.jpg", "deep/2.jpg");

		// bob sees the way as one path (f30), and in it the pictures of the granted folder only
		assertThat(folders("bob")).containsOnlyKeys("letter/deep");
	}
}
