package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitException;
import com.gratchev.mizoine.git.TestGit;

/** f29 step 2: the plan carried out, in a Git working tree (D7) and in a plain folder. */
class MigrationTest {

	private static final String LOGO = "DEV/DEV-0 Mizoine Issue tracking system/2026-01-02 Mizoine-logo-transparent.png";
	private static final String OLD_LOGO = "projects/DEV/issues/0/attachments/RsAuG1/file Mizoine-logo-transparent.png";

	private final Path root;
	private final TestGit git;

	MigrationTest(@TempDir final Path dir) throws IOException {
		this.root = Files.createDirectories(dir.resolve("work/repository"));
		this.git = new TestGit(dir.resolve("home"));
	}

	@BeforeEach
	void sample() throws IOException {
		copy(MigrationPlannerTest.SAMPLE, root);
	}

	@Test
	void inAGitWorkingTreeTheTreeIsAsPlanned() throws Exception {
		commitAll();
		final MigrationPlan plan = migration().plan();
		final Map<String, String> before = tree(root);
		migration().apply(plan);

		final Map<String, String> after = tree(root);
		for (final Step.Move move : plan.steps(Step.Move.class)) {
			if (!move.from().endsWith(".md")) {
				assertThat(after.get(move.to())).as(move.to()).isEqualTo(before.get(move.from()));
			}
		}
		assertThat(after.keySet()).containsExactlyInAnyOrderElementsOf(Stream.concat(
				plan.steps(Step.Move.class).stream().map(Step.Move::to),
				plan.steps(Step.Write.class).stream().map(Step.Write::path).filter(path -> !path.startsWith("projects/")))
				.toList());
		assertThat(root.resolve("projects")).doesNotExist();
		assertThat(Files.readString(root.resolve("HOME/HOME-4 Issue for comments test/2018-06-07 1041 comment.md"))).isEqualTo("""
				*Mizoine <mizoine@my.mizoine>, 2018-06-07 10:41*

				# Re: Mail comment

				Simulated import from mail

				---

				- messageId: ABC209aeEsVEST
				- cc: User1 <1@test.test>; User2 <u2@test.test>
				- from: Mizoine <mizoine@my.mizoine>
				- to: Artem <artem@gratchev.com>
				""");
	}

	@Test
	void theHistoryFollowsAndNothingIsCommitted() throws Exception {
		commitAll();
		apply();
		assertThat(git.git(root, "rev-list", "--count", "HEAD").strip()).isEqualTo("1");
		assertThat(git.git(root, "status", "--porcelain")).contains("R  \"" + OLD_LOGO + "\" -> \"" + LOGO + "\"");
		git.git(root, "add", "-A");
		git.git(root, "commit", "-q", "-m", "Migrated");
		assertThat(git.git(root, "log", "--follow", "--name-only", "--format=", "--", LOGO)).contains(OLD_LOGO);
	}

	@Test
	void aSecondRunChangesNothing() throws Exception {
		commitAll();
		apply();
		final Map<String, String> once = tree(root);
		final MigrationPlan again = migration().plan();
		assertThat(again.isEmpty()).isTrue();
		assertThat(again.notes()).isEmpty();
		migration().apply(again);
		assertThat(tree(root)).isEqualTo(once);
	}

	@Test
	void withoutGitTheFilesOwnDates() throws Exception {
		Files.setLastModifiedTime(root.resolve(OLD_LOGO), FileTime.from(Instant.parse("2019-05-06T12:00:00Z")));
		apply();
		assertThat(root.resolve(LOGO.replace("2026-01-02", "2019-05-06"))).exists();
		assertThat(root.resolve("projects")).doesNotExist();
	}

