package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;

/** f30 step 1 (D1–D4, D7): which paths stand in a folder's list in place of its subfolders with nothing in them. */
class ShownFoldersTest {

	private final Path root;
	private final ShownFolders shown;

	ShownFoldersTest(@TempDir final Path base) throws IOException {
		this.root = Files.createDirectories(base.resolve("notes"));
		Files.writeString(base.resolve("notes.yaml"), """
				path: notes
				access:
				  alice: ["/"]
				  bob: [a/b/granted]
				  carol: [a/b/granted, a/c/d/granted, a/e]
				  dave: [inbox/deep/mine]
				""");
		final RepositoryFiles files = new RepositoryFiles(
				new RepositoryRegistry(base, new RepositoryFileParser(), user -> true, null), new RepositoryWriter());
		this.shown = new ShownFolders(files, new Inbox(files, "inbox"));
	}

	private void file(final String path) throws IOException {
		Files.createDirectories(root.resolve(path).getParent());
		Files.writeString(root.resolve(path), "x");
	}

	private void folder(final String path) throws IOException {
		Files.createDirectories(root.resolve(path));
	}

	private List<String> shown(final String user, final String... folder) {
		return shown.in(user, "notes", List.of(folder)).stream().map(path -> String.join("/", path)).toList();
	}

	@Test
	void theSubfoldersStandWhereTheFolderWithoutFilesStood() throws IOException {
		file("archive/old.md");
		file("projects/house/plan.md");
		file("projects/garden/plan.md");
		file("recipes/soup.md");

		assertThat(shown("alice")).containsExactly("archive", "projects/garden", "projects/house", "recipes");
	}

	@Test
	void aFolderWithAFileTagsOrFactsStays() throws IOException {
		file("file/a.txt");
		file("file/sub/a.txt");
		file("tags/.tags");
		file("tags/sub/a.txt");
		file("facts/meta.yaml");
		file("facts/sub/a.txt");

		assertThat(shown("alice")).containsExactly("facts", "file", "tags");
	}

	@Test
	void anEmptyFolderStays() throws IOException {
		folder("empty");
		folder("parent/empty");

		assertThat(shown("alice")).containsExactly("empty", "parent/empty");
	}

	@Test
	void whatTheUserMayNotSeeDoesNotCount() throws IOException {
		file("projects/.DS_Store");
		file("projects/.git/config");
		file("projects/house/plan.md");
		file("only-hidden/.DS_Store");

		assertThat(shown("alice")).containsExactly("only-hidden", "projects/house");
	}

	/** D2: the list does not grow with every level. */
	@Test
	void deeperOnlyWhileThereIsOneSubfolder() throws IOException {
		file("one/two/three/a.txt");
		file("many/fork/x/a.txt");
		file("many/fork/y/a.txt");
		file("many/single/z/a.txt");

		assertThat(shown("alice")).containsExactly("many/fork", "many/single/z", "one/two/three");
	}

	@Test
	void theRuleIsTheSameInEveryFolder() throws IOException {
		file("top/a.txt");
		file("top/projects/house/plan.md");

		assertThat(shown("alice", "top")).containsExactly("projects/house");
	}

	/** D2: the files on the way are not the user's to know of. */
	@Test
	void theWayToAGrantLeadsDownToIt() throws IOException {
		file("a/secret.txt");
		file("a/b/secret.txt");
		file("a/b/granted/a.txt");
		file("a/other/a.txt");

		assertThat(shown("bob")).containsExactly("a/b/granted");
		assertThat(shown("bob", "a")).containsExactly("b/granted");
	}

	@Test
	void theWaysToSeveralGrantsForkAtAnyLevel() throws IOException {
		file("a/b/granted/a.txt");
		folder("a/c/d/granted/x");
		folder("a/c/d/granted/y");
		file("a/e/single/a.txt");

		assertThat(shown("carol")).containsExactly("a/b/granted", "a/c/d/granted", "a/e/single");
	}

	/** D7. */
	@Test
	void theInboxStaysOneLine() throws IOException {
		file("inbox/mail/a.eml");
		file("inbox/photo/a.jpg");
		file("inbox/deep/mine/a.txt");
		file("projects/inbox/x/a.txt");

		assertThat(shown("alice")).containsExactly("inbox", "projects/inbox/x");
		assertThat(shown("dave")).containsExactly("inbox");
	}

	/** Else a link up would make a path without an end. */
	@Test
	void aLinkIsNeverPassed() throws IOException {
		folder("loop");
		Files.createSymbolicLink(root.resolve("loop/up"), root);
		file("real/sub/a.txt");
		Files.createSymbolicLink(root.resolve("link"), root.resolve("real"));

		assertThat(shown("alice")).containsExactly("link", "loop/up", "real/sub");
	}

	@Test
	void aFolderTheUserMayNotEnterIsNotFound() throws IOException {
		file("a/other/a.txt");

		assertThatThrownBy(() -> shown("bob", "a", "other")).isInstanceOf(NotVisibleException.class);
	}
}
