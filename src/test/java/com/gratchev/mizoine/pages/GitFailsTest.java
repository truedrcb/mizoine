package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.git.GitCommands;

/**
 * The frame's Git link counts the changes (step 36a), but no page depends on it: with a Git that hangs (a slow disk, a
 * lock), the pages come soon, the link without its number. Found in the code review of 2026-12-24: every page of the
 * repository was an error 500, the error page too.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GitFailsTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/plan.md", "# Plan\n")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");
	private static final String LINK = "href=\"/notes/.git/\" title=\"Git\"";

	@TestConfiguration
	static class HangingGit {

		@Bean
		@Primary
		GitCommands hangingGitCommands() throws IOException {
			return new GitCommands(hangingGit(REPOSITORIES.path("git")).toString(), Duration.ofSeconds(60), 1024, Map.of());
		}
	}

	/** A program that takes far longer than any page may. */
	static Path hangingGit(final Path file) throws IOException {
		Files.writeString(file, "#!/bin/sh\nexec /bin/sleep 90\n");
		return Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"));
	}

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	GitFailsTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void theStartPageAndFolderPagesComeWithoutTheNumber() throws Exception {
		for (final String url : new String[] {"/", "/notes/"}) {
			final long start = System.nanoTime();
			final MockHttpServletResponse page = mockMvc.perform(get(url).with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
					.andReturn().getResponse();

			assertThat(page.getStatus()).as(url).isEqualTo(200);
			assertThat(page.getContentAsString()).as(url).contains("/notes/", LINK);
			assertThat(Duration.ofNanos(System.nanoTime() - start)).as(url).isLessThan(Duration.ofSeconds(15));
		}
	}
}