	@Test
	void whatGitDoesNotKnowMovesToo() throws Exception {
		commitAll();
		final Path file = root.resolve("projects/DEV/issues/0/attachments/new1/n.txt");
		Files.createDirectories(file.getParent());
		Files.writeString(file, "new");
		Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2019-05-06T12:00:00Z")));
		Files.createDirectories(root.resolve("projects/DEV/.mizoine/index"));
		Files.writeString(root.resolve("projects/DEV/.mizoine/index/1"), "x");
		apply();
		assertThat(root.resolve("DEV/DEV-0 Mizoine Issue tracking system/2019-05-06 n.txt")).hasContent("new");
		assertThat(root.resolve("projects")).doesNotExist();
	}

	@Test
	void aSubfolderOfAWorkingTree() throws Exception {
		git.git(root.getParent(), "init", "-q");
		git.git(root.getParent(), "add", ".");
		git.git(root.getParent(), "commit", "-q", "-m", "All");
		git.git(root.getParent(), "commit", "-q", "--amend", "--no-edit", "--date=2026-01-02T10:00:00+01:00");
		apply();
		assertThat(root.resolve(LOGO)).exists();
		assertThat(git.git(root.getParent(), "status", "--porcelain")).contains("R  \"repository/" + OLD_LOGO);
	}

