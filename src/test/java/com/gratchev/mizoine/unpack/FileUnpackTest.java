package com.gratchev.mizoine.unpack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.facts.ExifJpeg;
import com.gratchev.mizoine.repositories.FolderUnpack;
import com.gratchev.mizoine.repositories.RepositoryChange;
import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;
import com.gratchev.mizoine.repositories.Unpacked;

/**
 * f28 step 3 (D10): a picture or PDF unpacked into a folder beside it, named as the file without its ending: the file
 * moved in, its facts in {@code meta.yaml}, the tag {@code unpacked:picture} or {@code unpacked:pdf}; all or nothing.
 * <ul>
 * <li>{@code notes}: alice everything; bob only {@code /other}</li>
 * </ul>
 */
class FileUnpackTest {

	private static final long LIMIT = 100_000;
	private static final String PHOTO = "2026-07-14 beach.jpg";

	private final Path inbox;
	private final List<RepositoryChange> changes = new ArrayList<>();
	private final FileUnpack unpack;

	FileUnpackTest(@TempDir final Path base) throws IOException {
		this.inbox = Files.createDirectories(base.resolve("repos/notes/inbox"));
		Files.createDirectories(base.resolve("repos/notes/other"));
		Files.writeString(base.resolve("repos/notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/other\"]\n");
		final RepositoryFiles files = new RepositoryFiles(new RepositoryRegistry(base.resolve("repos"),
				new RepositoryFileParser(), user -> true, null), new RepositoryWriter(), changes::add);
		this.unpack = new FileUnpack(files, new FolderUnpack(files, LIMIT), LIMIT);
	}

	private Unpacked unpack(final String user, final String name) {
		return unpack.unpack(user, "notes", List.of("inbox", name));
	}

	private static List<String> names(final Path folder) throws IOException {
		try (Stream<Path> entries = Files.list(folder)) {
			return entries.map(path -> path.getFileName().toString()).sorted().toList();
		}
	}

	private void photo(final String name) throws IOException {
		Files.write(inbox.resolve(name), ExifJpeg.picture().camera("Google", "Pixel 9").taken("2026:07:14 15:32:01", "+02:00")
				.position("N", new int[] {54, 7, 2424}, "E", new int[] {12, 3, 2412}).jpeg(64, 48));
	}

	@Test
	void aPhotoBecomesAFolderWithItsFacts() throws IOException {
		photo(PHOTO);

		assertThat(unpack("alice", PHOTO)).isEqualTo(new Unpacked.Done("/notes/inbox/2026-07-14%20beach/"));

		final Path folder = inbox.resolve("2026-07-14 beach");
		assertThat(names(inbox)).containsExactly("2026-07-14 beach");
		assertThat(names(folder)).containsExactly(".tags", PHOTO, "meta.yaml");
		assertThat(Files.readString(folder.resolve(".tags"))).isEqualTo("unpacked:picture\n");
		assertThat(Files.readString(folder.resolve("meta.yaml"))).isEqualTo("""
				original-name: 2026-07-14 beach.jpg
				type: image/jpeg
				taken: 2026-07-14T15:32:01+02:00
				camera: Google Pixel 9
				width: 64
				height: 48
				position: [54.1234, 12.0567]
				""");
		assertThat(changes).extracting(RepositoryChange::path).contains(List.of("inbox", "2026-07-14 beach", "meta.yaml"));
	}

	@Test
	void aPdfBecomesAFolderWithItsFacts() throws IOException {
		try (PDDocument document = new PDDocument()) {
			document.addPage(new PDPage());
			document.getDocumentInformation().setTitle("Invoice 17");
			document.save(inbox.resolve("Invoice.PDF").toFile());
		}

		assertThat(unpack("alice", "Invoice.PDF")).isEqualTo(new Unpacked.Done("/notes/inbox/Invoice/"));

		assertThat(names(inbox.resolve("Invoice"))).containsExactly(".tags", "Invoice.PDF", "meta.yaml");
		assertThat(Files.readString(inbox.resolve("Invoice/.tags"))).isEqualTo("unpacked:pdf\n");
		assertThat(Files.readString(inbox.resolve("Invoice/meta.yaml"))).isEqualTo("""
				original-name: Invoice.PDF
				type: application/pdf
				title: Invoice 17
				pages: 1
				""");
	}

	@Test
	void onlyPicturesAndPdfsThatCanBeRead() throws IOException {
		Files.writeString(inbox.resolve("notes.txt"), "text", StandardCharsets.UTF_8);
		Files.writeString(inbox.resolve("fake.jpg"), "text", StandardCharsets.UTF_8);
		Files.writeString(inbox.resolve("fake.pdf"), "text", StandardCharsets.UTF_8);
		Files.write(inbox.resolve("sound.wav"), wave());

		for (final String name : List.of("notes.txt", "fake.jpg", "fake.pdf", "sound.wav")) {
			assertThat(unpack("alice", name)).as(name).isEqualTo(new Unpacked.NotUnpackable());
		}
		assertThat(names(inbox)).containsExactly("fake.jpg", "fake.pdf", "notes.txt", "sound.wav");
	}

	@Test
	void aFolderOfThatNameIsKeptAndNothingDone() throws IOException {
		photo("beach.jpg");
		Files.createDirectory(inbox.resolve("beach"));

		assertThat(unpack("alice", "beach.jpg")).isEqualTo(new Unpacked.FolderExists("beach"));
		assertThat(names(inbox)).containsExactly("beach", "beach.jpg");
		assertThat(names(inbox.resolve("beach"))).isEmpty();
	}

	@Test
	void aFileLargerThanAnyFileMayBeIsNotRead() throws IOException {
		Files.write(inbox.resolve("huge.jpg"), new byte[(int) LIMIT + 1]);

		assertThat(unpack("alice", "huge.jpg")).isEqualTo(new Unpacked.TooLarge());
	}

	@Test
	void aFileOfExactlyTheLargestSizeIsUnpacked() throws IOException {
		// the bytes after its end are not read as part of the picture
		Files.write(inbox.resolve("full.jpg"), Arrays.copyOf(ExifJpeg.picture().jpeg(8, 8), (int) LIMIT));

		assertThat(unpack("alice", "full.jpg")).isEqualTo(new Unpacked.Done("/notes/inbox/full/"));
	}

	@Test
	void theFolderIsNamedAsTheFileWithoutItsLastEnding() {
		assertThat(FileUnpack.folderName("a.pdf")).isEqualTo("a");
		assertThat(FileUnpack.folderName("scan.2026.pdf")).isEqualTo("scan.2026");
		assertThat(FileUnpack.folderName("scan")).isEqualTo("scan");
		// a dot first starts no ending
		assertThat(FileUnpack.folderName(".pdf")).isEqualTo(".pdf");
	}

	@Test
	void aNameWithoutEndingIsNoFolderOfTheSameName() throws IOException {
		Files.write(inbox.resolve("scan"), ExifJpeg.picture().jpeg(8, 8));

		assertThat(unpack("alice", "scan")).isEqualTo(new Unpacked.FolderExists("scan"));
		assertThat(names(inbox)).containsExactly("scan");
	}

	@Test
	void onlyWhereTheUserMayWrite() throws IOException {
		photo(PHOTO);

		assertThatThrownBy(() -> unpack("bob", PHOTO)).isInstanceOf(NotVisibleException.class);
		assertThat(names(inbox)).containsExactly(PHOTO);
	}

	/** A short WAV file: metadata-extractor reads it, but it is no picture. */
	private static byte[] wave() {
		final java.nio.ByteBuffer wav = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		wav.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36).put("WAVE".getBytes(StandardCharsets.US_ASCII));
		wav.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
				.putInt(8000).putInt(8000).putShort((short) 1).putShort((short) 8);
		wav.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(0);
		return wav.array();
	}
}
