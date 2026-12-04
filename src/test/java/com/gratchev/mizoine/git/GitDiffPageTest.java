package com.gratchev.mizoine.git;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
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

import com.gratchev.mizoine.TestRepositories;

/**
 * f22 step 4: the diff of a changed file on a page of its own (D4, D7), or why it is not shown (D5); JSON for API
 * clients. In {@code real}: {@code notes/plan.md} staged and changed again, a new file, a picture; guest has Git
 * access only (D8), visitor none.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GitDiffPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("real")
			.file("plain/README.md", "no Git here")
			.repository("real", "path: real\naccess:\n  artem: [\"/\"]\n  guest: [.git]\n")
			.repository("plain", "path: plain\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@BeforeAll
	static void changes() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path real = git.repository(REPOSITORIES.path("real"));
		Files.createDirectories(real.resolve("notes"));
		Files.writeString(real.resolve("notes/plan.md"), "# Plan\nbuy <milk>\ncall Anna\n");
		Files.write(real.resolve("photo.jpg"), new byte[] {1, 0, 2});
		git.git(real, "add", ".");
		git.git(real, "commit", "-q", "-m", "files");
		Files.writeString(real.resolve("notes/plan.md"), "# Plan\nbuy <oat milk> & bread\ncall Anna\n");
		git.git(real, "add", ".");
		Files.writeString(real.resolve("notes/plan.md"), "# Plan\nbuy <oat milk> & bread\ncall Anna today\n");
		Files.writeString(real.resolve("notes/idea ü.md"), "an idea\n");
		Files.write(real.resolve("photo.jpg"), new byte[2048]);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	GitDiffPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void theStagedChangesWithTheirLinesAndNumbers() throws Exception {
		mockMvc.perform(get("/real/.git/diff/notes/plan.md").param("staged", "").with(loggedInAs(ARTEM))
				.accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("notes/plan.md")))
				.andExpect(content().string(containsString("Staged")))
				.andExpect(content().string(containsString("buy &lt;milk&gt;")))
				.andExpect(content().string(containsString("buy &lt;oat milk&gt; &amp; bread")))
				.andExpect(content().string(containsString("class=\"removed\"")))
				.andExpect(content().string(containsString("class=\"added\"")))
				// the staged side only: "today" is not staged yet
				.andExpect(content().string(not(containsString("today"))))
				.andExpect(content().string(containsString("href=\"/real/notes/plan.md\"")))
				.andExpect(content().string(containsString("href=\"/real/.git/\"")));
	}

	@Test
	void theChangesNotStagedYet() throws Exception {
		mockMvc.perform(get("/real/.git/diff/notes/plan.md").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Not staged")))
				.andExpect(content().string(containsString("call Anna today")))
				.andExpect(content().string(not(containsString("buy &lt;milk&gt;"))));
	}

	@Test
	void aNewFileWithAnyName() throws Exception {
		mockMvc.perform(get("/real/.git/diff/notes/idea ü.md").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("New file")))
				.andExpect(content().string(containsString("an idea")));
	}

	@Test
	void aBinaryFileSaysWhy() throws Exception {
		mockMvc.perform(get("/real/.git/diff/photo.jpg").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Binary file: not shown (3 B → 2 KB).")))
				.andExpect(content().string(containsString("Open the file")));
	}

	@Test
	void apiClientsGetTheDiffAsJson() throws Exception {
		mockMvc.perform(get("/real/.git/diff/notes/plan.md").param("staged", "").with(loggedInAs(ARTEM))
				.accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.path").value("notes/plan.md"))
				.andExpect(jsonPath("$.compared").value("STAGED"))
				.andExpect(jsonPath("$.hunks", hasSize(1)))
				.andExpect(jsonPath("$.hunks[0].lines[1].kind").value("REMOVED"))
				.andExpect(jsonPath("$.hunks[0].lines[1].oldNumber").value(2))
				.andExpect(jsonPath("$.hunks[0].lines[2].text").value("buy <oat milk> & bread"))
				.andExpect(jsonPath("$.notShown").doesNotExist());
		mockMvc.perform(get("/real/.git/diff/photo.jpg").with(loggedInAs(ARTEM)).accept(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.notShown.reason").value("BINARY"))
				.andExpect(jsonPath("$.hunks", hasSize(0)));
	}

	@Test
	void gitAccessAloneShowsTheChangesButNoLinkToTheFile() throws Exception {
		mockMvc.perform(get("/real/.git/diff/notes/plan.md").with(loggedInAs(GUEST)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("call Anna today")))
				.andExpect(content().string(not(containsString("href=\"/real/notes/plan.md\""))));
	}

	@Test
	void onlyAChangedFileOnTheSideAskedForHasADiff() throws Exception {
		mockMvc.perform(get("/real/.git/diff/README.md").with(loggedInAs(ARTEM))).andExpect(status().isNotFound());
		mockMvc.perform(get("/real/.git/diff/notes/missing.md").with(loggedInAs(ARTEM))).andExpect(status().isNotFound());
		mockMvc.perform(get("/real/.git/diff/photo.jpg").param("staged", "").with(loggedInAs(ARTEM)))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/real/.git/diff/notes/").with(loggedInAs(ARTEM))).andExpect(status().isNotFound());
	}

	@Test
	void withoutGitAccessOrGitThereIsNoDiff() throws Exception {
		mockMvc.perform(get("/plain/.git/diff/README.md").with(loggedInAs(GUEST))).andExpect(status().isNotFound());
		mockMvc.perform(get("/plain/.git/diff/README.md").with(loggedInAs(ARTEM)).accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isConflict());
	}
}
