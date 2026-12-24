package com.gratchev.mizoine.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.git.FileDiff.Line;
import com.gratchev.mizoine.git.GitStatus.Change;
import com.gratchev.mizoine.git.GitStatus.Kind;
import com.gratchev.mizoine.git.GitStatus.Upstream;

/** Step 44: running the git program safely (T4) and reading the status of real repositories. */
class GitCommandsTest {

	private static final int MEGABYTE = 1024 * 1024;

	private final Path dir;
	private final TestGit git;
	private final GitCommands commands;

	GitCommandsTest(@TempDir final Path dir) throws IOException {
		this.dir = dir.toRealPath();
		this.git = new TestGit(this.dir.resolve("home"));
		this.commands = new GitCommands("git", Duration.ofSeconds(20), MEGABYTE, git.environment());
	}

	// which folders are Git repositories (D34)

	@Test
	void aFolderWithoutGitIsNoGitRepository() throws IOException {
		assertThat(commands.status(Files.createDirectories(dir.resolve("plain")))).isEmpty();
	}

	@Test
	void aSubfolderOfAWorkingTreeIsNoGitRepository() throws Exception {
		// its commit would take files outside the repository
		final Path repository = git.repository(dir.resolve("repo"));

		assertThat(commands.status(Files.createDirectories(repository.resolve("sub")))).isEmpty();
	}

	@Test
	void aRepositoryWithoutCommits() throws Exception {
		final Path repository = Files.createDirectories(dir.resolve("new"));
		git.git(repository, "init", "-q");
		Files.writeString(repository.resolve("first.md"), "x");

		assertThat(commands.status(repository)).contains(new GitStatus(Optional.of("main"), false, Optional.empty(),
				List.of(new Change("first.md", Optional.empty(), Kind.UNCHANGED, Kind.UNTRACKED))));
	}

	// the last commit (step 60: a date beside the search index's own)

	@Test
	void theTimeOfTheLastCommit() throws Exception {
		final Instant before = Instant.now().minusSeconds(2);
		final Path repository = git.repository(dir.resolve("repo"));

		assertThat(commands.lastCommit(repository)).hasValueSatisfying(at -> assertThat(at).isAfter(before)
				.isBeforeOrEqualTo(Instant.now()));
	}

	@Test
	void noLastCommitWithoutGitOrCommits() throws Exception {
		final Path fresh = Files.createDirectories(dir.resolve("new"));
		git.git(fresh, "init", "-q");

		assertThat(commands.lastCommit(Files.createDirectories(dir.resolve("plain")))).isEmpty();
		assertThat(commands.lastCommit(fresh)).isEmpty();
		assertThat(commands.lastCommit(Files.createDirectories(git.repository(dir.resolve("repo")).resolve("sub")))).isEmpty();
	}

	// the status

