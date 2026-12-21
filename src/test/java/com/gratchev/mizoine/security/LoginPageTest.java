package com.gratchev.mizoine.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * f24 step 1: the login page of Mizoine's own (D1), each field and "Remember me" with its label, and what happened
 * said in words (D2).
 */
@SpringBootTest(properties = {
		"mizoine.login-limit.max-failures=2",
		"mizoine.login-limit.window=5m"})
@AutoConfigureMockMvc
class LoginPageTest {

	private static final String WRONG = "Wrong user name or password.";
	private static final String LOGGED_OUT = "You are logged out.";
	private static final String TOO_MANY = "Too many attempts: try again in ";
	private static final Pattern LABEL = Pattern.compile("<label\\b[^>]*>(.*?)</label>", Pattern.DOTALL);

	private final MockMvc mockMvc;

	LoginPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private MockHttpServletResponse answer(final MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.accept(MediaType.TEXT_HTML)).andReturn().getResponse();
	}

	private String page(final String url) throws Exception {
		final MockHttpServletResponse response = answer(get(url));
		assertThat(response.getStatus()).as(url).isEqualTo(200);
		return response.getContentAsString(StandardCharsets.UTF_8);
	}

	/** @return the content of the label that holds the field of this name */
	private static String labelOf(final String html, final String field) {
		final Matcher label = LABEL.matcher(html);
		while (label.find()) {
			if (label.group(1).contains("name=\"" + field + "\"")) {
				return label.group(1);
			}
		}
		throw new AssertionError("no label around " + field + " in " + html);
	}

	@Test
	void looksLikeMizoineWithoutTheFrame() throws Exception {
		assertThat(page("/login")).contains("<link rel=\"stylesheet\" href=\"/ui/mizoine.css\">", "/ui/mizoine.svg",
						"name=\"viewport\"", "<form", "action=\"/login\"", "method=\"post\"")
				// nothing to go to before the login, and nothing said without a reason
				.doesNotContain("<header class=\"frame\">", "class=\"notice");
	}

	@Test
	void everyFieldHasItsLabelAndANameForPasswordManagers() throws Exception {
		final String html = page("/login");

		assertThat(labelOf(html, "username")).contains("User name", "autocomplete=\"username\"",
				// user names are case-sensitive: a phone must not write the first letter large
				"autocapitalize=\"none\"");
		assertThat(labelOf(html, "password")).contains("Password", "type=\"password\"",
				"autocomplete=\"current-password\"");
	}

	/** The reported problem: only the box took the click, not its words. */
	@Test
	void rememberMeIsClickableByItsWords() throws Exception {
		assertThat(labelOf(page("/login"), "remember-me")).contains("type=\"checkbox\"", "Remember me");
	}

	/** f24 step 2 (D4): a switch for screen readers too, and still a checkbox of the form, without a script. */
	@Test
	void rememberMeIsASwitch() throws Exception {
		final String html = page("/login");

		assertThat(labelOf(html, "remember-me")).contains("type=\"checkbox\" role=\"switch\"");
		assertThat(html).contains("<label class=\"switch\">");
	}

	@Test
	void saysThatTheNameOrPasswordWasWrongButNotWhich() throws Exception {
		assertThat(page("/login?error")).contains("<p class=\"notice refused\" role=\"status\">" + WRONG + "</p>")
				.doesNotContain(LOGGED_OUT, TOO_MANY);
	}

	@Test
	void saysThatOneIsLoggedOut() throws Exception {
		assertThat(page("/login?logout")).contains("<p class=\"notice\" role=\"status\">" + LOGGED_OUT + "</p>")
				.doesNotContain(WRONG, TOO_MANY);
	}

	/** Any other query is still the login page, not a redirect to it. */
	@Test
	void anyOtherQueryIsStillTheLoginPage() throws Exception {
		assertThat(page("/login?from=bookmark")).contains("name=\"password\"");
	}

	@Test
	void tooManyAttemptsAreSaidOnThePageWithTheTimeToWait() throws Exception {
		for (int i = 0; i < 2; i++) {
			assertThat(answer(wrongLogin()).getRedirectedUrl()).isEqualTo("/login?error");
		}

		final MockHttpServletResponse blocked = answer(wrongLogin());

		assertThat(blocked.getStatus()).isEqualTo(429);
		assertThat(blocked.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("300");
		assertThat(blocked.getContentType()).startsWith("text/html");
		final String html = blocked.getContentAsString(StandardCharsets.UTF_8);
		assertThat(html).contains("<p class=\"notice refused\" role=\"status\">" + TOO_MANY + "5 minutes.</p>")
				.doesNotContain(WRONG);
		// the form is there to try again later, with its CSRF token
		assertThat(labelOf(html, "password")).contains("type=\"password\"");
		assertThat(html).contains("name=\"_csrf\"");
	}

	private static MockHttpServletRequestBuilder wrongLogin() {
		return post("/login").param("username", "artem").param("password", "wrong").with(csrf()).with(request -> {
			request.setRemoteAddr("10.2.0.1");
			return request;
		});
	}
}
