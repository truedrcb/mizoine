package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.TestGit;

/** f29 step 3: {@code migrate-0.1 <folder> [--apply]}: arguments, report, exit codes. */
class MigrateCommandTest {

	private static final String ISSUE = "projects/P/issues/1/";

	private final Path dir;
	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private final ByteArrayOutputStream err = new ByteArrayOutputStream();

	MigrateCommandTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	@Test
	void withoutApplyItOnlyReports() throws IOException {
		old();
		assertThat(run(dir.toString())).isZero();
		assertThat(out()).isEqualTo("""
				Migration of %s from Mizoine 0.1: dry run, nothing is changed

				Texts written (3):
				  P/P-1 One/.tags
				  P/P-1 One/meta.yaml
				  %sdescription.md

				Moved (2):
				  %sdescription.md
				    -> P/P-1 One/README.md
				  %sattachments/a1/a.txt
				    -> P/P-1 One/2019-05-06 a.txt

				Deleted (3):
				  .mizoine (made by the old Mizoine)
				  %stags/new (now in .tags)
				  %smeta.json (now in meta.yaml)

				To look at (1):
				  Link not resolved, left as it is: /gone in P/P-1 One/README.md

				To change the files, run it again with --apply (on a copy first; cp -a keeps the files' dates).
				""".formatted(dir, ISSUE, ISSUE, ISSUE, ISSUE, ISSUE));
		assertThat(err.toString(StandardCharsets.UTF_8)).isEmpty();
		assertThat(dir.resolve(ISSUE + "description.md")).hasContent("[x](/gone)");
		assertThat(dir.resolve("P")).doesNotExist();
	}

	@Test
	void applyChangesTheFiles() throws IOException {
		old();
		assertThat(run("--apply", dir.toString())).isZero();
		assertThat(out()).startsWith("Migration of " + dir + " from Mizoine 0.1\n").contains("Moved (2):")
				.endsWith("\nDone: 8 changes. Look at the result.\n");
		assertThat(dir.resolve("P/P-1 One/README.md")).hasContent("# One\n\n[x](/gone)");
		assertThat(dir.resolve("projects")).doesNotExist();
	}

	@Test
	void inAGitRepositoryItSpeaksOfTheCommit(@TempDir final Path home) throws Exception {
		old();
		new TestGit(home).git(dir, "init", "-q");
		assertThat(run(dir.toString())).isZero();
		assertThat(out()).endsWith("run it again with --apply (on a copy or a committed repository first).\n");
		assertThat(run(dir.toString(), "--apply")).isZero();
		assertThat(out()).endsWith("\nDone: 8 changes. Nothing is committed: look at the result, then commit it.\n");
	}

	@Test
	void nothingToDo() throws IOException {
		Files.createDirectories(dir.resolve("projects"));
		assertThat(run(dir.toString(), "--apply")).isZero();
		assertThat(out()).isEqualTo("Nothing to do: no projects of Mizoine 0.1 in " + dir + "\n");
	}

	@Test
	void conflictsStopIt() throws IOException {
		old();
		file("P/P-1 One/README.md", "mine");
		for (final String[] arguments : new String[][] {{dir.toString()}, {dir.toString(), "--apply"}}) {
			out.reset();
			err.reset();
			assertThat(run(arguments)).isEqualTo(1);
			assertThat(err.toString(StandardCharsets.UTF_8)).isEqualTo("""
					In the way (1), nothing is changed until this is solved:
					  Already there: P/P-1 One/README.md (for projects/P/issues/1/description.md)
					""");
			assertThat(out()).doesNotContain("--apply");
		}
		assertThat(dir.resolve(ISSUE + "description.md")).exists();
	}

	@Test
	void wrongArguments() {
		for (final String[] arguments : new String[][] {{}, {"--apply"}, {"a", "b"}, {"a", "--force"}, {dir.resolve("no").toString()}}) {
			err.reset();
			assertThat(run(arguments)).as(String.join(" ", arguments)).isEqualTo(2);
			assertThat(err.toString(StandardCharsets.UTF_8)).contains("migrate-0.1 <folder> [--apply]");
		}
		assertThat(err.toString(StandardCharsets.UTF_8)).startsWith("Not a folder: " + dir.resolve("no"));
		assertThat(out()).isEmpty();
	}

	@Test
	void anErrorIsNamed() throws IOException {
		old();
		file(".git", "broken");
		assertThat(run(dir.toString())).isEqualTo(1);
		assertThat(err.toString(StandardCharsets.UTF_8)).contains("invalid gitfile format");
	}

	private void old() throws IOException {
		file(ISSUE + "description.md", "[x](/gone)");
		file(ISSUE + "meta.json", "{\"title\": \"One\"}");
		file(ISSUE + "tags/new", "");
		file(ISSUE + "attachments/a1/a.txt", "a");
		file(".mizoine/index", "");
	}

	private void file(final String path, final String text) throws IOException {
		final Path file = dir.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
		Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2019-05-06T12:00:00Z")));
	}

	private int run(final String... arguments) {
		return new MigrateCommand(new GitCommands("git", Duration.ofSeconds(20), 1 << 20, System.getenv()),
				new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8))
				.run(List.of(arguments));
	}

	private String out() {
		return out.toString(StandardCharsets.UTF_8);
	}
}
