package com.gratchev.mizoine;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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

import com.gratchev.mizoine.git.TestGit;

/**
 * Step 97: the start page leads with a search field over all repositories; each repository is a card with its
 * description's title, Inbox (n) and Git (n), each only where the user may see it. In {@code notes} artem may do
 * everything; guest may read only {@code public} (no Git, no root README, no inbox).
 */
@SpringBootTest
@AutoConfigureMockMvc
class StartPageCardsTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/public")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [public]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	/** A root README, an inbox with one item, and one change for Git. */
	@BeforeAll
	static void gitInboxAndReadme() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path notes = git.repository(REPOSITORIES.path("notes"));
		Files.writeString(notes.resolve("README.md"), "# Our notes\n\nAll of them.\n");
		git.git(notes, "add", ".");
		git.git(notes, "commit", "-q", "-m", "readme");
		Files.createDirectories(notes.resolve("inbox"));
		Files.writeString(notes.resolve("inbox/photo.jpg"), "photo");
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	StartPageCardsTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String startPage(final String user) throws Exception {
		return mockMvc.perform(get("/").with(loggedInAs(user)).accept(MediaType.TEXT_HTML)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
	}

	private static String card(final String page, final String repository) {
		final int start = page.indexOf("<li class=\"card\" data-repository=\"" + repository + "\">");
		assertThat(start).as(repository).isNotNegative();
		return page.substring(start, page.indexOf("</li>", start));
	}

	@Test
	void aSearchOverAllRepositoriesComesFirst() throws Exception {
		final String page = startPage(ARTEM);

		assertThat(page.indexOf("<form class=\"search-all\" method=\"get\" action=\"/.search\" role=\"search\">"))
				.isGreaterThan(page.indexOf("</h1>")).isLessThan(page.indexOf("<ul class=\"repositories\">"));
		// the technical page after the repositories, no longer in front
		assertThat(page.indexOf("<a href=\"/.search/index\">")).isGreaterThan(page.indexOf("<ul class=\"repositories\">"));
	}

	@Test
	void eachRepositoryIsACardWithItsTitleInboxAndGit() throws Exception {
		final String card = card(startPage(ARTEM), "notes");

		assertThat(card).contains("<a href=\"notes/\">notes</a>", "<strong>Our notes</strong>")
				.contains("<a class=\"inbox\" href=\"/notes/inbox/\" title=\"Inbox: 1 item to sort\">")
				.contains("<a class=\"git\" href=\"/notes/.git/\" title=\"Git: 1 change\">");
	}

	@Test
	void aCardShowsOnlyWhatTheUserMaySee() throws Exception {
		assertThat(card(startPage(GUEST), "notes")).contains("<a href=\"notes/\">notes</a>")
				.doesNotContain("Our notes", "class=\"inbox\"", "class=\"git\"");
	}
}
