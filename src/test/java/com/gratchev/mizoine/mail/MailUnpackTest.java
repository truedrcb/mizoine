package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.repositories.Unpacked;
import com.gratchev.mizoine.repositories.RepositoryChange;
import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;

/**
 * f17 step 3 (D2, D3, D7, D8, D9): a mail unpacked into a folder beside it, through the one writer, with its tag, the
 * mail moved in last; all or nothing.
 * <ul>
 * <li>{@code notes}: alice everything; bob only {@code /other}</li>
 * </ul>
 */
class MailUnpackTest {

	private static final String MAIL = "2026-12-02 1000 Invoices.eml";
	private static final long LIMIT = 100_000;

	private final Path base;
	private final Path inbox;
	private final List<RepositoryChange> changes = new ArrayList<>();

	MailUnpackTest(@TempDir final Path base) throws IOException {
		this.base = base;
		this.inbox = Files.createDirectories(base.resolve("repos/notes/inbox"));
		Files.createDirectories(base.resolve("repos/notes/other"));
		Files.writeString(base.resolve("repos/notes.yaml"), "path: notes\naccess:\n  alice: [\"/\"]\n  bob: [\"/other\"]\n");
	}

	private MailUnpack unpack(final long limit, final Consumer<RepositoryChange> changed) {
		final RepositoryFiles files = new RepositoryFiles(new RepositoryRegistry(base.resolve("repos"),
				new RepositoryFileParser(), user -> true, null), new RepositoryWriter(), changed);
		return new MailUnpack(files, limit, ZoneId.of("Europe/Berlin"));
	}

	private Unpacked unpack(final String user, final String name) {
		return unpack(LIMIT, changes::add).unpack(user, "notes", List.of("inbox", name));
	}

	private void sample(final String sample, final String name) throws IOException {
		try (InputStream in = MailUnpackTest.class.getResourceAsStream("/mails/" + sample)) {
			Files.write(inbox.resolve(name), in.readAllBytes());
		}
	}

	private static List<String> names(final Path folder) throws IOException {
		try (Stream<Path> entries = Files.list(folder)) {
			return entries.map(path -> path.getFileName().toString()).sorted().toList();
		}
	}

	@Test
	void theMailBecomesAFolderBesideItWithTheMailInIt() throws IOException {
		sample("attachments.eml", MAIL);

		assertThat(unpack("alice", MAIL)).isEqualTo(new Unpacked.Done("/notes/inbox/2026-12-02%201000%20Invoices/"));

		final Path folder = inbox.resolve("2026-12-02 1000 Invoices");
		assertThat(names(inbox)).containsExactly("2026-12-02 1000 Invoices");
		assertThat(names(folder)).containsExactly(".tags", MAIL, "README.md", "headers.yaml", "invoice.pdf",
				"meta.yaml",
				"Übersicht.txt", "Счёт.pdf");
		assertThat(Files.readString(folder.resolve("README.md"))).startsWith("# Invoices\n");
		assertThat(Files.readString(folder.resolve(".tags"))).contains("unpacked:email");
		// every file went through the writer: its change was announced (search index, Git count)
		assertThat(changes).extracting(RepositoryChange::path).contains(List.of("inbox", "2026-12-02 1000 Invoices",
				"invoice.pdf"), List.of("inbox", "2026-12-02 1000 Invoices", MAIL));
	}

	@Test
	void aFolderOfThatNameIsKeptAndNothingDone() throws IOException {
		sample("plain.eml", "Hello.eml");
		Files.writeString(Files.createDirectories(inbox.resolve("Hello")).resolve("mine.md"), "mine");

		assertThat(unpack("alice", "Hello.eml")).isEqualTo(new Unpacked.FolderExists("Hello"));

		assertThat(names(inbox)).containsExactly("Hello", "Hello.eml");
		assertThat(names(inbox.resolve("Hello"))).containsExactly("mine.md");
	}

	@Test
	void onlyAMailIsUnpacked() throws IOException {
		Files.writeString(inbox.resolve("notes.txt"), "From: x\n\ntext\n");
		Files.writeString(inbox.resolve("Broken.EML"), "no header here\n");

		assertThat(unpack("alice", "notes.txt")).isEqualTo(new Unpacked.NotUnpackable());
		assertThat(unpack("alice", "Broken.EML")).isEqualTo(new Unpacked.NotUnpackable());
		assertThat(names(inbox)).containsExactly("Broken.EML", "notes.txt");
	}

