package com.gratchev.mizoine;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.password;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The editor end to end: the real {@code ui/editor/editor.js} in Node ({@code src/test/js/e2e/editor-flow.mjs})
 * against the real server, with a browser's session (form login, cookies, CSRF header): load, save, save again.
 * Step 66 (D76): the editor never creates a file, neither at a path that does not exist nor after the file was
 * deleted while it was open. Also through a proxy that weakens ETags as compressing proxies and CDNs do (bug 2026-11-23: behind Cloudflare
 * every save was "changed elsewhere").
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class EditorEndToEndTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("tree/notes")
			.repository("tree", "path: tree\n" + TestRepositories.ARTEM_EVERYTHING);
	private static final Path FILE = REPOSITORIES.path("tree/notes/plan.md");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteTree() throws IOException {
		REPOSITORIES.delete();
	}

	private final int port;

	EditorEndToEndTest(@LocalServerPort final int port) {
		this.port = port;
	}

	@ParameterizedTest
	@ValueSource(strings = {"direct", "behind a proxy that weakens ETags"})
	void loadSaveAndSaveAgain(final String route) throws Exception {
		Files.writeString(FILE, "# Plan\r\nold\r\n");
		final List<String> steps;
		if (route.equals("direct")) {
			steps = runEditor("http://127.0.0.1:" + port, "edit", "/tree/notes/plan.md");
		} else {
			try (WeakeningProxy proxy = new WeakeningProxy(port)) {
				steps = runEditor(proxy.baseUrl(), "edit", "/tree/notes/plan.md");
			}
		}

		assertThat(steps).as(route).containsExactly("login 302", "load loaded", "save-1 saved", "save-2 saved", "puts 2",
				"done");
		assertThat(Files.readString(FILE)).isEqualTo("# Plan\r\nsecond ü\r\n");
	}

	@Test
	void aLinkToAMissingFileCreatesNothing() throws Exception {
		// e.g. a link from elsewhere: /ui/editor.html?file=/tree/notes/run.sh
		final List<String> steps = runEditor("http://127.0.0.1:" + port, "missing", "/tree/notes/run.sh");

		assertThat(steps).containsExactly("login 302", "load missing", "save-1 not-loaded", "puts 0", "done");
		assertThat(REPOSITORIES.path("tree/notes/run.sh")).doesNotExist();
	}

	@Test
	void aFileDeletedWhileOpenIsNotCreatedAgain() throws Exception {
		final Path file = REPOSITORIES.path("tree/notes/gone.md");
		Files.writeString(file, "# Gone\n");

		final List<String> steps = runEditor("http://127.0.0.1:" + port, "deleted", "/tree/notes/gone.md");

		// the one PUT sent has the loaded version, which a missing file never matches
		assertThat(steps).containsExactly("login 302", "load loaded", "delete 204", "save-1 conflict", "reload missing",
				"save-2 not-loaded", "puts 1", "done");
		assertThat(file).doesNotExist();
	}

	/** f18 step 3: pasted HTML becomes Markdown with the browser's session alone (no CSRF token, D5). */
	@Test
	void pastedHtmlBecomesMarkdown() throws Exception {
		final List<String> steps = runEditor("http://127.0.0.1:" + port, "paste", "/tree/notes/plan.md",
				"<h2>Grüße</h2><p>A <em>word</em></p>", "");

		assertThat(steps).containsExactly("login 302", "paste converted \"## Grüße\\n\\nA *word*\\n\"", "done");
	}

	/** @return the lines the script printed */
	private static List<String> runEditor(final String baseUrl, final String scenario, final String file)
			throws IOException, InterruptedException {
		return runEditor(baseUrl, scenario, file, "# Plan\nfirst\n", "# Plan\nsecond ü\n");
	}

	private static List<String> runEditor(final String baseUrl, final String scenario, final String file,
			final String first, final String second) throws IOException, InterruptedException {
		final Process node = new ProcessBuilder("node", "src/test/js/e2e/editor-flow.mjs", baseUrl, ARTEM, password(ARTEM),
				scenario, file, first, second)
				.redirectErrorStream(true)
				.start();
		if (!node.waitFor(60, TimeUnit.SECONDS)) {
			node.destroyForcibly();
			throw new AssertionError("the editor flow did not finish");
		}
		return new String(node.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
	}
}
