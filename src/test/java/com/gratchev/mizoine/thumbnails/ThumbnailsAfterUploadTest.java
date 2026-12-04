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
import java.nio.file.Files;
import java.nio.file.Path;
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
import com.gratchev.mizoine.repositories.RepositoryChange;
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
	private final Thumbnails thumbnails;

	ThumbnailsAfterUploadTest(@Autowired final MockMvc mockMvc, @Autowired final Thumbnails thumbnails) {
		this.mockMvc = mockMvc;
		this.thumbnails = thumbnails;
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

	@Test
	void onlyAWrittenPictureOrPdfThatIsThereStartsAJob() throws IOException {
		final Path root = REPOSITORIES.path("notes");
		Files.writeString(root.resolve("inbox/todo.txt"), "text");
		Files.write(root.resolve("inbox/scan.jpg"), encode(marked(40, 20), "jpg"));

		assertThat(thumbnails.written(new RepositoryChange("notes", root, List.of("inbox", "scan.jpg")))).isPresent();
		assertThat(thumbnails.written(new RepositoryChange("notes", root, List.of("inbox", "todo.txt")))).isEmpty();
		assertThat(thumbnails.written(new RepositoryChange("notes", root, List.of("inbox", "gone.jpg")))).isEmpty();
		assertThat(thumbnails.written(new RepositoryChange("notes", root, List.of()))).isEmpty();
	}
}
