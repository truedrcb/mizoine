package com.gratchev.mizoine;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.password;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Step 80 end to end: the real {@code ui/folder/folder.js} in Node ({@code src/test/js/e2e/inbox-flow.mjs}) against
 * the real server, with the default inbox name: three photos from the inbox into a new folder here; a note whose
 * name exists here stays in the inbox (D30).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class InboxEndToEndTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("box/inbox/IMG 1.jpg", "one")
			.file("box/inbox/IMG 2.jpg", "two")
			.file("box/inbox/IMG 3.jpg", "three")
			.file("box/inbox/note.md", "from the inbox")
			.file("box/projects/note.md", "already here")
			.repository("box", "path: box\n" + TestRepositories.ARTEM_EVERYTHING);

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteTree() throws IOException {
		REPOSITORIES.delete();
	}

	private final int port;

	InboxEndToEndTest(@LocalServerPort final int port) {
		this.port = port;
	}

	@Test
	void threePhotosIntoANewFolderHereAndANoteWhoseNameExistsStays() throws Exception {
		final Process node = new ProcessBuilder("node", "src/test/js/e2e/inbox-flow.mjs", "http://127.0.0.1:" + port,
				ARTEM, password(ARTEM), "/box/projects/").redirectErrorStream(true).start();
		if (!node.waitFor(60, TimeUnit.SECONDS)) {
			node.destroyForcibly();
			throw new AssertionError("the inbox flow did not finish");
		}
		final List<String> steps = new String(node.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();

		assertThat(steps).containsExactly("login 302", "inbox /box/inbox/ Inbox: 4 items to sort",
				"list IMG 1.jpg, IMG 2.jpg, IMG 3.jpg, note.md", "receipt /box/projects/Receipt/ renamed, renamed, renamed",
				"note note.md exists", "done");
		try (var files = Files.list(REPOSITORIES.path("box/projects/Receipt"))) {
			assertThat(files.map(file -> file.getFileName().toString())).containsExactlyInAnyOrder(
					"IMG 1.jpg", "IMG 2.jpg", "IMG 3.jpg");
		}
		assertThat(Files.readString(REPOSITORIES.path("box/inbox/note.md"))).isEqualTo("from the inbox");
		assertThat(Files.readString(REPOSITORIES.path("box/projects/note.md"))).isEqualTo("already here");
	}
}
