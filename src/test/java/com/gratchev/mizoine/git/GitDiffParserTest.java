package com.gratchev.mizoine.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.git.FileDiff.Hunk;
import com.gratchev.mizoine.git.FileDiff.Line;
import com.gratchev.mizoine.git.GitDiffParser.Counts;

/** f22 step 3: the diff of one file, read from {@code git diff} output (recorded here, no Git needed). */
class GitDiffParserTest {

	private static final String HEADER = """
			diff --git a/notes/plan.md b/notes/plan.md
			index 1111111..2222222 100644
			--- a/notes/plan.md
			+++ b/notes/plan.md
			""";

	@Test
	void hunksWithTheirLinesAndNumbers() {
		final String diff = HEADER + """
				@@ -1,3 +1,3 @@ # Plan
				 one
				-two
				+zwei
				 three
				@@ -10,2 +10,3 @@
				 ten
				+ten and a half
				 eleven
				""";

		assertThat(GitDiffParser.hunks(diff)).containsExactly(
				new Hunk("@@ -1,3 +1,3 @@ # Plan", List.of(
						Line.context(1, 1, "one"), Line.removed(2, "two"), Line.added(2, "zwei"), Line.context(3, 3, "three"))),
				new Hunk("@@ -10,2 +10,3 @@", List.of(
						Line.context(10, 10, "ten"), Line.added(11, "ten and a half"), Line.context(11, 12, "eleven"))));
	}

	@Test
	void aHunkOfOneLineHasNoCount() {
		assertThat(GitDiffParser.hunks(HEADER + "@@ -0,0 +1 @@\n+only\n"))
				.containsExactly(new Hunk("@@ -0,0 +1 @@", List.of(Line.added(1, "only"))));
	}

	@Test
	void noNewlineAtTheEndIsANote() {
		final String diff = HEADER + "@@ -1 +1 @@\n-old\n\\ No newline at end of file\n+new\n";

		assertThat(GitDiffParser.hunks(diff).getFirst().lines()).containsExactly(
				Line.removed(1, "old"), Line.note("No newline at end of file"), Line.added(1, "new"));
	}

	@Test
	void linesThatLookLikeHeadersAreText() {
		final String diff = HEADER + "@@ -1,2 +1,2 @@\n--- not a header\n+++ nor this\n @@ -5 +5 @@ context\n";

		assertThat(GitDiffParser.hunks(diff).getFirst().lines()).containsExactly(
				Line.removed(1, "-- not a header"), Line.added(1, "++ nor this"), Line.context(2, 2, "@@ -5 +5 @@ context"));
	}

	@Test
	void anEmptyLineInAHunkIsAnEmptyContextLine() {
		// some tools strip the trailing space of an empty context line
		assertThat(GitDiffParser.hunks(HEADER + "@@ -1,2 +1,2 @@\n\n-a\n+b\n").getFirst().lines())
				.containsExactly(Line.context(1, 1, ""), Line.removed(2, "a"), Line.added(2, "b"));
	}

	@Test
	void aModeChangeOrRenameAloneHasNoHunks() {
		assertThat(GitDiffParser.hunks("diff --git a/run.sh b/run.sh\nold mode 100644\nnew mode 100755\n")).isEmpty();
		assertThat(GitDiffParser.modeOnly("diff --git a/run.sh b/run.sh\nold mode 100644\nnew mode 100755\n")).isTrue();
		assertThat(GitDiffParser.modeOnly("diff --git a/x b/x\nnew file mode 100644\nindex 0000000..e69de29\n")).isFalse();
		assertThat(GitDiffParser.modeOnly("")).isFalse();
	}

	@Test
	void unicodeText() {
		assertThat(GitDiffParser.hunks(HEADER + "@@ -1 +1 @@\n-Grüße\n+Привет «мир»\n").getFirst().lines())
				.containsExactly(Line.removed(1, "Grüße"), Line.added(1, "Привет «мир»"));
	}

	@Test
	void aDiffMayStartWithItsFirstHunk() {
		assertThat(GitDiffParser.hunks("@@ -1 +1 @@\n-a\n+b\n")).containsExactly(
				new Hunk("@@ -1 +1 @@", List.of(Line.removed(1, "a"), Line.added(1, "b"))));
	}

	@Test
	void aLineOfNoKnownKindInAHunkIsAnError() {
		assertThatThrownBy(() -> GitDiffParser.hunks(HEADER + "@@ -1 +1 @@\n*what\n")).isInstanceOf(GitException.class);
	}

	@Test
	void aHunkHeaderOfAnotherFormIsAnError() {
		assertThatThrownBy(() -> GitDiffParser.hunks(HEADER + "@@ nonsense @@\n x\n")).isInstanceOf(GitException.class);
	}

	@Test
	void theCountsOfAddedAndRemovedLines() {
		assertThat(GitDiffParser.counts("12\t3\tnotes/plan.md\n")).contains(new Counts(12, 3));
		assertThat(GitDiffParser.counts("4\t0\told.md => new.md\n")).contains(new Counts(4, 0));
		assertThat(GitDiffParser.counts("0\t0\trun.sh\n")).contains(new Counts(0, 0));
		assertThat(GitDiffParser.counts("")).contains(new Counts(0, 0));
	}

	@Test
	void aBinaryFileHasNoCounts() {
		assertThat(GitDiffParser.counts("-\t-\tphoto.jpg\n")).isEqualTo(Optional.empty());
	}
}
