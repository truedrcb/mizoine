package com.gratchev.mizoine.markdown;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.gratchev.mizoine.TestRepositories;

/** f18 step 2 (D2, D3): {@code POST /.markdown}: HTML in, Markdown out, for any logged-in user. */
@SpringBootTest
@AutoConfigureMockMvc
class HtmlMarkdownWebTest {

	private static final String HTML = "text/html;charset=UTF-8";
	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.repository("notes", "path: notes\n" + TestRepositories.ARTEM_EVERYTHING);

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.max-file-size", () -> "1KB");
	}

	@AfterAll
	static void deleteTree() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	HtmlMarkdownWebTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private static MockHttpServletRequestBuilder convert(final String html) {
		return post("/.markdown").contentType(HTML).content(html.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void htmlBecomesMarkdown() throws Exception {
		mockMvc.perform(convert("<h1>Grüße</h1><p>A <b>bold</b> <a href=\"https://example.com/\">link</a></p>"
						+ "<ul><li>one</li><li>two</li></ul>").with(loggedInAs(GUEST)))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith("text/markdown"))
				.andExpect(content().encoding(StandardCharsets.UTF_8))
				.andExpect(content().string("# Grüße\n\nA **bold** [link](<https://example.com/>)\n\n- one\n- two\n"));
	}

	@Test
	void nothingOfTheHtmlStaysActive() throws Exception {
		mockMvc.perform(convert("<script>alert(1)</script><p onclick=\"alert(2)\">Hi <img src=\"data:image/png;base64,AA\">"
						+ "<img src=\"https://example.com/x.png\"> &lt;b&gt;</p>").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk())
				.andExpect(content().string("Hi \\<b>\n"));
	}

	@Test
	void anEmptyPasteIsRefused() throws Exception {
		mockMvc.perform(convert("").with(loggedInAs(ARTEM))).andExpect(status().isBadRequest());
		mockMvc.perform(convert(" \n ").with(loggedInAs(ARTEM))).andExpect(status().isBadRequest());
	}

	@Test
	void notLargerThanAnUpload() throws Exception {
		// 1 KB exactly, the limit, is converted
		mockMvc.perform(convert("<p>" + "x".repeat(1024 - 7) + "</p>").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk());
		mockMvc.perform(convert("<p>" + "x".repeat(1024 - 6) + "</p>").with(loggedInAs(ARTEM)))
				.andExpect(status().isContentTooLarge());
	}

	@Test
	void onlyHtml() throws Exception {
		mockMvc.perform(post("/.markdown").contentType("text/plain").content("plain").with(loggedInAs(ARTEM)))
				.andExpect(status().isUnsupportedMediaType());
		mockMvc.perform(post("/.markdown").content("<p>x</p>").with(loggedInAs(ARTEM)))
				.andExpect(status().isUnsupportedMediaType());
		mockMvc.perform(post("/.markdown").header("Content-Type", "html").content("<p>x</p>").with(loggedInAs(ARTEM)))
				.andExpect(status().isUnsupportedMediaType());
	}

	@Test
	void onlyWhenLoggedIn() throws Exception {
		mockMvc.perform(convert("<p>x</p>").header("X-Requested-With", "XMLHttpRequest"))
				.andExpect(status().isUnauthorized());
	}

	/** D5: it changes nothing, so it needs no CSRF token: neither an API client nor a browser session. */
	@Test
	void noCsrfTokenForAConversion() throws Exception {
		mockMvc.perform(convert("<p>x</p>").with(user(ARTEM))).andExpect(status().isOk())
				.andExpect(content().string("x\n"));
	}

	/** D5: only the conversion: another POST of the same session still needs its token. */
	@Test
	void otherPostsStillNeedTheToken() throws Exception {
		mockMvc.perform(post("/notes/.search/update").with(user(ARTEM))).andExpect(status().isForbidden());
		mockMvc.perform(post("/.markdown/x").contentType(HTML).content("<p>x</p>").with(user(ARTEM)))
				.andExpect(status().isForbidden());
	}
}
