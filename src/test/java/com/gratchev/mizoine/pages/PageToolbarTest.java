package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.git.TestGit;

/**
 * Step 92 (D120): every page has its actions in one toolbar right under its heading, the primary action first; the
 * folder page's forms open under it on demand; the folder's tags are at one place, under the heading, as links to
 * their search.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PageToolbarTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

	/** The label of each button or button-like link, in the order of the page. */
	private static final Pattern LABEL = Pattern.compile("<span class=\"label\">([^<]+)</span>");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	/** A Git working tree with a staged change (the Commit form shows) and an inbox (From inbox shows). */
	@BeforeAll
	static void gitWithChanges() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path notes = git.repository(REPOSITORIES.path("notes"));
		Files.createDirectories(notes.resolve("inbox"));
		Files.createDirectories(notes.resolve("projects"));
		Files.writeString(notes.resolve("inbox/photo.jpg"), "photo");
		Files.writeString(notes.resolve("projects/.tags"), "project\nstatus:open\n");
		Files.writeString(notes.resolve("projects/plan.md"), "# Plan\n\ntext\n");
		git.git(notes, "add", ".");
		git.git(notes, "commit", "-q", "-m", "files");
		Files.writeString(notes.resolve("projects/plan.md"), "# Plan, staged");
		git.git(notes, "add", ".");
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	PageToolbarTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	/** The page's toolbar: the first one after the frame, up to its end. */
	private static String toolbar(final String page) {
		final int start = page.indexOf("<div class=\"toolbar", page.indexOf("</header>"));
		assertThat(start).as("a toolbar").isNotNegative();
		return page.substring(start, page.indexOf("</div>", start));
	}

	private static List<String> labels(final String html) {
		return LABEL.matcher(html).results().map(match -> match.group(1)).toList();
	}

	@Test
	void theFolderPagesToolbarIsUnderTheHeadingWithTheMainActionFirst() throws Exception {
		final String page = page("/notes/projects/");
		final String toolbar = toolbar(page);

		assertThat(page.indexOf("</h1>")).isLessThan(page.indexOf(toolbar));
		assertThat(labels(toolbar)).containsExactly("New file", "Upload", "New folder", "From inbox", "Tags",
				"Add description", "Upload from phone");
		assertThat(toolbar).contains("<button type=\"button\" class=\"primary\" data-opens=\"new-file\"");
		// without the script nothing there acts: the bar shows with it
		assertThat(toolbar).startsWith("<div class=\"toolbar\" hidden>");
	}

	@Test
	void theFolderPagesFormsAreUnderTheToolbarHiddenUntilOpened() throws Exception {
		final String page = page("/notes/projects/");
		final int toolbar = page.indexOf(toolbar(page));
		final int content = page.indexOf("data-file=\"plan.md\"");

		for (final String form : List.of("<form id=\"new-file\" hidden", "<form id=\"upload\" hidden>",
				"<form id=\"new-folder\" hidden>", "<section id=\"from-inbox\" hidden", "<form id=\"tags\" hidden>",
				"<section id=\"phone-upload\" hidden>")) {
			assertThat(page.indexOf(form)).as(form).isGreaterThan(toolbar).isLessThan(content);
		}
		// one message area for the page
		assertThat(page).contains("<p class=\"notice\" role=\"status\"></p>");
	}

	/** f16 step 1 (D1, D2): where the user may write, the inbox too, a field to drop files on, under the toolbar. */
	@Test
	void aFolderPageWhereTheUserMayWriteHasTheDropFieldUnderTheToolbar() throws Exception {
		for (final String url : List.of("/notes/projects/", "/notes/inbox/")) {
			final String page = page(url);

			// without the script nothing there acts: the field shows with it
			assertThat(page.indexOf("<div class=\"drop\" hidden>")).as(url).isGreaterThan(page.indexOf(toolbar(page)))
					.isLessThan(page.indexOf("<form id=\"upload\" hidden>"));
		}
	}

	@Test
	void theFolderPagesTagsAreLinksToTheirSearchUnderTheHeading() throws Exception {
		final String page = page("/notes/projects/");

		assertThat(page).contains("<p class=\"tags\" data-search=\"/notes/.search\">Tags: "
				+ "<a class=\"tag\" href=\"/notes/.search?q=%23project\">project</a> "
				+ "<a class=\"tag\" href=\"/notes/.search?q=%23status:open\">status:open</a></p>");
		assertThat(page.indexOf("class=\"tags\"")).isLessThan(page.indexOf(toolbar(page)));
		// a folder without tags where the user may write: the place for the first one
		assertThat(page("/notes/")).contains("<p class=\"tags\" data-search=\"/notes/.search\" hidden=\"hidden\">Tags: </p>");
	}

	/** Step 93 (D126): one dialog for Rename, Move, Delete and Replace, instead of the browser's boxes. */
	@Test
	void theFolderPageHasOneDialogForItsQuestions() throws Exception {
		final String page = page("/notes/projects/");
		final int dialog = page.indexOf("<dialog id=\"ask\" aria-labelledby=\"ask-heading\">");

		assertThat(dialog).isNotNegative();
		final String markup = page.substring(dialog, page.indexOf("</dialog>", dialog));
		assertThat(markup).contains("<form method=\"dialog\">", "<input type=\"text\" name=\"value\"",
				"<p class=\"hint\" role=\"status\">", "<span class=\"label\">Cancel</span>");
		assertThat(labels(markup)).containsExactly("OK", "Cancel");
	}

	@Test
	void theMarkdownPageHasEditFirstAndRaw() throws Exception {
		final String page = page("/notes/projects/plan.md");
		final String toolbar = toolbar(page);

		assertThat(labels(toolbar)).containsExactly("Edit", "Raw");
		assertThat(toolbar).contains("<a class=\"button primary\" href=\"/ui/editor.html?file=/notes/projects/plan.md\"")
				.contains("<a class=\"button\" href=\"plan.md?raw\"");
		// the breadcrumbs lead to the folder
		assertThat(page).doesNotContain(">Folder</a>");
		assertThat(page.indexOf(toolbar)).isLessThan(page.indexOf("<main>"));
	}

	@Test
	void theEditorHasSaveFirstUnderItsHeading() throws Exception {
		final String page = mockMvc.perform(get("/ui/editor.html")).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		final String toolbar = toolbar(page);

		assertThat(page.indexOf("</h1>")).isLessThan(page.indexOf(toolbar));
		// f18 step 3: then the switch for pasting (shown for Markdown files only)
		assertThat(labels(toolbar)).containsExactly("Save", "Reload", "Text", "HTML");
		assertThat(toolbar).contains("<button id=\"save\" type=\"button\" class=\"primary\"");
	}

	@Test
	void gitHasPullAndPushUnderItsHeadingAndCommitAsTheMainActionOfItsForm() throws Exception {
		final String page = page("/notes/.git/");
		final String toolbar = toolbar(page);

		assertThat(page.indexOf("</h1>")).isLessThan(page.indexOf(toolbar));
		assertThat(labels(toolbar)).containsExactly("Pull", "Push");
		assertThat(page).contains("<button type=\"submit\" class=\"primary\" title=\"Commit the staged changes\">");
	}

	/**
	 * Checked on the phone (step 98): a bar of two actions has room for their words; the message field takes the
	 * width there is, not a fixed one; the changed files are a list of lines, each box first, without bullets.
	 */
	@Test
	void gitFitsThePhone() throws Exception {
		final String page = page("/notes/.git/");

		assertThat(toolbar(page)).startsWith("<div class=\"toolbar few\">");
		assertThat(page).contains("<textarea id=\"message\" name=\"message\" rows=\"3\" required></textarea>")
				.contains("<ul class=\"changes\"><li><label><input type=\"checkbox\" name=\"path\" value=\"projects/plan.md\">")
				.contains("<span class=\"kind\">modified</span>");
		// no plain bullet list below the frame
		assertThat(page.substring(page.indexOf("</header>"))).doesNotContain("<ul><li");
	}

	@Test
	void theSearchIndexHasUpdateAndReindexPerRow() throws Exception {
		final String page = page("/notes/.search/index");

		assertThat(labels(toolbar(page))).containsExactly("Update", "Reindex");
		assertThat(Pattern.compile("<td><div class=\"toolbar\">").matcher(page).results().map(MatchResult::group))
				.hasSize(1);
	}
}
