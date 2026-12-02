package com.gratchev.mizoine.repositories;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;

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

/**
 * Step 62: a folder's tags in its listing and at {@code ?tags}. artem may read everything; guest only
 * {@code projects/shared}, so {@code projects} is only on guest's way to it (D4) and shows guest no tags.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FolderTagsTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/.tags", "root-tag")
			.file("notes/projects/.tags", "project status:active")
			.file("notes/projects/shared/.tags", "shared")
			.file("notes/projects/shared/sub/.tags", "sub-tag")
			.file("notes/projects/shared/plain/note.md", "no tags here")
			.file("notes/projects/shared/plan.md", "# Plan")
			.file("notes/private/.tags", "secret")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [projects/shared]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	FolderTagsTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private ResultActions json(final String user, final String url) throws Exception {
		return mockMvc.perform(get(url).with(loggedInAs(user)).accept(MediaType.APPLICATION_JSON));
	}

	@Test
	void theListingHasTheFolderAndSubfolderTags() throws Exception {
		json(GUEST, "/notes/projects/shared/")
				.andExpect(jsonPath("$.tags", contains("shared")))
				.andExpect(jsonPath("$.folderTags.sub", contains("sub-tag")))
				// a subfolder without tags is not named
				.andExpect(jsonPath("$.folderTags.plain").doesNotExist());
		json(ARTEM, "/notes/")
				.andExpect(jsonPath("$.tags", contains("root-tag")))
				.andExpect(jsonPath("$.folderTags.projects", contains("project", "status:active")))
				.andExpect(jsonPath("$.folderTags.private", contains("secret")));
	}

	@Test
	void foldersOnlyOnTheWayShowNoTags() throws Exception {
		json(GUEST, "/notes/projects/")
				.andExpect(jsonPath("$.tags", empty()))
				// shared is guest's own: its tags show
				.andExpect(jsonPath("$.folderTags.shared", contains("shared")));
		json(GUEST, "/notes/")
				.andExpect(jsonPath("$.tags", empty()))
				.andExpect(jsonPath("$.folderTags", anEmptyMap()));
	}

	@Test
	void theTagsOfOneFolder() throws Exception {
		json(GUEST, "/notes/projects/shared/?tags")
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.tags", contains("shared")))
				.andExpect(header().exists("ETag"));
		// without an Accept header too, as API clients send it
		mockMvc.perform(get("/notes/projects/shared/?tags").with(loggedInAs(GUEST)))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
		json(GUEST, "/notes/projects/shared/plain/?tags")
				.andExpect(jsonPath("$.tags", empty()))
				.andExpect(header().doesNotExist("ETag"));
		json(GUEST, "/notes/projects/?tags").andExpect(status().isOk()).andExpect(jsonPath("$.tags", empty()));
	}

	@Test
	void notVisibleFoldersAndFiles() throws Exception {
		json(GUEST, "/notes/private/?tags").andExpect(status().isNotFound());
		json(GUEST, "/notes/missing/?tags").andExpect(status().isNotFound());
		json(GUEST, "/notes/projects/shared/plan.md?tags")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Tags are for folders: a folder's path ends with '/'."));
		// step 70 (D81): the tags file itself is a text file like any other, no longer hidden
		mockMvc.perform(get("/notes/projects/shared/.tags").with(loggedInAs(ARTEM))).andExpect(status().isOk());
	}

	@Test
	void theFolderPageShowsTheTags() throws Exception {
		final String page = mockMvc.perform(get("/notes/projects/shared/").with(loggedInAs(GUEST)))
				.andReturn().getResponse().getContentAsString();

		// step 92: its own, each a link to its search, as on a Markdown page; a subfolder's in its preview
		assertThat(page).contains("<a class=\"tag\" href=\"/notes/.search?q=%23shared\">shared</a>",
				"<span class=\"tag\">sub-tag</span>");
	}

	/** Step 36f (D94): a Markdown page shows its folder's tags, each a link to its search. */
	@Test
	void aMarkdownPageShowsItsFoldersTags() throws Exception {
		final String page = mockMvc.perform(get("/notes/projects/shared/plan.md").with(loggedInAs(GUEST))
				.accept(MediaType.TEXT_HTML)).andReturn().getResponse().getContentAsString();

		assertThat(page).contains("<p class=\"tags\">Tags: <a class=\"tag\" href=\"/notes/.search?q=%23shared\">shared</a></p>");
		final String untagged = mockMvc.perform(get("/notes/projects/shared/plain/note.md").with(loggedInAs(GUEST))
				.accept(MediaType.TEXT_HTML)).andReturn().getResponse().getContentAsString();
		assertThat(untagged).doesNotContain("class=\"tags\"");
	}

	/** Step 36f: where the user may write, the folder page edits its tags (the script shows the form). */
	@Test
	void theFolderPageHasTheTagsFormWhereTheUserMayWrite() throws Exception {
		final String shared = mockMvc.perform(get("/notes/projects/shared/").with(loggedInAs(GUEST))
				.accept(MediaType.TEXT_HTML)).andReturn().getResponse().getContentAsString();
		assertThat(shared).contains("<form id=\"tags\" hidden>", "<datalist id=\"tags-in-use\"></datalist>");
		final String above = mockMvc.perform(get("/notes/projects/").with(loggedInAs(GUEST))
				.accept(MediaType.TEXT_HTML)).andReturn().getResponse().getContentAsString();
		assertThat(above).doesNotContain("id=\"tags\"");
	}
}
