package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Map;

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
 * Step 96 (D127, D128): each page's heading names the current thing (the path is in the breadcrumbs); dates as
 * {@code <time datetime>} with the exact instant, its UTC form as text (a script makes it local); states in words, not
 * codes; an empty folder says what to do.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WordsAndDatesTest {

	private static final Instant CHANGED = Instant.parse("2026-11-30T13:05:00Z");
	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/projects/photo.jpg", "a photo")
			.folder("notes/projects/empty")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.search.index-dir", () -> REPOSITORIES.path("search-index").toString());
	}

	@BeforeAll
	static void gitAndDates() throws Exception {
		new TestGit(REPOSITORIES.path("home")).repository(REPOSITORIES.path("notes"));
		Files.setLastModifiedTime(REPOSITORIES.path("notes/projects/photo.jpg"), FileTime.from(CHANGED));
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	WordsAndDatesTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	@Test
	void eachHeadingNamesTheCurrentThing() throws Exception {
		final Map<String, String> headings = Map.of(
				"/notes/", "<h1>notes</h1>",
				"/notes/projects/", "<h1>projects</h1>",
				"/notes/.search?q=photo", "<h1>Search</h1>",
				"/notes/.tags/", "<h1>Tags</h1>",
				"/notes/.git/", "<h1>Git</h1>",
				"/notes/.search/index", "<h1>Search index</h1>",
				"/.search/index", "<h1>Search indexes</h1>");
		// "Not found" on the error page: ErrorPagesTest (a real server renders error pages)
		for (final Map.Entry<String, String> heading : headings.entrySet()) {
			assertThat(page(ARTEM, heading.getKey())).as(heading.getKey()).contains(heading.getValue());
		}
	}

	@Test
	void datesAreTheExactInstantShownInUtcUntilTheScriptMakesThemLocal() throws Exception {
		final String page = page(ARTEM, "/notes/projects/");

		assertThat(page).contains("<small class=\"details\">7 B · <time datetime=\"2026-11-30T13:05:00Z\">2026-11-30 13:05 UTC</time></small>")
				.contains("<script type=\"module\" src=\"/ui/times.js\"></script>");
	}

	@Test
	void theSearchIndexShowsItsStateInWordsAndItsDatesAsTimes() throws Exception {
		final String page = page(ARTEM, "/notes/.search/index");

		assertThat(page).containsPattern("<td><span class=\"badge ?[a-z]*\">(Not indexed yet|Being rebuilt|Up to date|Out of date)</span>")
				.doesNotContainPattern(">(not-indexed|needs-reindexing|reindexing|indexed)\\b");
	}

	@Test
	void anEmptyFolderSaysWhatToDoWhereTheUserMayWrite() throws Exception {
		assertThat(page(ARTEM, "/notes/projects/empty/")).contains("<p class=\"empty\">Nothing here yet: upload files or create a note.</p>");
	}
}
