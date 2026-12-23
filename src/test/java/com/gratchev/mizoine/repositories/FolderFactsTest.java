package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.facts.Facts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.repositories.FolderFacts.Outcome;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;

/**
 * f28 step 1 (D4): facts added to a folder's {@code meta.yaml} through the one writer; only missing keys, never over a
 * key or a file that does not read as keys.
 * <ul>
 * <li>{@code notes}: alice everything; bob only {@code /other}</li>
 * </ul>
 */
class FolderFactsTest {

	private static final Facts CAMERA = Facts.builder().text("camera", "Pixel 9").text("lens", "wide").build();

	private final Path photos;
	private final List<RepositoryChange> changes = new ArrayList<>();
	private final FolderFacts facts;

	FolderFactsTest(@TempDir final Path base) throws IOException {
		this.photos = Files.createDirectories(base.resolve("repos/notes/photos"));
		Files.createDirectories(base.resolve("repos/notes/other"));
		Files.writeString(base.resolve("repos/notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/other\"]\n");
		this.facts = new FolderFacts(new RepositoryFiles(new RepositoryRegistry(base.resolve("repos"),
				new RepositoryFileParser(), user -> true, null), new RepositoryWriter(), changes::add));
	}

	private String meta() throws IOException {
		return Files.readString(photos.resolve(MetaFile.NAME), StandardCharsets.UTF_8);
	}

	@Test
	void aFolderWithoutTheFileGetsIt() throws IOException {
		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isEqualTo(new Outcome.Added());

		assertThat(meta()).isEqualTo("camera: Pixel 9\nlens: wide\n");
		assertThat(changes).extracting(RepositoryChange::path).contains(List.of("photos", MetaFile.NAME));
	}

	@Test
	void onlyMissingKeysAreAddedAndWhatIsThereStays() throws IOException {
		Files.writeString(photos.resolve(MetaFile.NAME), "# mine\ncamera: my old one\n");

		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isEqualTo(new Outcome.Added());

		assertThat(meta()).isEqualTo("# mine\ncamera: my old one\nlens: wide\n");
	}

	@Test
	void nothingNewLeavesTheFileUntouched() throws IOException {
		Files.writeString(photos.resolve(MetaFile.NAME), "camera: a\nlens: b\n");
		final FileVersion before = FileVersion.of(photos.resolve(MetaFile.NAME)).orElseThrow();

		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isEqualTo(new Outcome.Unchanged());

		assertThat(FileVersion.of(photos.resolve(MetaFile.NAME))).contains(before);
		assertThat(changes).isEmpty();
	}

	@Test
	void aFileThatIsNotKeysIsReportedAndLeftAlone() throws IOException {
		Files.writeString(photos.resolve(MetaFile.NAME), "- a list\n");

		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isInstanceOf(Outcome.Broken.class);

		assertThat(meta()).isEqualTo("- a list\n");
	}

	@Test
	void aFileThatIsNotTextIsLeftAlone() throws IOException {
		Files.write(photos.resolve(MetaFile.NAME), new byte[] { 0, 1, 2, (byte) 0xff });

		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isInstanceOf(Outcome.Broken.class);

		assertThat(Files.readAllBytes(photos.resolve(MetaFile.NAME))).containsExactly(0, 1, 2, 0xff);
	}

	@Test
	void aFolderInTheFilesPlaceIsNotWrittenOver() throws IOException {
		Files.createDirectory(photos.resolve(MetaFile.NAME));

		assertThat(facts.add("alice", "notes", List.of("photos"), CAMERA)).isInstanceOf(Outcome.NotWritten.class);

		assertThat(photos.resolve(MetaFile.NAME)).isDirectory();
	}

	@Test
	void onlyWhereTheUserMayWrite() {
		assertThatThrownBy(() -> facts.add("bob", "notes", List.of("photos"), CAMERA))
				.isInstanceOf(NotVisibleException.class);
		assertThat(photos.resolve(MetaFile.NAME)).doesNotExist();
	}
}
