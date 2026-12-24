package com.gratchev.mizoine.repositories;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gratchev.mizoine.TestRepositories;

/** f30 steps 2 and 3: a folder with nothing in it: the hint in the JSON listing, and the paths on the folder page. */
@SpringBootTest
@AutoConfigureMockMvc
class FolderPathsPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/projects/my house/README.md", "# The house\n\nSee [the plan](plan.md).\n")
			.file("notes/projects/my house/.tags", "status:open\n")
			.file("notes/projects/my house/meta.yaml", "author: bob\ncreated: 2026-07-14\n")
			.file("notes/albums/summer/sea.png", "not really")
			.file("notes/albums/summer/.tags", "sea\n")
			.file("notes/mails/old/.tags", "unpacked:email\n")
			.file("notes/mails/old/old.eml", "From: bob@example.com\r\nSubject: Old\r\n\r\nHi\r\n")
			.file("notes/inbox/new/a.txt", "a")
			.file("notes/other/inbox/a.txt", "a")
			.file("notes/other/inbox/sub/a.txt", "a")
			.file("notes/full/a.txt", "a")
			.file("notes/full/sub/a.txt", "a")
			.folder("notes/empty")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [projects/my house, full/sub]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.thumbnails.dir", () -> REPOSITORIES.path("thumbnails").toString());
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	FolderPathsPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	private ResultActions json(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.APPLICATION_JSON));
	}

	/** The card with this name as its link's text. */
	private static String card(final String page, final String name) {
		final int link = page.indexOf(">" + name + "</a>");
		assertThat(link).as(name).isNotNegative();
		return page.substring(page.lastIndexOf("<li", link), page.indexOf("</li>", link));
	}

	/** D6: the names stay the direct subfolders; the hint only where it is true. */
	@Test
	void theListingSaysWhichSubfoldersHaveNothingInThem() throws Exception {
		json(ARTEM, "/notes/")
				.andExpect(jsonPath("$.folders").value(contains("albums", "empty", "full", "inbox",
						"mails", "other", "projects")))
				.andExpect(jsonPath("$.details.projects.bare").value(true))
				.andExpect(jsonPath("$.details.empty.bare").value(true))
				.andExpect(jsonPath("$.details.inbox.bare").value(true))
				.andExpect(jsonPath("$.details.full.bare").doesNotExist());
		json(ARTEM, "/notes/projects/").andExpect(jsonPath("$.details['my house'].bare").doesNotExist());
		json(ARTEM, "/notes/full/").andExpect(jsonPath("$.details['a.txt'].bare").doesNotExist());
	}

	/** It says nothing of the files the user may not see. */
	@Test
	void aFolderAboveAGrantIsBareForThatUser() throws Exception {
		json(GUEST, "/notes/").andExpect(jsonPath("$.details.full.bare").value(true));
	}

	@Test
	void aPathsCardIsItsLastFoldersCard() throws Exception {
		final String card = card(page(ARTEM, "/notes/"), "projects/my house");

		assertThat(card).contains("data-folder=\"projects/my house\"", "href=\"projects/my%20house/\"", "fa-folder",
				"<strong>The house</strong>", "<span class=\"tag\">status:open</span>", "2026-07-14 · bob",
				"href=\"projects/my%20house/plan.md\"");
	}

	@Test
	void aUserWithADeepGrantSeesThePathWithoutActions() throws Exception {
		final String page = page(GUEST, "/notes/");

		assertThat(card(page, "projects/my house")).contains("<strong>The house</strong>", "status:open")
				.doesNotContain("data-folder");
		assertThat(card(page, "full/sub")).contains("href=\"full/sub/\"");
	}

	@Test
	void aPictureFolderBelowIsADocument() throws Exception {
		final String card = card(page(ARTEM, "/notes/"), "albums/summer");

		assertThat(card).contains("class=\"card document\"", "data-folder=\"albums/summer\"", "href=\"albums/summer/\"",
				"<span class=\"tag\">sea</span>", "No preview yet.");
		json(ARTEM, "/notes/.thumbnails/").andExpect(jsonPath("$.folders['albums/summer']['sea.png'].state").exists());
	}

	/** The picture and the facts of the mail unpacked before there were any: both below a skipped folder. */
	@Test
	void updatePreviewsGoesAsFarAsThePage() throws Exception {
		mockMvc.perform(post("/notes/.thumbnails/").with(loggedInAs(ARTEM)).contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isAccepted()).andExpect(jsonPath("$.total").value(2));
	}

	@Test
	void theInboxHasItsOwnIcon() throws Exception {
		assertThat(card(page(ARTEM, "/notes/"), "inbox")).contains("fa-solid fa-inbox").doesNotContain("fa-folder");
		assertThat(card(page(ARTEM, "/notes/"), "other/inbox")).contains("fa-solid fa-folder").doesNotContain("fa-inbox");
	}
}
