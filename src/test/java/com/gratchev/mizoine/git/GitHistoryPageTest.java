package com.gratchev.mizoine.git;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasLength;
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
 * f22 step 2: the Git page shows the recent commits (D1), those not pushed marked (D2); API clients get them at
 * {@code /{repository}/.git/log} (D3). In {@code notes} 12 commits, the last one not pushed; guest has no Git access.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GitHistoryPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes")
			.folder("fresh")
			.file("plain/README.md", "no Git here")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [public]\n")
			.repository("fresh", "path: fresh\naccess:\n  artem: [\"/\"]\n")
			.repository("plain", "path: plain\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@BeforeAll
	static void history() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path remote = Files.createDirectories(REPOSITORIES.path("remote.git"));
		git.git(remote, "init", "-q", "--bare");
		final Path notes = git.repository(REPOSITORIES.path("notes"));
		for (int i = 2; i <= 11; i++) {
			Files.writeString(notes.resolve(i + ".md"), "x");
			git.git(notes, "add", ".");
			git.git(notes, "commit", "-q", "-m", "Note " + i);
		}
		git.git(notes, "remote", "add", "origin", remote.toString());
		git.git(notes, "push", "-q", "-u", "origin", "main");
		Files.writeString(notes.resolve("plan.md"), "plan");
		git.git(notes, "add", ".");
		git.git(notes, "commit", "-q", "-m", "Plan <draft> & more");
		git.git(Files.createDirectories(REPOSITORIES.path("fresh")), "init", "-q");
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	GitHistoryPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void thePageShowsTheLastTenCommitsTheNewOneNotPushed() throws Exception {
		mockMvc.perform(get("/notes/.git/").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Recent commits")))
				.andExpect(content().string(containsString("Plan &lt;draft&gt; &amp; more")))
				.andExpect(content().string(containsString("not pushed")))
				.andExpect(content().string(containsString("Note 3")))
				// the tenth is "Note 3": "Note 2" and "first" are older
				.andExpect(content().string(not(containsString("Note 2<"))))
				.andExpect(content().string(not(containsString(">first<"))))
				.andExpect(content().string(containsString("<time datetime=")));
	}

	@Test
	void beforeTheFirstCommitThePageSaysSo() throws Exception {
		mockMvc.perform(get("/fresh/.git/").with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("No commits yet.")))
				.andExpect(content().string(not(containsString("Recent commits"))));
	}

	@Test
	void apiClientsGetTheCommitsAsJson() throws Exception {
		mockMvc.perform(get("/notes/.git/log").with(loggedInAs(ARTEM)).accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(10)))
				.andExpect(jsonPath("$[0].subject").value("Plan <draft> & more"))
				.andExpect(jsonPath("$[0].notPushed").value(true))
				.andExpect(jsonPath("$[0].author").value("Test"))
				.andExpect(jsonPath("$[0].hash").value(hasLength(40)))
				.andExpect(jsonPath("$[1].notPushed").value(false));
		mockMvc.perform(get("/notes/.git/log").param("count", "100").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(12)));
		mockMvc.perform(get("/notes/.git/log").param("count", "1").with(loggedInAs(ARTEM)))
				.andExpect(jsonPath("$", hasSize(1)));
		mockMvc.perform(get("/fresh/.git/log").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void aCountOutsideOneToAHundredIsRefused() throws Exception {
		for (final String count : new String[] {"0", "101", "-1", "many"}) {
			mockMvc.perform(get("/notes/.git/log").param("count", count).with(loggedInAs(ARTEM)))
					.andExpect(status().isBadRequest());
		}
	}

	@Test
	void withoutGitAccessOrGitThereIsNoHistory() throws Exception {
		mockMvc.perform(get("/notes/.git/log").with(loggedInAs(GUEST))).andExpect(status().isNotFound());
		mockMvc.perform(get("/plain/.git/log").with(loggedInAs(ARTEM))).andExpect(status().isConflict());
	}
}
