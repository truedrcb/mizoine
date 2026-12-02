package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

import com.gratchev.mizoine.TestBrowser;
import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.git.TestGit;

/**
 * Step 36a–36b (D90, D91): one frame on every server page: Mizoine, the place as breadcrumbs, search, the user and
 * Log out, the Git link with the number of changes, Copy link; and the error pages in it, revealing nothing (D2).
 * artem may access everything in {@code notes} (a Git working tree with two changes); guest only {@code notes/public}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FrameTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [public]\n")
			.repository("secret", "path: notes\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@BeforeAll
	static void gitWithTwoChanges() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path notes = git.repository(REPOSITORIES.path("notes"));
		Files.createDirectories(notes.resolve("public/a b"));
		Files.createDirectories(notes.resolve("public/index"));
		Files.writeString(notes.resolve("public/a b/plan ü.md"), "# Plan");
		git.git(notes, "add", ".");
		git.git(notes, "commit", "-q", "-m", "files");
		Files.writeString(notes.resolve("public/a b/plan ü.md"), "# Plan, changed");
		Files.writeString(notes.resolve("public/new.md"), "new");
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	FrameTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString();
	}

	private static final String CRUMBS = "<nav class=\"crumbs\" aria-label=\"Where you are\">";
	private static final Pattern MENU_LINK = Pattern.compile("<a href=\"([^\"]+)\"><i [^>]+></i> ([^<]+)</a>");

	/** The logo (an SVG of the first Mizoine's identicon) and the name, leading to the start page. */
	private static final String HOME = "<a class=\"home\" href=\"/\"><img class=\"logo\" src=\"/ui/mizoine.svg\" alt=\"\" "
			+ "width=\"24\" height=\"24\"> Mizoine</a>";

	@Test
	void theLogoIsServedWithoutLoginAndTheEditorShowsItToo() throws Exception {
		final var logo = mockMvc.perform(get("/ui/mizoine.svg")).andReturn().getResponse();
		assertThat(logo.getStatus()).isEqualTo(200);
		assertThat(logo.getContentType()).isEqualTo("image/svg+xml");
		assertThat(logo.getContentAsString()).startsWith("<svg ").contains("fill=\"#90d88c\"");
		assertThat(mockMvc.perform(get("/ui/editor.html")).andReturn().getResponse().getContentAsString()).contains(HOME);
	}

	@Test
	void everyPageHasTheFrame() throws Exception {
		for (final String url : new String[] {"/", "/notes/", "/notes/public/", "/notes/public/a%20b/plan%20%C3%BC.md",
			"/notes/.search?q=plan", "/.search?q=plan", "/notes/.git/", "/notes/.search/index", "/.search/index"}) {
			final String html = page(ARTEM, url);
			assertThat(html).as(url)
					.contains("<header class=\"frame\">", HOME)
					.contains("<span class=\"user\">artem</span>")
					.contains("<form class=\"logout\" method=\"post\" action=\"/logout\">", "name=\"_csrf\"")
					.contains("<button type=\"button\" class=\"copy-link\" hidden title=\"Copy link\">")
					.contains("<script type=\"module\" src=\"/ui/frame.js\"></script>");
		}
	}

	@Test
	void breadcrumbsAreTheWayToThePlaceEachALinkEncodedAsItsUrl() throws Exception {
		// step 94: the "/" between them comes from the stylesheet, which shortens a long way on narrow screens
		assertThat(page(GUEST, "/notes/public/a%20b/plan%20%C3%BC.md")).contains(CRUMBS
				+ "<a href=\"/notes/\">notes</a><a href=\"/notes/public/\">public</a>"
				+ "<a href=\"/notes/public/a%20b/\">a b</a><a href=\"/notes/public/a%20b/plan%20%C3%BC.md\">plan ü.md</a></nav>");
		// technical pages by their name
		assertThat(page(ARTEM, "/notes/.search?q=plan")).contains("<a href=\"/notes/\">notes</a><a href=\"/notes/.search\">Search</a>");
		assertThat(page(ARTEM, "/notes/.git/")).contains("<a href=\"/notes/\">notes</a><a href=\"/notes/.git/\">Git</a>");
		assertThat(page(ARTEM, "/notes/.search/index")).contains("<a href=\"/notes/\">notes</a><a href=\"/notes/.search\">Search</a>"
				+ "<a href=\"/notes/.search/index\">Index</a>");
		assertThat(page(ARTEM, "/.search/index")).contains("<a href=\"/.search\">Search</a><a href=\"/.search/index\">Index</a>");
		// a folder named like a technical page is a folder
		assertThat(page(GUEST, "/notes/public/index/")).contains("<a href=\"/notes/public/index/\">index</a></nav>");
		// the start page has no place
		assertThat(page(ARTEM, "/")).contains(CRUMBS + "</nav>");
	}

	@Test
	void theSearchFieldSearchesThisRepositoryOrAll() throws Exception {
		assertThat(page(GUEST, "/notes/public/")).contains("<form class=\"search\" method=\"get\" action=\"/notes/.search\" role=\"search\">");
		assertThat(page(GUEST, "/")).contains("<form class=\"search\" method=\"get\" action=\"/.search\" role=\"search\">");
	}

	@Test
	void theGitLinkWithTheNumberOfChangesOnlyWithGitAccess() throws Exception {
		// step 94 (D122): the number as a badge, so that on a phone the icon and the number suffice
		assertThat(page(ARTEM, "/notes/public/")).contains("<a class=\"git\" href=\"/notes/.git/\" title=\"Git: 2 changes\">"
				+ "<i class=\"fa-solid fa-code-branch\" aria-hidden=\"true\"></i><span class=\"label\">Git</span> <span class=\"badge\">2</span></a>");
		assertThat(page(GUEST, "/notes/public/")).doesNotContain("class=\"git\"");
		// the start page's frame (its cards show each repository's Git link, step 97)
		final String start = page(ARTEM, "/");
		assertThat(start.substring(0, start.indexOf("</header>"))).doesNotContain("class=\"git\"");
	}

	/** Step 94: the frame's parts in one order, so that the stylesheet can lay them out by width (D122). */
	@Test
	void thePartsOfTheFrameInOrder() throws Exception {
		final String page = page(ARTEM, "/notes/public/");
		final List<String> parts = List.of("class=\"home\"", "class=\"crumbs\"", "class=\"search\"",
				"class=\"git\"", "class=\"menu\"", "class=\"copy-link\"", "class=\"user\"", "class=\"logout\"");

		assertThat(parts.stream().map(page::indexOf).toList()).allSatisfy(index -> assertThat(index).isNotNegative())
				.isSorted();
	}

	/** Step 94 (D125): one menu with the repository's pages, only those the user may use. */
	@Test
	void theRepositoryMenuLinksItsPagesTheUserMayUse() throws Exception {
		assertThat(menu(page(ARTEM, "/notes/public/"))).containsExactly("/notes/.search Search", "/notes/.tags/ Tags",
				"/notes/.git/ Git", "/notes/.search/index Search index");
		// no Git access
		assertThat(menu(page(GUEST, "/notes/public/"))).containsExactly("/notes/.search Search", "/notes/.tags/ Tags",
				"/notes/.search/index Search index");
		// no repository: no menu
		assertThat(page(ARTEM, "/")).doesNotContain("class=\"menu\"");
	}

	@Test
	void logOutNamesTheUserInItsTooltip() throws Exception {
		assertThat(page(GUEST, "/")).contains("<button type=\"submit\" title=\"Log out guest\"><i class=\"fa-solid "
				+ "fa-right-from-bracket\" aria-hidden=\"true\"></i><span class=\"label\">Log out</span></button>");
	}

	/** The links of the repository menu: their URL and text. */
	private static List<String> menu(final String page) {
		final int start = page.indexOf("<details class=\"menu\">");
		assertThat(start).as("the menu").isNotNegative();
		return MENU_LINK.matcher(page.substring(start, page.indexOf("</details>", start))).results()
				.map(link -> link.group(1) + " " + link.group(2)).toList();
	}

	@Test
	void logOutEndsTheSession() throws Exception {
		final TestBrowser browser = TestBrowser.login(mockMvc, GUEST);
		final String start = browser.page("/");

		mockMvc.perform(browser.form("/logout", start)).andExpect(redirectedUrl("/login?logout"));
	}
}
