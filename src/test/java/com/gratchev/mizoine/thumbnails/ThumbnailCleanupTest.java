package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.gratchev.mizoine.TestRepositories;

/**
 * Step 106: how much space a repository's thumbnails take, and removing those of files that are gone; on the
 * repository's search index page, for users with the whole repository (as reindexing, D56).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ThumbnailCleanupTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/photos")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [photos]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.thumbnails.dir", () -> REPOSITORIES.path("thumbnails").toString());
		registry.add("mizoine.search.index-dir", () -> REPOSITORIES.path("search-index").toString());
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;
	private final Thumbnails thumbnails;

	ThumbnailCleanupTest(@Autowired final MockMvc mockMvc, @Autowired final Thumbnails thumbnails) {
		this.mockMvc = mockMvc;
		this.thumbnails = thumbnails;
	}

	@Test
	void theSpaceIsShownAndTheThumbnailsOfFilesThatAreGoneAreRemoved() throws Exception {
		for (final String name : List.of("kept.jpg", "gone.jpg")) {
			Files.write(REPOSITORIES.path("notes/photos/" + name), encode(marked(40, 20), "jpg"));
			assertThat(thumbnails.make(ARTEM, "notes", List.of("photos", name))).isTrue();
		}
		Files.delete(REPOSITORIES.path("notes/photos/gone.jpg"));

		mockMvc.perform(get("/notes/.thumbnail-cache").with(loggedInAs(ARTEM)).accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk()).andExpect(jsonPath("$.files").value(2)).andExpect(jsonPath("$.unused").value(1))
				.andExpect(jsonPath("$.bytes").isNumber());
		final String page = mockMvc.perform(get("/notes/.search/index").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(page).containsPattern("<p>Thumbnails of 2 files, \\d+ (B|KB)\\. 1 of them for files that are gone\\.</p>")
				.contains("<form method=\"post\" action=\"/notes/.thumbnail-cache/cleanup\">",
						"<span class=\"label\">Remove unused</span>");

		mockMvc.perform(post("/notes/.thumbnail-cache/cleanup").with(loggedInAs(ARTEM)).with(csrf())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED))
				.andExpect(status().isSeeOther()).andExpect(redirectedUrl("/notes/.search/index"))
				.andExpect(flash().attribute("outcome", "Removed the thumbnails of 1 file that is gone."));

		mockMvc.perform(post("/notes/.thumbnail-cache/cleanup").with(loggedInAs(ARTEM)).contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk()).andExpect(jsonPath("$.removed").value(0))
				.andExpect(jsonPath("$.usage.files").value(1)).andExpect(jsonPath("$.usage.unused").value(0));
		assertThat(mockMvc.perform(get("/notes/.search/index").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
				.containsPattern("<p>Thumbnails of 1 file, \\d+ (B|KB)\\.</p>").doesNotContain("Remove unused");
	}

	@Test
	void onlyAUserWithTheWholeRepositorySeesOrRemovesThem() throws Exception {
		mockMvc.perform(get("/notes/.thumbnail-cache").with(loggedInAs(GUEST)).accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isNotFound());
		mockMvc.perform(post("/notes/.thumbnail-cache/cleanup").with(loggedInAs(GUEST)).contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isNotFound());
		assertThat(mockMvc.perform(get("/notes/.search/index").with(loggedInAs(GUEST)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Thumbnails");
	}
}
