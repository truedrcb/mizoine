package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.password;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.gratchev.mizoine.TestRepositories;

/**
 * Step 36b (D91): the error pages in the frame, on a real server (only a servlet container forwards to them).
 * They say what is known and reveal nothing more than a 404 (D2): a repository the user may not see is not named.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class ErrorPagesTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/public")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [public]\n")
			.repository("secret", "path: notes\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final int port;
	private final HttpClient browser = HttpClient.newBuilder().cookieHandler(new CookieManager())
			.followRedirects(HttpClient.Redirect.NEVER).build();

	ErrorPagesTest(@LocalServerPort final int port) {
		this.port = port;
	}

	private HttpResponse<String> get(final String path) throws IOException, InterruptedException {
		return browser.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
				.header("Accept", "text/html").build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> post(final String path, final String form) throws IOException, InterruptedException {
		return browser.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
				.header("Accept", "text/html").header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
	}

	/** Logs in as guest through the login form, as a browser does. */
	@BeforeEach
	void login() throws Exception {
		final Matcher token = Pattern.compile("name=\"_csrf\" type=\"hidden\" value=\"([^\"]+)\"").matcher(get("/login").body());
		assertThat(token.find()).isTrue();
		assertThat(post("/login", "username=" + GUEST + "&password=" + URLEncoder.encode(password(GUEST), StandardCharsets.UTF_8)
				+ "&_csrf=" + token.group(1)).statusCode()).isEqualTo(302);
	}

	@Test
	void notFoundSaysSoInTheFrameWithTheWayBack() throws Exception {
		final HttpResponse<String> missing = get("/notes/public/missing.md");

		assertThat(missing.statusCode()).isEqualTo(404);
		// step 96 (D127): the heading in words, not the number
		assertThat(missing.body()).contains("<header class=\"frame\">", "<h1>Not found</h1>", "<p class=\"notice refused\" role=\"status\">Not found, or no access.</p>")
				.contains("<nav class=\"crumbs\" aria-label=\"Where you are\"><a href=\"/notes/\">notes</a></nav>")
				.contains("<span class=\"user\">guest</span>")
				// only the repository: the rest of the requested path is not confirmed
				.doesNotContain("missing.md");
	}

	@Test
	void aRepositoryTheUserMayNotSeeIsNotNamed() throws Exception {
		final HttpResponse<String> hidden = get("/secret/x.md");

		assertThat(hidden.statusCode()).isEqualTo(404);
		assertThat(hidden.body()).contains("Not found, or no access.", "<nav class=\"crumbs\" aria-label=\"Where you are\"></nav>").doesNotContain("secret");
	}

	/** Without login: the frame without a user, and nothing to log out from. */
	@Test
	void anErrorWithoutLoginHasTheFrameWithoutAUser() throws Exception {
		final HttpResponse<String> rejected = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
				URI.create("http://127.0.0.1:" + port + "/notes/%2e%2e/x")).header("Accept", "text/html").build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(rejected.statusCode()).isEqualTo(400);
		assertThat(rejected.body()).contains("<header class=\"frame\">", "The request could not be answered.")
				.doesNotContain("Log out", "class=\"user\"");
	}

	@Test
	void aFormWithoutItsTokenSaysToReload() throws Exception {
		final HttpResponse<String> refused = post("/logout", "");

		assertThat(refused.statusCode()).isEqualTo(403);
		assertThat(refused.body()).contains("<header class=\"frame\">", "This page was open too long, or the form came "
				+ "from elsewhere: reload the page and try again.");
	}
}