	/** Wherever it is cut off, a second run ends in the same tree. */
	@Test
	void goesOnAfterBeingCutOff() throws Exception {
		// 4 MB, compared a few hundred times
		Files.writeString(root.resolve("projects/HOME/issues/5/attachments/zz5I7-/MobileCinema-Q20_manual_ml.pdf"), "PDF");
		whatTheSampleLacks();
		final Path whole = copyBeside("whole");
		cutOff(whole, 0);
		final Map<String, String> expected = tree(whole);
		final int steps = migration().plan().steps().size();
		assertThat(steps).isGreaterThan(100);
		try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
			for (final Future<List<String>> differences : threads.invokeAll(IntStream.range(1, steps)
					.<Callable<List<String>>>mapToObj(cut -> () -> {
						final Path part = copyBeside("part" + cut);
						cutOff(part, cut);
						return differences(tree(part), expected).stream().map(file -> "cut off after " + cut + ": " + file).toList();
					}).toList())) {
				assertThat(differences.get()).isEmpty();
			}
		}
	}

	@Test
	void goesOnAfterBeingCutOffInGit() throws Exception {
		commitAll();
		final Path whole = copyBeside("whole");
		cutOff(whole, 0);
		final MigrationPlan plan = migration().plan();
		cutOff(root, plan.steps(Step.Write.class).size() + plan.steps(Step.Move.class).size() / 2);
		assertThat(differences(tree(root), tree(whole))).isEmpty();
	}

	/** What real repositories have beside an attachment, and what else a second run could take for something new. */
	private void whatTheSampleLacks() throws IOException {
		final String issue = "projects/X/issues/1/";
		file(issue + "description.md", "text");
		file(issue + "status/closed", "");
		file(issue + "status/done", "");
		file(issue + "unknown.txt", "u");
		final String all = issue + "attachments/a1/";
		file(all + "file scan.pdf", "PDF");
		file(all + "a.txt", "beside it");
		file(all + "original.pdf", "PDF");
		file(all + "preview.jpg", "p");
		file(all + "meta/original.pdf", "PDF");
		file(all + "meta/preview-1.png", "p");
		file(all + "meta/meta.json", "{\"fileName\": \"file scan.pdf\", \"title\": \"The bill\", \"creator\": \"bob\","
				+ " \"creationDate\": \"29-04-2019 08:59:18\", \"upload\": {\"originalFileName\": \"scan.pdf\"}}");
		file(issue + "attachments/a2/meta/preview.jpg", "p");
		file(issue + "attachments/a2/meta/meta.json", "{\"title\": \"Gone\"}");
		file(issue + "attachments/a3/preview.jpg", "p");
		file(issue + "attachments/a3/z.pdf", "PDF");
		file(issue + "comments/2019-04-29-085918a/meta.json", "{\"creator\": \"bob\"}");
		file("projects/X/.mizoine/preview.jpg", "p");
		file("projects/Y/description.md", "text");
		file("projects/Y/unknown.txt", "u");
	}

	private void file(final String path, final String text) throws IOException {
		final Path file = root.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	/** Without Git a comment without a time is named by its file's date: writing its text must not make it today's. */
	@Test
	void aRewrittenTextKeepsItsFilesDate() throws Exception {
		final String comment = "projects/P/issues/1/comments/abc/";
		file(comment + "description.md", "Hi");
		file(comment + "meta.json", "{\"creator\": \"bob\"}");
		Files.setLastModifiedTime(root.resolve(comment + "description.md"),
				FileTime.from(Instant.parse("2019-03-04T12:00:00Z")));

		cutOff(root, migration().plan().steps(Step.Write.class).size());

		assertThat(root.resolve("P/P-1/2019-03-04 comment.md")).hasContent("*bob*\n\nHi");
	}

	private static List<String> differences(final Map<String, String> one, final Map<String, String> other) {
		return Stream.concat(one.keySet().stream(), other.keySet().stream()).distinct()
				.filter(path -> !Objects.equals(one.get(path), other.get(path)))
				.map(path -> path + ": " + one.get(path) + " / " + other.get(path)).toList();
	}

	private Path copyBeside(final String name) throws IOException {
		final Path copy = Files.createDirectories(root.resolveSibling(name));
		link(root, copy);
		return copy;
	}

	private void cutOff(final Path folder, final int done) throws Exception {
		final MigrationPlan plan = Migration.of(folder, commands()).plan();
		Migration.of(folder, commands()).apply(new MigrationPlan(plan.steps().subList(0, done), List.of(), List.of()));
		Migration.of(folder, commands()).apply(Migration.of(folder, commands()).plan());
	}

	@Test
	void stopsAtTheFirstErrorAndSaysWhere() throws Exception {
		final MigrationPlan plan = new MigrationPlan(List.of(new Step.Move("meta.json", "a.json"),
				new Step.Move("projects/DEV/meta.json", "a.json"), new Step.Delete("a.json", "x")), List.of(), List.of());
		assertThatThrownBy(() -> migration().apply(plan)).isInstanceOf(Migration.Stopped.class)
				.hasMessageContaining("Stopped after 1 of 3 changes").hasMessageContaining("projects/DEV/meta.json")
				.hasMessageContaining("a.json");
		assertThat(root.resolve("projects/DEV/meta.json")).exists();
		assertThat(root.resolve("a.json")).exists();
	}

	@Test
	void namesTheChangeItStoppedAt() {
		assertStops(new Step.Write("meta.json/x", "text"), "writing meta.json/x: ");
		assertStops(new Step.Delete("gone", "x"), "deleting gone: ");
		assertStops(new Step.Move("gone", "there"), "moving gone to there: ");
	}

	private void assertStops(final Step step, final String message) {
		assertThatThrownBy(() -> migration().apply(new MigrationPlan(List.of(step), List.of(), List.of())))
				.isInstanceOf(Migration.Stopped.class).hasMessageContaining("Stopped after 0 of 1 changes, at " + message);
	}

	@Test
	void inARepositoryWithoutACommitTheFilesOwnDates() throws Exception {
		git.git(root, "init", "-q");
		git.git(root, "add", ".");
		Files.setLastModifiedTime(root.resolve(OLD_LOGO), FileTime.from(Instant.parse("2019-05-06T12:00:00Z")));
		apply();
		assertThat(root.resolve(LOGO.replace("2026-01-02", "2019-05-06"))).exists();
	}

	/** The day a file came, not the day it was changed last. */
	@Test
	void theDayOfTheFirstCommit() throws Exception {
		commitAll();
		Files.writeString(root.resolve(OLD_LOGO), "changed");
		final Path added = Files.createDirectories(root.resolve("projects/DEV/issues/0/attachments/new1")).resolve("n.txt");
		Files.writeString(added, "new");
		git.git(root, "add", ".");
		git.git(root, "commit", "-q", "-m", "Later", "--date=2026-03-04T10:00:00+01:00");
		apply();
		assertThat(root.resolve(LOGO)).hasContent("changed");
		assertThat(root.resolve("DEV/DEV-0 Mizoine Issue tracking system/2026-03-04 n.txt")).exists();
	}

	@Test
	void neverOverwritesInGitEither() throws Exception {
		commitAll();
		final MigrationPlan plan = new MigrationPlan(List.of(new Step.Move("meta.json", "projects/DEV/meta.json")), List.of(),
				List.of());
		assertThatThrownBy(() -> migration().apply(plan)).isInstanceOf(Migration.Stopped.class)
				.hasMessageContaining("Stopped after 0 of 1 changes");
		assertThat(root.resolve("meta.json")).exists();
	}

	@Test
	void aPlanWithConflictsIsNotCarriedOut() throws Exception {
		Files.createDirectories(root.resolve("DEV"));
		Files.writeString(root.resolve("DEV/README.md"), "mine");
		final Map<String, String> before = tree(root);
		assertThatThrownBy(() -> migration().apply(migration().plan())).isInstanceOf(IllegalArgumentException.class);
		assertThat(tree(root)).isEqualTo(before);
	}

	/** A repository Git refuses to read is no plain folder: its history would be lost unnoticed. */
	@Test
	void aRepositoryGitCannotReadIsAnError() throws IOException {
		Files.writeString(root.resolve(".git"), "broken");
		assertThatThrownBy(this::migration).isInstanceOf(GitException.class);
	}

	@Test
	void withoutTheGitProgramAPlainFolderStillWorks() throws Exception {
		final GitCommands none = new GitCommands("no-such-git", Duration.ofSeconds(5), 1 << 20, System.getenv());
		assertThat(Migration.of(root, none).plan().isEmpty()).isFalse();
		commitAll();
		assertThatThrownBy(() -> Migration.of(root, none)).isInstanceOf(GitException.class);
	}

	private void commitAll() throws Exception {
		git.git(root, "init", "-q");
		git.git(root, "add", ".");
		git.git(root, "commit", "-q", "-m", "Old", "--date=2026-01-02T10:00:00+01:00");
	}

	private void apply() throws Exception {
		migration().apply(migration().plan());
	}

	private Migration migration() {
		return Migration.of(root, commands());
	}

	private GitCommands commands() {
		return new GitCommands("git", Duration.ofSeconds(30), 1 << 24, git.environment());
	}

	/** As a copy, without copying the bytes: a migration never writes into a file, it replaces it. */
	private static void link(final Path from, final Path to) throws IOException {
		try (Stream<Path> files = Files.walk(from)) {
			for (final Path file : files.filter(Files::isRegularFile).toList()) {
				final Path link = to.resolve(from.relativize(file).toString());
				Files.createDirectories(link.getParent());
				Files.createLink(link, file);
			}
		}
	}

	private static void copy(final Path from, final Path to) throws IOException {
		try (Stream<Path> files = Files.walk(from)) {
			for (final Path file : files.filter(Files::isRegularFile).toList()) {
				final Path copy = to.resolve(from.relativize(file).toString());
				Files.createDirectories(copy.getParent());
				Files.copy(file, copy, StandardCopyOption.COPY_ATTRIBUTES);
			}
		}
	}

	/** The files by path, without Git's own: small ones as a text, the others by a hash. */
	private static Map<String, String> tree(final Path root) throws IOException {
		final Map<String, String> tree = new TreeMap<>();
		try (Stream<Path> files = Files.walk(root)) {
			for (final Path file : files.filter(Files::isRegularFile).toList()) {
				final String path = root.relativize(file).toString();
				if (!path.startsWith(".git/")) {
					final byte[] bytes = Files.readAllBytes(file);
					tree.put(path, path.matches(".*\\.(md|yaml|tags|json)") ? new String(bytes, StandardCharsets.UTF_8)
							: bytes.length + " bytes, " + Arrays.hashCode(bytes));
				}
			}
		}
		return tree;
	}
}