	@Test
	void changesStagedAndNot() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.writeString(repository.resolve("a b ü.md"), "a");
		Files.writeString(repository.resolve("old.md"), "old");
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "more");
		Files.writeString(repository.resolve("README.md"), "changed\n");
		Files.writeString(repository.resolve("a b ü.md"), "staged");
		git.git(repository, "add", "a b ü.md");
		git.git(repository, "mv", "old.md", "new name.md");
		Files.createDirectories(repository.resolve("sub/deeper"));
		Files.writeString(repository.resolve("sub/deeper/n.md"), "n");

		assertThat(commands.status(repository).orElseThrow().changes()).containsExactlyInAnyOrder(
				new Change("README.md", Optional.empty(), Kind.UNCHANGED, Kind.MODIFIED),
				new Change("a b ü.md", Optional.empty(), Kind.MODIFIED, Kind.UNCHANGED),
				new Change("new name.md", Optional.of("old.md"), Kind.RENAMED, Kind.UNCHANGED),
				new Change("sub/deeper/n.md", Optional.empty(), Kind.UNCHANGED, Kind.UNTRACKED));
	}

	@Test
	void mizoinesTemporaryFilesAreNotChanges() throws Exception {
		// an upload in progress (RepositoryWriter) is no change of the user's
		final Path repository = git.repository(dir.resolve("repo"));
		Files.createDirectories(repository.resolve("sub"));
		Files.writeString(repository.resolve("sub/.mizoine-upload-1234"), "part");
		Files.writeString(repository.resolve(".mizoine-upload-5678"), "part");
		Files.writeString(repository.resolve(".gitignore"), "*.tmp\n");

		assertThat(commands.status(repository).orElseThrow().changes()).extracting(Change::path).containsExactly(".gitignore");
	}

	@Test
	void aConflict() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		git.git(repository, "checkout", "-q", "-b", "other");
		Files.writeString(repository.resolve("README.md"), "other\n");
		git.git(repository, "commit", "-q", "-am", "other");
		git.git(repository, "checkout", "-q", "main");
		Files.writeString(repository.resolve("README.md"), "main\n");
		git.git(repository, "commit", "-q", "-am", "main");
		commands.run(repository, List.of("merge", "other"));

		assertThat(commands.status(repository).orElseThrow().changes())
				.containsExactly(new Change("README.md", Optional.empty(), Kind.CONFLICT, Kind.CONFLICT));
	}

	@Test
	void aheadAndBehindTheUpstream() throws Exception {
		final Path remote = Files.createDirectories(dir.resolve("remote.git"));
		git.git(remote, "init", "-q", "--bare");
		final Path repository = git.repository(dir.resolve("repo"));
		git.git(repository, "remote", "add", "origin", remote.toString());
		git.git(repository, "push", "-q", "-u", "origin", "main");
		git.git(dir, "clone", "-q", remote.toString(), "other");
		Files.writeString(dir.resolve("other/theirs.md"), "t");
		git.git(dir.resolve("other"), "add", ".");
		git.git(dir.resolve("other"), "commit", "-q", "-m", "theirs");
		git.git(dir.resolve("other"), "push", "-q");
		Files.writeString(repository.resolve("mine.md"), "m");
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "mine");
		git.git(repository, "fetch", "-q");

		final GitStatus status = commands.status(repository).orElseThrow();

		assertThat(status.branch()).contains("main");
		assertThat(status.upstream()).contains(new Upstream("origin/main", false, 1, 1));
	}

	@Test
	void aDetachedHead() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		git.git(repository, "checkout", "-q", "--detach");

		assertThat(commands.status(repository).orElseThrow().branch()).isEmpty();
	}

	// the recent commits (f22 step 1)

	@Test
	void theRecentCommitsNewestFirstAtMostTheCount() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		for (final String name : List.of("two", "three")) {
			Files.writeString(repository.resolve(name + ".md"), name);
			git.git(repository, "add", ".");
			git.git(repository, "commit", "-q", "-m", "Add " + name);
		}

		assertThat(commands.log(repository, 2)).hasValueSatisfying(commits -> {
			assertThat(commits).extracting(Commit::subject).containsExactly("Add three", "Add two");
			assertThat(commits).extracting(Commit::author).containsOnly("Test");
			assertThat(commits.getFirst().hash()).hasSize(40).startsWith(commits.getFirst().shortHash());
		});
		assertThat(commands.log(repository, 10).orElseThrow()).hasSize(3);
	}

	@Test
	void noCommitsBeforeTheFirstAndNoneOutsideAWorkingTree() throws Exception {
		final Path fresh = Files.createDirectories(dir.resolve("new"));
		git.git(fresh, "init", "-q");

		assertThat(commands.log(fresh, 10)).contains(List.of());
		assertThat(commands.log(Files.createDirectories(dir.resolve("plain")), 10)).isEmpty();
		assertThat(commands.log(Files.createDirectories(git.repository(dir.resolve("repo")).resolve("sub")), 10)).isEmpty();
	}

	@Test
	void commitsNotInTheUpstreamAreNotPushed() throws Exception {
		final Path remote = Files.createDirectories(dir.resolve("remote.git"));
		git.git(remote, "init", "-q", "--bare");
		final Path repository = git.repository(dir.resolve("repo"));
		git.git(repository, "remote", "add", "origin", remote.toString());
		git.git(repository, "push", "-q", "-u", "origin", "main");
		Files.writeString(repository.resolve("mine.md"), "m");
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "mine");

		assertThat(commands.log(repository, 10).orElseThrow()).extracting(Commit::subject, Commit::notPushed)
				.containsExactly(tuple("mine", true), tuple("first", false));
	}

	@Test
	void withoutAnUpstreamNothingIsMarked() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		git.git(repository, "checkout", "-q", "--detach");

		assertThat(commands.log(repository, 10).orElseThrow()).extracting(Commit::notPushed).containsExactly(false);
	}

	// the diff of one changed file (f22 step 3)

	private FileDiff diff(final Path repository, final String path, final boolean staged) {
		return commands.diff(repository, DiffTarget.of(commands.status(repository).orElseThrow(), path, staged).orElseThrow());
	}

	private Path committed(final String file, final String content) throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.createDirectories(repository.resolve(file).getParent());
		Files.writeString(repository.resolve(file), content);
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "file");
		return repository;
	}

	@Test
	void stagedAndNotStagedAtOnce() throws Exception {
		final Path repository = committed("notes/plan.md", "a\nb\nc\n");
		Files.writeString(repository.resolve("notes/plan.md"), "a\nB\nc\n");
		git.git(repository, "add", ".");
		Files.writeString(repository.resolve("notes/plan.md"), "a\nB\nC\n");

		final FileDiff staged = diff(repository, "notes/plan.md", true);
		final FileDiff notStaged = diff(repository, "notes/plan.md", false);

		assertThat(staged.compared()).isEqualTo(FileDiff.Compared.STAGED);
		assertThat(staged.notShown()).isEmpty();
		assertThat(staged.hunks()).flatExtracting(FileDiff.Hunk::lines).containsExactly(Line.context(1, 1, "a"),
				Line.removed(2, "b"), Line.added(2, "B"), Line.context(3, 3, "c"));
		assertThat(notStaged.compared()).isEqualTo(FileDiff.Compared.NOT_STAGED);
		assertThat(notStaged.hunks()).flatExtracting(FileDiff.Hunk::lines).containsExactly(Line.context(1, 1, "a"),
				Line.context(2, 2, "B"), Line.removed(3, "c"), Line.added(3, "C"));
	}

	@Test
	void aNewFileIsAllAddedAndADeletedOneAllRemoved() throws Exception {
		final Path repository = committed("old.md", "x\ny\n");
		Files.writeString(repository.resolve("new file ü.md"), "one\ntwo\n");
		Files.delete(repository.resolve("old.md"));

		final FileDiff created = diff(repository, "new file ü.md", false);
		assertThat(created.compared()).isEqualTo(FileDiff.Compared.NEW);
		assertThat(created.hunks()).flatExtracting(FileDiff.Hunk::lines).containsExactly(Line.added(1, "one"), Line.added(2, "two"));
		assertThat(diff(repository, "old.md", false).hunks()).flatExtracting(FileDiff.Hunk::lines)
				.containsExactly(Line.removed(1, "x"), Line.removed(2, "y"));
	}

	@Test
	void aRenamedFileShowsItsOldNameAndItsChanges() throws Exception {
		final Path repository = committed("old.md", "1\n2\n3\n4\n5\n6\n7\n8\n");
		git.git(repository, "mv", "old.md", "new.md");
		Files.writeString(repository.resolve("new.md"), "1\n2\n3\n4\n5\n6\n7\neight\n");
		git.git(repository, "add", "new.md");

		final FileDiff renamed = diff(repository, "new.md", true);

		assertThat(renamed.renamedFrom()).contains("old.md");
		assertThat(renamed.hunks()).flatExtracting(FileDiff.Hunk::lines).contains(Line.removed(8, "8"), Line.added(8, "eight"));
	}

	@Test
	void stagedBeforeTheFirstCommit() throws Exception {
		final Path repository = Files.createDirectories(dir.resolve("new"));
		git.git(repository, "init", "-q");
		Files.writeString(repository.resolve("first.md"), "hello\n");
		git.git(repository, "add", ".");

		assertThat(diff(repository, "first.md", true).hunks()).flatExtracting(FileDiff.Hunk::lines)
				.containsExactly(Line.added(1, "hello"));
	}

	@Test
	void aConflictIsTheFileAgainstTheLastCommit() throws Exception {
		final Path repository = committed("plan.md", "base\n");
		git.git(repository, "checkout", "-q", "-b", "other");
		Files.writeString(repository.resolve("plan.md"), "theirs\n");
		git.git(repository, "commit", "-q", "-am", "theirs");
		git.git(repository, "checkout", "-q", "main");
		Files.writeString(repository.resolve("plan.md"), "ours\n");
		git.git(repository, "commit", "-q", "-am", "ours");
		commands.run(repository, List.of("merge", "other"));

		final FileDiff conflict = diff(repository, "plan.md", false);

		assertThat(conflict.compared()).isEqualTo(FileDiff.Compared.CONFLICT);
		assertThat(conflict.hunks()).flatExtracting(FileDiff.Hunk::lines)
				.contains(Line.added(1, "<<<<<<< HEAD"), Line.added(4, "theirs"));
	}

	@Test
	void aBinaryFileIsNotShownButItsSizes() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.write(repository.resolve("photo.jpg"), new byte[] {1, 0, 2, 0, 3});
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "photo");
		Files.write(repository.resolve("photo.jpg"), new byte[2000]);
		Files.write(repository.resolve("new.bin"), new byte[] {0, 0, 0});

		assertThat(diff(repository, "photo.jpg", false).notShown())
				.contains(new FileDiff.NotShown(FileDiff.Reason.BINARY, "Binary file: not shown (5 B → 2 KB)."));
		assertThat(diff(repository, "photo.jpg", false).hunks()).isEmpty();
		assertThat(diff(repository, "new.bin", false).notShown().orElseThrow().message())
				.isEqualTo("Binary file: not shown (new, 3 B).");
		Files.delete(repository.resolve("photo.jpg"));
		git.git(repository, "add", "photo.jpg");
		assertThat(diff(repository, "photo.jpg", true).notShown().orElseThrow().message())
				.isEqualTo("Binary file: not shown (deleted, 5 B).");
	}

	@Test
	void tooManyChangedLinesAreNotShownButCounted() throws Exception {
		final Path repository = committed("long.md", "x\n".repeat(1000));
		Files.writeString(repository.resolve("long.md"), "y\n".repeat(1001));

		assertThat(diff(repository, "long.md", false).notShown()).contains(new FileDiff.NotShown(FileDiff.Reason.TOO_LARGE,
				"Too large to show here: 1001 lines added, 1000 removed."));
	}

	@Test
	void twoThousandChangedLinesAreStillShown() throws Exception {
		final Path repository = committed("long.md", "x\n".repeat(1000));
		Files.writeString(repository.resolve("long.md"), "y\n".repeat(1000));

		assertThat(diff(repository, "long.md", false).notShown()).isEmpty();
	}

	@Test
	void aDiffOfMoreThanItsSizeLimitIsNotShown() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.writeString(repository.resolve("wide.md"), ("w".repeat(100 * 1024) + "\n").repeat(6));

		assertThat(diff(repository, "wide.md", false).notShown()).contains(new FileDiff.NotShown(FileDiff.Reason.TOO_LARGE,
				"Too large to show here: 6 lines added, 0 removed."));
	}

	@Test
	void aDiffOfExactlyItsSizeLimitIsShown() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		// a new file of one line: the diff is Git's header, then "+" and the line
		Files.writeString(repository.resolve("wide.md"), "w\n");
		final int overhead = git.diff(repository, "wide.md").getBytes(java.nio.charset.StandardCharsets.UTF_8).length - 1;
		Files.writeString(repository.resolve("wide.md"), "w".repeat(GitDiffs.MOST_BYTES - overhead) + "\n");

		assertThat(diff(repository, "wide.md", false).notShown()).isEmpty();
		Files.writeString(repository.resolve("wide.md"), "w".repeat(GitDiffs.MOST_BYTES - overhead + 1) + "\n");
		assertThat(diff(repository, "wide.md", false).notShown().orElseThrow().reason()).isEqualTo(FileDiff.Reason.TOO_LARGE);
	}

	@Test
	void aFileGoneSinceTheStatusIsAnErrorOfGit() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.writeString(repository.resolve("brief.md"), "x\n");
		final DiffTarget target = DiffTarget.of(commands.status(repository).orElseThrow(), "brief.md", false).orElseThrow();
		Files.delete(repository.resolve("brief.md"));

		assertThatThrownBy(() -> commands.diff(repository, target)).isInstanceOf(GitException.class);
	}

	@Test
	void aBinaryFileInConflict() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.write(repository.resolve("photo.jpg"), new byte[] {0, 1});
		git.git(repository, "add", ".");
		git.git(repository, "commit", "-q", "-m", "photo");
		git.git(repository, "checkout", "-q", "-b", "other");
		Files.write(repository.resolve("photo.jpg"), new byte[] {0, 2, 2});
		git.git(repository, "commit", "-q", "-am", "theirs");
		git.git(repository, "checkout", "-q", "main");
		Files.write(repository.resolve("photo.jpg"), new byte[] {0, 3, 3, 3});
		git.git(repository, "commit", "-q", "-am", "ours");
		commands.run(repository, List.of("merge", "other"));

		// Git keeps this side's version of a binary file: no difference to the last commit
		assertThat(diff(repository, "photo.jpg", false).notShown())
				.contains(new FileDiff.NotShown(FileDiff.Reason.NO_LINES, "No difference in the content."));
		Files.write(repository.resolve("photo.jpg"), new byte[] {0, 2, 2});
		assertThat(diff(repository, "photo.jpg", false).notShown().orElseThrow().message())
				.isEqualTo("Binary file: not shown (4 B → 3 B).");
	}

	@Test
	void textNotInUtf8IsNotShown() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		Files.write(repository.resolve("latin1.txt"), "Gr\u00fc\u00dfe\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));

		assertThat(diff(repository, "latin1.txt", false).notShown())
				.contains(new FileDiff.NotShown(FileDiff.Reason.NOT_UTF8, "Not UTF-8 text: not shown."));
	}

	@Test
	void onlyTheModeOrAnEmptyFileHasNoLines() throws Exception {
		final Path repository = committed("run.sh", "echo hi\n");
		git.git(repository, "update-index", "--chmod=+x", "run.sh");
		Files.writeString(repository.resolve("empty.md"), "");

		assertThat(diff(repository, "run.sh", true).notShown())
				.contains(new FileDiff.NotShown(FileDiff.Reason.NO_LINES, "Only the file's mode changed."));
		assertThat(diff(repository, "empty.md", false).notShown())
				.contains(new FileDiff.NotShown(FileDiff.Reason.NO_LINES, "No lines to show: the file is empty."));
	}

	@Test
	void onlyAChangedFileOnTheSideAskedForHasADiff() throws Exception {
		final Path repository = committed("plan.md", "a\n");
		Files.writeString(repository.resolve("plan.md"), "b\n");
		final GitStatus status = commands.status(repository).orElseThrow();

		assertThat(DiffTarget.of(status, "plan.md", false)).isPresent();
		assertThat(DiffTarget.of(status, "plan.md", true)).isEmpty();
		assertThat(DiffTarget.of(status, "README.md", false)).isEmpty();
		assertThat(DiffTarget.of(status, "nowhere.md", false)).isEmpty();
	}

	// running git safely (T4)

	@Test
	void aCommandThatTakesTooLongIsEnded() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		final GitCommands impatient = new GitCommands("git", Duration.ofMillis(500), MEGABYTE, git.environment());
		final long start = System.nanoTime();

		// a hanging remote, as an alias that runs a shell command
		assertThatThrownBy(() -> impatient.run(repository, List.of("-c", "alias.hang=!sleep 30", "hang")))
				.isInstanceOf(GitTimeoutException.class);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
	}

	/** For a caller that cannot wait as long as the setting allows; never longer than the setting. */
	@Test
	void aCallerMayWaitLessButNotLonger() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		final List<String> hang = List.of("-c", "alias.hang=!sleep 30", "hang");
		final Duration half = Duration.ofMillis(500);
		final GitCommands impatient = new GitCommands("git", half, MEGABYTE, git.environment());
		final long start = System.nanoTime();

		assertThatThrownBy(() -> commands.within(half).run(repository, hang)).isInstanceOf(GitTimeoutException.class);
		assertThatThrownBy(() -> impatient.within(Duration.ofSeconds(20)).run(repository, hang))
				.isInstanceOf(GitTimeoutException.class);

		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
		assertThat(commands.within(Duration.ofSeconds(10)).status(repository)).isPresent();
	}

	@Test
	void tooMuchOutputIsAnError() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));

		assertThatThrownBy(() -> commands.run(repository, List.of("-c", "alias.big=!head -c 3000000 /dev/zero", "big")))
				.isInstanceOf(GitException.class).hasMessageContaining("output");
	}

	@Test
	void outputUpToTheLimitIsKept() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));
		final GitCommands small = new GitCommands("git", Duration.ofSeconds(20), 1000, git.environment());

		assertThat(small.run(repository, List.of("-c", "alias.just=!head -c 1000 /dev/zero", "just")).output()).hasSize(1000);
		assertThatThrownBy(() -> small.run(repository, List.of("-c", "alias.over=!head -c 1001 /dev/zero", "over")))
				.isInstanceOf(GitException.class);
	}

	@Test
	void gitThatIsNotInstalledIsSaid() throws IOException {
		final GitCommands missing = new GitCommands("no-such-git-program", Duration.ofSeconds(5), MEGABYTE, git.environment());

		assertThatThrownBy(() -> missing.status(Files.createDirectories(dir.resolve("plain"))))
				.isInstanceOf(GitException.class).hasMessageContaining("no-such-git-program");
	}

	@Test
	void theResultHasExitCodeOutputAndGitsMessage() throws Exception {
		final Path repository = git.repository(dir.resolve("repo"));

		final GitCommands.Result result = commands.run(repository, List.of("log", "--format=%s", "no-such-branch"));

		assertThat(result.exitCode()).isNotZero();
		assertThat(result.errors()).contains("no-such-branch");
		assertThat(commands.run(repository, List.of("log", "--format=%s")).output()).isEqualTo("first\n");
	}

	@Test
	void pathsAreLiteral() throws Exception {
		// --literal-pathspecs: '*' is a file name, not a pattern
		final Path repository = git.repository(dir.resolve("repo"));
		Files.writeString(repository.resolve("a.md"), "a");

		commands.run(repository, List.of("add", "--", "*.md"));

		assertThat(commands.status(repository).orElseThrow().changes())
				.containsExactly(new Change("a.md", Optional.empty(), Kind.UNCHANGED, Kind.UNTRACKED));
	}

	// the environment of git (T4: never interactive, never another repository)

	@Test
	void gitNeverAsksAndActsOnlyOnTheGivenFolder() {
		final Map<String, String> environment = GitCommands.environment(Map.of("PATH", "/bin", "GIT_DIR", "/elsewhere/.git",
				"GIT_WORK_TREE", "/elsewhere", "GIT_INDEX_FILE", "/elsewhere/index"));

		assertThat(environment).containsEntry("PATH", "/bin").containsEntry("GIT_TERMINAL_PROMPT", "0")
				.containsEntry("GIT_SSH_COMMAND", "ssh -o BatchMode=yes")
				.doesNotContainKeys("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE");
	}

	@Test
	void anOwnSshCommandIsKept() {
		assertThat(GitCommands.environment(Map.of("GIT_SSH_COMMAND", "ssh -i key"))).containsEntry("GIT_SSH_COMMAND", "ssh -i key");
		assertThat(GitCommands.environment(Map.of("GIT_SSH", "/usr/bin/plink"))).doesNotContainKey("GIT_SSH_COMMAND");
	}
}
