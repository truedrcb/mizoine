package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

import com.gratchev.mizoine.TestRepositories;
import com.jayway.jsonpath.JsonPath;

/**
 * Step 104 (D141): a picture or PDF uploaded through Mizoine gets its thumbnails at once, in the background, as the
 * search index takes Mizoine's own writes. Files changed by hand still need Update previews.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ThumbnailsAfterUploadTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/inbox")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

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

	ThumbnailsAfterUploadTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String state(final String file) throws Exception {
		return JsonPath.read(mockMvc.perform(get("/notes/.thumbnails/inbox/" + file).with(loggedInAs(ARTEM))
				.accept(MediaType.APPLICATION_JSON)).andReturn().getResponse().getContentAsString(), "$.state");
	}

	@Test
	void anUploadedPictureGetsItsThumbnailWithoutBeingAsked() throws Exception {
		mockMvc.perform(put("/notes/inbox/receipt.jpg").with(loggedInAs(ARTEM)).content(encode(marked(400, 200), "jpg")))
				.andExpect(status().isCreated());

		String state = state("receipt.jpg");
		for (int i = 0; i < 100 && !"ready".equals(state); i++) {
			Thread.sleep(50);
			state = state("receipt.jpg");
		}
		assertThat(state).isEqualTo("ready");
	}

	@Test
	void aTextFileGetsNone() throws Exception {
		mockMvc.perform(put("/notes/inbox/note.md").with(loggedInAs(ARTEM)).content("# Note")).andExpect(status().isCreated());

		Thread.sleep(200);
		assertThat(REPOSITORIES.path("thumbnails/notes/inbox/note.md")).doesNotExist();
	}
}
