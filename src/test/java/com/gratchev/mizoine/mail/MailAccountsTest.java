package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * f15 step 107 (D143): one accounts file per user, {@code <dir>/<username>.yaml}, reloaded when it changes. A missing
 * or broken file gives no accounts; it never stops anything. A folder of passwords inside a repository could be read
 * through Mizoine itself: then it is not used at all.
 */
@ExtendWith(OutputCaptureExtension.class)
class MailAccountsTest {

	private static final String SECRET = "abcd efgh ijkl mnop";
	private static final String GMAIL = """
			accounts:
			  - {name: gmail, host: imap.gmail.com, login: alice, password: "%s"}
			""".formatted(SECRET);

	private final Path base;
	private final Path dir;
	private long fakeTime = 1_700_000_000L;

	MailAccountsTest(@TempDir final Path base) throws IOException {
		this.base = base;
		this.dir = Files.createDirectory(base.resolve("mail-accounts"));
	}

	private MailAccounts accounts(final Path... repositoryRoots) {
		return new MailAccounts(dir, () -> List.of(repositoryRoots));
	}

	/** Writes the file with a later modification time, independent of the file system's time resolution. */
	private void write(final String user, final String yaml) throws IOException {
		final Path file = Files.writeString(dir.resolve(user + ".yaml"), yaml);
		fakeTime += 10;
		Files.setLastModifiedTime(file, FileTime.from(Instant.ofEpochSecond(fakeTime)));
	}

	@Test
	void eachUserHasTheAccountsOfTheirOwnFile() throws IOException {
		write("alice", GMAIL);
		final MailAccounts accounts = accounts();

		assertThat(accounts.of("alice")).extracting(MailAccount::name).containsExactly("gmail");
		assertThat(accounts.of("bob")).isEmpty();
	}

	@Test
	void aChangedFileIsReadAgain() throws IOException {
		write("alice", GMAIL);
		final MailAccounts accounts = accounts();
		assertThat(accounts.of("alice")).hasSize(1);

		write("alice", GMAIL + "  - {name: work, host: mail.example.org, login: alice, password: x}\n");

		assertThat(accounts.of("alice")).extracting(MailAccount::name).containsExactly("gmail", "work");
	}

	@Test
	void aRemovedFileEndsTheAccounts() throws IOException {
		write("alice", GMAIL);
		final MailAccounts accounts = accounts();
		assertThat(accounts.of("alice")).hasSize(1);

		Files.delete(dir.resolve("alice.yaml"));

		assertThat(accounts.of("alice")).isEmpty();
	}

	@Test
	void aBrokenFileGivesNoAccountsAndIsWarnedOnce(final CapturedOutput output) throws IOException {
		write("alice", "accounts:\n  - {name: gmail, host: imap.gmail.com, password: \"" + SECRET + "\"}\n");
		final MailAccounts accounts = accounts();

		assertThat(accounts.of("alice")).isEmpty();
		assertThat(accounts.of("alice")).isEmpty();
		assertThat(output.toString().split("has no 'login'", -1)).hasSize(2);
		assertThat(output).doesNotContain(SECRET);

		write("alice", GMAIL);
		assertThat(accounts.of("alice")).hasSize(1);
	}

	/** A user's name becomes a file name: one that would leave the folder or be hidden reads nothing. */
	@ParameterizedTest
	@ValueSource(strings = {"../alice", "a/b", ".alice", "", ".."})
	void aNameThatIsNoPlainFileNameHasNoAccounts(final String user) throws IOException {
		write("alice", GMAIL);
		Files.writeString(base.resolve("alice.yaml"), GMAIL);
		Files.writeString(dir.resolve(".alice.yaml"), GMAIL);

		assertThat(accounts().of(user)).isEmpty();
	}

	@Test
	void withoutTheFolderNobodyHasAccounts() throws IOException {
		Files.delete(dir);

		assertThat(accounts().of("alice")).isEmpty();
	}

	@Test
	void theFolderInsideARepositoryIsNotUsed(final CapturedOutput output) throws IOException {
		write("alice", GMAIL);

		final MailAccounts inside = accounts(base.resolve("other"), base);

		assertThat(inside.of("alice")).isEmpty();
		assertThat(output).contains("lies inside a repository").contains(dir.toString());
		// told once, not at every page
		assertThat(inside.of("alice")).isEmpty();
		assertThat(output.toString().split("lies inside a repository", -1)).hasSize(2);
	}

	@Test
	void aRepositoryInsideTheFolderDoesNotMatter() throws IOException {
		write("alice", GMAIL);

		assertThat(accounts(dir.resolve("notes")).of("alice")).hasSize(1);
	}
}
