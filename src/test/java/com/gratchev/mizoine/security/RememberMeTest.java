package com.gratchev.mizoine.security;

import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.password;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.gratchev.mizoine.TestRepositories;

import jakarta.servlet.http.Cookie;

/**
 * Step 79 (D98, D99): "Remember me" on the login page. The cookie is signed with the key from
 * {@code mizoine.remember-me-key}; a removed user, a changed password and Log out end it.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RememberMeTest {

	private static final String KEY = "a-long-random-secret-for-the-test";
	private static final String COOKIE = "remember-me";
	private static final Pattern TOKEN = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");
	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("tree/notes")
			.repository("tree", "path: tree\n" + TestRepositories.ARTEM_EVERYTHING);
	private static final Path USERS = copyOfTestUsers();

	private static Path copyOfTestUsers() {
		try {
			return Files.copy(Path.of("src/test/resources/users-test.yaml"), REPOSITORIES.path("users.yaml"));
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void configuration(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.users-file", USERS::toString);
		registry.add("mizoine.remember-me-key", () -> KEY);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;
	private final UserDetailsService users;

	RememberMeTest(@Autowired final MockMvc mockMvc, @Autowired final UserDetailsService users) {
		this.mockMvc = mockMvc;
		this.users = users;
	}

	/** The login form as a browser sends it, with or without the box checked. */
	private MvcResult login(final boolean remember) throws Exception {
		final MvcResult page = mockMvc.perform(get("/login")).andReturn();
		final Matcher token = TOKEN.matcher(page.getResponse().getContentAsString());
		assertThat(token.find()).isTrue();
		final var form = post("/login").cookie(page.getResponse().getCookies())
				.param("username", GUEST).param("password", password(GUEST)).param("_csrf", token.group(1));
		return mockMvc.perform(remember ? form.param(COOKIE, "on") : form).andExpect(status().is3xxRedirection()).andReturn();
	}

	@Test
	void theLoginPageOffersToRememberTheLogin() throws Exception {
		mockMvc.perform(get("/login")).andExpect(content().string(containsString("<input type='checkbox' name='remember-me'/>")));
	}

	@Test
	void rememberedForThirtyDaysInANewSession() throws Exception {
		final Cookie remembered = login(true).getResponse().getCookie(COOKIE);

		assertThat(remembered).isNotNull();
		assertThat(remembered.getMaxAge()).isEqualTo((int) Duration.ofDays(30).toSeconds());
		assertThat(remembered.isHttpOnly()).isTrue();
		// as the session and the CSRF cookie: not sent with requests other sites start (Safari defaults to None)
		assertThat(remembered.getAttribute("SameSite")).isEqualTo("Lax");
		// no session: only the cookie
		mockMvc.perform(get("/").cookie(remembered)).andExpect(status().isOk())
				.andExpect(content().string(containsString("Hello, guest")));
	}

	@Test
	void notRememberedWithoutTheBox() throws Exception {
		assertThat(login(false).getResponse().getCookie(COOKIE)).isNull();
	}

	@Test
	void logOutForgetsTheLogin() throws Exception {
		final MvcResult loggedIn = login(true);
		final MockHttpSession session = (MockHttpSession) loggedIn.getRequest().getSession();
		// the page's CSRF cookie, sent back as the header, as Mizoine's pages do (D27)
		final Cookie xsrf = mockMvc.perform(get("/").session(session)).andReturn().getResponse().getCookie("XSRF-TOKEN");

		final MockHttpServletResponse out = mockMvc.perform(post("/logout").session(session).cookie(xsrf)
				.cookie(loggedIn.getResponse().getCookie(COOKIE)).header("X-XSRF-TOKEN", xsrf.getValue()))
				.andExpect(status().is3xxRedirection()).andReturn().getResponse();

		assertThat(out.getCookie(COOKIE)).isNotNull();
		assertThat(out.getCookie(COOKIE).getMaxAge()).isZero();
	}

	@Test
	void aRemovedUsersLoginIsNoLongerRemembered() throws Exception {
		final Cookie remembered = login(true).getResponse().getCookie(COOKIE);
		final String original = Files.readString(USERS);
		try {
			Files.writeString(USERS, original.replaceAll("(?s)  - username: guest.*", ""));

			mockMvc.perform(get("/").cookie(remembered)).andExpect(redirectedUrl("/login"));
		} finally {
			Files.writeString(USERS, original);
		}
	}

	/** D99: the cookie is signed with the configured key, so it holds across restarts; another key is refused. */
	@Test
	void theCookieIsSignedWithTheConfiguredKey() throws Exception {
		final long expires = System.currentTimeMillis() + Duration.ofDays(1).toMillis();

		mockMvc.perform(get("/").cookie(cookie(expires, KEY))).andExpect(status().isOk());
		mockMvc.perform(get("/").cookie(cookie(expires, "another-key"))).andExpect(redirectedUrl("/login"));
	}

	/** A remember-me cookie as Spring Security signs it: user, expiry and password hash with the key (SHA-256). */
	private Cookie cookie(final long expires, final String key) throws NoSuchAlgorithmException {
		final String hash = users.loadUserByUsername(GUEST).getPassword();
		final String signature = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest((GUEST + ":" + expires + ":" + hash + ":" + key).getBytes(StandardCharsets.UTF_8)));
		return new Cookie(COOKIE, Base64.getEncoder().withoutPadding().encodeToString(
				(GUEST + ":" + expires + ":SHA256:" + signature).getBytes(StandardCharsets.UTF_8)));
	}
}