	@Test
	void aMailLargerThanAnyFileMayBeIsNotRead() throws IOException {
		sample("attachments.eml", MAIL);

		assertThat(unpack(100, changes::add).unpack("alice", "notes", List.of("inbox", MAIL)))
				.isEqualTo(new Unpacked.TooLarge());
		assertThat(names(inbox)).containsExactly(MAIL);
		// as large as a file may be is not too large
		assertThat(unpack(Files.size(inbox.resolve(MAIL)), changes::add).unpack("alice", "notes", List.of("inbox", MAIL)))
				.isInstanceOf(Unpacked.Done.class);
	}

	/** A mail with this many attachments. */
	private static String many(final int attachments) {
		final StringBuilder mail = new StringBuilder("From: bob@example.com\r\nSubject: Many\r\n"
				+ "Content-Type: multipart/mixed; boundary=\"b\"\r\n\r\n");
		for (int i = 0; i < attachments; i++) {
			mail.append("--b\r\nContent-Type: application/pdf\r\nContent-Disposition: attachment; filename=\"f")
					.append(i).append(".pdf\"\r\n\r\nx\r\n");
		}
		return mail.append("--b--\r\n").toString();
	}

	@Test
	void atMostOneHundredFiles() throws IOException {
		Files.writeString(inbox.resolve("Many.eml"), many(MailUnpack.MAX_FILES - 2), StandardCharsets.UTF_8);

		// README.md, headers.yaml and meta.yaml (f28), and 98 attachments
		assertThat(unpack("alice", "Many.eml")).isEqualTo(new Unpacked.TooMany(MailUnpack.MAX_FILES + 1));
		assertThat(names(inbox)).containsExactly("Many.eml");
		// one fewer is just right
		Files.writeString(inbox.resolve("Enough.eml"), many(MailUnpack.MAX_FILES - 3), StandardCharsets.UTF_8);
		assertThat(unpack("alice", "Enough.eml")).isInstanceOf(Unpacked.Done.class);
	}

	@Test
	void onlyWhereTheUserMayWrite() throws IOException {
		sample("plain.eml", "Hello.eml");

		assertThatThrownBy(() -> unpack("bob", "Hello.eml")).isInstanceOf(NotVisibleException.class);
		assertThatThrownBy(() -> unpack("alice", "Gone.eml")).isInstanceOf(NotVisibleException.class);
		assertThat(names(inbox)).containsExactly("Hello.eml");
	}

	@Test
	void aUserWhoMayWriteOnlyInTheMailsFolder() throws IOException {
		final Path other = base.resolve("repos/notes/other");
		sample("plain.eml", "Hello.eml");
		Files.move(inbox.resolve("Hello.eml"), other.resolve("Hello.eml"));

		assertThat(unpack(LIMIT, changes::add).unpack("bob", "notes", List.of("other", "Hello.eml")))
				.isEqualTo(new Unpacked.Done("/notes/other/Hello/"));
		assertThat(names(other.resolve("Hello"))).contains("Hello.eml", "README.md");
	}

	@Test
	void aFailureHalfwayLeavesNoHalfMadeFolder() throws IOException {
		sample("attachments.eml", MAIL);
		final boolean[] failed = {false};

		final Unpacked unpacked = unpack(LIMIT, change -> {
			if (!failed[0] && change.path().getLast().equals("invoice.pdf")) {
				failed[0] = true;
				throw new IllegalStateException("disk full");
			}
		}).unpack("alice", "notes", List.of("inbox", MAIL));

		assertThat(unpacked).isEqualTo(new Unpacked.Failed("disk full"));
		assertThat(names(inbox)).containsExactly(MAIL);
	}

	@Test
	void aMailOfCountlessPartsIsRefusedAtOnce() throws IOException {
		// all of the same name: numbering them all would take minutes
		final StringBuilder mail = new StringBuilder("From: bob@example.com\r\nSubject: Flood\r\n"
				+ "Content-Type: multipart/mixed; boundary=\"b\"\r\n\r\n");
		final int parts = 30_000;
		for (int i = 0; i < parts; i++) {
			mail.append("--b\r\nContent-Disposition: attachment; filename=\"a.txt\"\r\n\r\nx\r\n");
		}
		Files.writeString(inbox.resolve("Flood.eml"), mail.append("--b--\r\n"), StandardCharsets.UTF_8);

		assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertThat(unpack(10_000_000, changes::add)
				.unpack("alice", "notes", List.of("inbox", "Flood.eml"))).isEqualTo(new Unpacked.TooMany(parts + 3)));
	}

	@Test
	void aFileOfTheFolderNameIsKeptToo() throws IOException {
		sample("plain.eml", "Hello.eml");
		Files.writeString(inbox.resolve("Hello"), "a file without an ending");

		assertThat(unpack("alice", "Hello.eml")).isEqualTo(new Unpacked.FolderExists("Hello"));
		assertThat(names(inbox)).containsExactly("Hello", "Hello.eml");
	}
}
