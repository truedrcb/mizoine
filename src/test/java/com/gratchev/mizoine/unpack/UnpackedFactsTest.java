package com.gratchev.mizoine.unpack;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.facts.ExifJpeg;
import com.gratchev.mizoine.repositories.FolderFacts;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;
import com.gratchev.mizoine.repositories.ShownFolders;

/**
 * f28 step 4 (D4): folders unpacked before {@code meta.yaml} existed get it from the file inside them, named as the
 * folder; nothing that is there is rewritten.
 * <ul>
 * <li>{@code notes}: alice everything; bob only {@code /other}</li>
 * </ul>
 */
class UnpackedFactsTest {

	private static final long LIMIT = 100_000;
	private static final List<String> INBOX = List.of("inbox");

	private final Path base;
	private final Path inbox;
	private final UnpackedFacts facts;

	UnpackedFactsTest(@TempDir final Path base) throws IOException {
		this.base = base;
		this.inbox = Files.createDirectories(base.resolve("repos/notes/inbox"));
		Files.createDirectories(base.resolve("repos/notes/other"));
		Files.writeString(base.resolve("repos/notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/other\"]\n");
		final RepositoryFiles files = new RepositoryFiles(new RepositoryRegistry(base.resolve("repos"),
				new RepositoryFileParser(), user -> true, null), new RepositoryWriter(), change -> { });
		this.facts = new UnpackedFacts(files, new ShownFolders(files, new Inbox(files, "inbox")), new FolderFacts(files), LIMIT,
				 ZoneId.of("Europe/Berlin"));
	}

	/** A folder as an unpack before f28 left it: the tag and the file, no {@code meta.yaml}. */
	private Path unpacked(final String folder, final String tag, final String file, final byte[] content)
			throws IOException {
		final Path path = Files.createDirectories(inbox.resolve(folder));
		Files.writeString(path.resolve(".tags"), tag + "\n");
		Files.write(path.resolve(file), content);
		return path;
	}

	private static byte[] mail() throws IOException {
		try (InputStream in = UnpackedFactsTest.class.getResourceAsStream("/mails/attachments.eml")) {
			return in.readAllBytes();
		}
	}

	private static byte[] photo() throws IOException {
		return ExifJpeg.picture().camera("Google", "Pixel 9").jpeg(8, 6);
	}

	@Test
	void theUnpackedFoldersWithoutFactsAreFound() throws IOException {
		unpacked("beach", "unpacked:picture", "beach.jpg", photo());
		Files.writeString(unpacked("done", "unpacked:picture", "done.jpg", photo()).resolve("meta.yaml"), "a: b\n");
		Files.createDirectories(inbox.resolve("plain"));
		Files.writeString(Files.createDirectories(inbox.resolve("tagged")).resolve(".tags"), "holiday\n");
		Files.createDirectories(inbox.resolve("beach/deeper"));

		assertThat(facts.missing("alice", "notes", INBOX)).containsExactly(List.of("inbox", "beach"));
	}

	@Test
	void theFolderItselfIsFoundToo() throws IOException {
		unpacked("beach", "unpacked:picture", "beach.jpg", photo());

		assertThat(facts.missing("alice", "notes", List.of("inbox", "beach"))).containsExactly(List.of("inbox", "beach"));
	}

	@Test
	void aUserFindsOnlyWhatTheyMayWriteIn() throws IOException {
		unpacked("beach", "unpacked:picture", "beach.jpg", photo());

		assertThat(facts.missing("bob", "notes", List.of())).isEmpty();
	}

	@Test
	void aPictureFolderGetsThePicturesFacts() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", photo());

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isTrue();

		assertThat(Files.readString(folder.resolve("meta.yaml"))).isEqualTo("""
				original-name: beach.jpg
				type: image/jpeg
				camera: Google Pixel 9
				width: 8
				height: 6
				""");
	}

	@Test
	void aMailFolderGetsTheMailsFacts() throws IOException {
		final Path folder = unpacked("2026-12-02 Invoices", "unpacked:email", "2026-12-02 Invoices.eml", mail());
		Files.writeString(folder.resolve("README.md"), "# Invoices\n");

		assertThat(facts.add("alice", "notes", List.of("inbox", "2026-12-02 Invoices"))).isTrue();

		assertThat(Files.readString(folder.resolve("meta.yaml"))).isEqualTo("""
				original-name: 2026-12-02 Invoices.eml
				type: message/rfc822
				subject: Invoices
				from: bob@example.com
				to: alice@example.com
				date: 2026-12-02T11:00:00+01:00
				""");
	}

	@Test
	void whatIsThereStaysAndOnlyMissingKeysAreAdded() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", photo());
		Files.writeString(folder.resolve("meta.yaml"), "# by hand\ncamera: my old phone\n");

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isTrue();

		assertThat(Files.readString(folder.resolve("meta.yaml"))).isEqualTo("""
				# by hand
				camera: my old phone
				original-name: beach.jpg
				type: image/jpeg
				width: 8
				height: 6
				""");
	}

	@Test
	void withoutTheFileNamedAsTheFolderNothingIsWritten() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "renamed.jpg", photo());

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isFalse();

		assertThat(folder.resolve("meta.yaml")).doesNotExist();
	}

	@Test
	void aFileThatTellsNothingGetsNoFacts() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", "no picture".getBytes());

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isFalse();

		assertThat(folder.resolve("meta.yaml")).doesNotExist();
	}

	@Test
	void aFileLargerThanAnyFileMayBeIsNotRead() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", new byte[(int) LIMIT + 1]);

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isFalse();

		assertThat(folder.resolve("meta.yaml")).doesNotExist();
	}

	@Test
	void aFileOfExactlyTheLargestSizeIsRead() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", Arrays.copyOf(photo(), (int) LIMIT));

		assertThat(facts.add("alice", "notes", List.of("inbox", "beach"))).isTrue();

		assertThat(folder.resolve("meta.yaml")).exists();
	}

	/** A link in the folder's place of the file, here to a file only alice may read: never read for anybody. */
	@Test
	void aLinkNamedAsTheFolderIsNotRead() throws IOException {
		final Path folder = Files.createDirectories(base.resolve("repos/notes/other/beach"));
		Files.writeString(folder.resolve(".tags"), "unpacked:picture\n");
		Files.write(inbox.resolve("secret.jpg"), photo());
		Files.createSymbolicLink(folder.resolve("beach.jpg"), inbox.resolve("secret.jpg"));

		assertThat(facts.add("bob", "notes", List.of("other", "beach"))).isFalse();

		assertThat(folder.resolve("meta.yaml")).doesNotExist();
	}

	@Test
	void aFolderTheUserMayNotWriteInGetsNothing() throws IOException {
		final Path folder = unpacked("beach", "unpacked:picture", "beach.jpg", photo());

		assertThat(facts.add("bob", "notes", List.of("inbox", "beach"))).isFalse();

		assertThat(folder.resolve("meta.yaml")).doesNotExist();
	}
}
