package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.search.SearchIndexes;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.ServerSetupTest;

/**
 * f15 steps 111–112 (D151): the mail list and the import over HTTP, and the inbox page's Mail button, only for a user
 * with mail accounts who may write in the repository's inbox.
 * <ul>
 * <li>{@code notes}: artem and guest everything, with the inbox; artem has mail accounts ({@code home}, and
 * {@code broken} with a wrong password), guest none</li>
 * <li>{@code nobox}: the same folder, artem only below the inbox, so he may not write in it</li>
 * <li>{@code bare}: artem everything, no inbox</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
class MailWebTest {

	private static final Instant MONDAY = Instant.parse("2026-11-30T09:15:00Z");

	@RegisterExtension
	static final GreenMailExtension GREENMAIL = new GreenMailExtension(ServerSetupTest.IMAPS.dynamicPort())
			.withPerMethodLifecycle(false); // one server for the one application context

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/inbox/sub")
			.folder("bare/projects")
			.folder("mail-accounts")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [\"/\"]\n")
			.repository("nobox", "path: notes\naccess:\n  artem: [inbox/sub]\n")
			.repository("bare", "path: bare\naccess:\n  artem: [\"/\"]\n");

	/** GreenMail's own certificate, trusted here only. */
	@TestConfiguration
	static class TrustGreenMail {

		@Bean
		@Primary
		MailServers testMailServers() {
			return TestMail.SERVERS;
		}
	}

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.mail.accounts-dir", () -> REPOSITORIES.path("mail-accounts").toString());
		registry.add("mizoine.search.index-dir", () -> REPOSITORIES.path("search-index").toString());
		// as every upload, a mail is at most this large
		registry.add("mizoine.max-file-size", () -> "4KB");
	}

	@BeforeAll
	static void mailboxAndAccounts() throws IOException {
		final GreenMailUser mailbox = GREENMAIL.setUser("artem@example.com", "artem", "secret");
		deliver(mailbox, "Carol <carol@example.com>", "Holiday photos", "Look!", MONDAY);
		deliver(mailbox, "boss@example.com", "Quarterly report", "Numbers", MONDAY.plus(Duration.ofDays(1)));
		deliver(mailbox, "scanner@example.com", "Scanned contract", "x".repeat(6000), MONDAY.minus(Duration.ofDays(1)));
		final String account = "  - {name: %s, host: 127.0.0.1, port: " + GREENMAIL.getImaps().getPort()
				+ ", login: artem, password: %s}\n";
		Files.writeString(REPOSITORIES.path("mail-accounts/artem.yaml"),
				"accounts:\n" + account.formatted("home", "secret") + account.formatted("broken", "wrong"));
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;
	private final SearchIndexes indexes;

	MailWebTest(@Autowired final MockMvc mockMvc, @Autowired final SearchIndexes indexes) {
		this.mockMvc = mockMvc;
		this.indexes = indexes;
	}

	private ResultActions list(final String user, final String repository, final String words) throws Exception {
		return mockMvc.perform(get("/" + repository + "/.mail").param("q", words).with(loggedInAs(user))
				.accept(MediaType.APPLICATION_JSON));
	}

	private ResultActions importMails(final String user, final String repository, final String body) throws Exception {
		return mockMvc.perform(post("/" + repository + "/.mail/import").with(loggedInAs(user))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** The ids of the list, newest first. */
	private List<String> ids() throws Exception {
		final String json = list(ARTEM, "notes", "").andReturn().getResponse().getContentAsString();
		return Pattern.compile("\"id\":\"([0-9-]+)\"").matcher(json).results().map(found -> found.group(1)).toList();
	}

	@Test
	void theListOfAllAccountsNewestFirstAndTheAccountsThatFailed() throws Exception {
		list(ARTEM, "notes", "")
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.mails[*].subject", contains("Quarterly report", "Holiday photos", "Scanned contract")))
				.andExpect(jsonPath("$.mails[1].account").value("home"))
				.andExpect(jsonPath("$.mails[1].from").value("Carol <carol@example.com>"))
				.andExpect(jsonPath("$.mails[1].date").value("2026-11-30T09:15:00Z"))
				.andExpect(jsonPath("$.mails[1].id").value(matchesPattern("\\d+-\\d+")))
				.andExpect(jsonPath("$.total").value(3))
				.andExpect(jsonPath("$.failed[0].account").value("broken"))
				.andExpect(jsonPath("$.failed[0].reason").value("the login was refused"));
	}

	/** f25 step 2 (D1): the same list as it comes, a JSON object on each line. */
	@Test
	void theListInStepsAsLinesOfJson() throws Exception {
		final var response = mockMvc.perform(get("/notes/.mail").param("q", "holiday").with(loggedInAs(ARTEM))
				.accept(MediaType.APPLICATION_NDJSON)).andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_NDJSON))
				// nginx passes each line on at once
				.andExpect(header().string("X-Accel-Buffering", "no")).andReturn().getResponse();

		final List<String> lines = response.getContentAsString(StandardCharsets.UTF_8).lines().toList();
		assertThat(lines).hasSize(6).startsWith("{\"step\":\"started\",\"accounts\":[\"home\",\"broken\"]}")
				.contains("{\"step\":\"opened\",\"account\":\"home\",\"mails\":3}",
						"{\"step\":\"matched\",\"account\":\"home\",\"total\":1}", "{\"step\":\"done\",\"account\":\"home\"}",
						"{\"step\":\"failed\",\"account\":\"broken\",\"reason\":\"the login was refused\"}")
				.anySatisfy(line -> assertThat(line).startsWith("{\"step\":\"read\",\"account\":\"home\",\"mails\":[{")
						.contains("\"subject\":\"Holiday photos\"", "\"date\":\"2026-11-30T09:15:00Z\""));
	}

	@Test
	void theStepsAreRefusedAsTheList() throws Exception {
		for (final String[] userAndRepository : new String[][] {{GUEST, "notes"}, {ARTEM, "nobox"}, {ARTEM, "bare"}}) {
			mockMvc.perform(get("/" + userAndRepository[1] + "/.mail").with(loggedInAs(userAndRepository[0]))
					.accept(MediaType.APPLICATION_NDJSON)).andExpect(status().isNotFound());
		}
		// as the page's script asks: no redirect to the login page, which it would read as the list
		mockMvc.perform(get("/notes/.mail").accept(MediaType.APPLICATION_NDJSON).header("X-Requested-With", "XMLHttpRequest"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void wordsNarrowTheList() throws Exception {
		list(ARTEM, "notes", "holiday").andExpect(jsonPath("$.mails[*].subject", contains("Holiday photos")));
	}

	@Test
	void importedIntoTheInboxAndFoundBySearch() throws Exception {
		indexes.index("notes").reindex(REPOSITORIES.path("notes"));
		final String id = ids().getFirst();
		final String large = ids().getLast();
		// D149: the time in the server's time zone
		final String name = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm")
				.format(MONDAY.plus(Duration.ofDays(1)).atZone(ZoneId.systemDefault())) + " Quarterly report.eml";

		importMails(ARTEM, "notes", "{\"mails\": [{\"account\": \"home\", \"id\": \"" + id + "\"}, "
				+ "{\"account\": \"home\", \"id\": \"" + id + "\"}, {\"account\": \"broken\", \"id\": \"" + id + "\"}, "
				+ "{\"account\": \"home\", \"id\": \"" + large + "\"}]}")
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.mails[*].result", contains("imported", "exists", "failed", "too-large")))
				.andExpect(jsonPath("$.mails[0].account").value("home"))
				.andExpect(jsonPath("$.mails[0].id").value(id))
				.andExpect(jsonPath("$.mails[0].name").value(name))
				.andExpect(jsonPath("$.mails[0].url").value("/notes/inbox/" + name.replace(" ", "%20")))
				.andExpect(jsonPath("$.mails[1].name").value(name))
				.andExpect(jsonPath("$.mails[2].reason").value("the login was refused"))
				.andExpect(jsonPath("$.mails[3].id").value(large))
				.andExpect(jsonPath("$.mails[3].name").doesNotExist());

		mockMvc.perform(get("/notes/.search?q=quarterly").with(loggedInAs(ARTEM)).accept(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.hits[*].path", contains("inbox/" + name)));
	}

	@Test
	void aWrongRequestIsRefused() throws Exception {
		importMails(ARTEM, "notes", "{\"mails\": [{\"account\": \"home\", \"id\": \"../../x\"}]}")
				.andExpect(status().isBadRequest());
		importMails(ARTEM, "notes", "{}").andExpect(status().isBadRequest());
		// at most as many as one list shows
		final String one = "{\"account\": \"home\", \"id\": \"1-1\"}";
		importMails(ARTEM, "notes", "{\"mails\": [" + String.join(", ", Collections.nCopies(51, one)) + "]}")
				.andExpect(status().isBadRequest());
	}

	@Test
	void onlyForAUserWithAccountsWhoMayWriteInTheInbox() throws Exception {
		final String body = "{\"mails\": [{\"account\": \"home\", \"id\": \"1-1\"}]}";
		// no accounts
		list(GUEST, "notes", "").andExpect(status().isNotFound());
		importMails(GUEST, "notes", body).andExpect(status().isNotFound());
		// may not write in the inbox
		list(ARTEM, "nobox", "").andExpect(status().isNotFound());
		importMails(ARTEM, "nobox", body).andExpect(status().isNotFound());
		// no inbox, no repository
		list(ARTEM, "bare", "").andExpect(status().isNotFound());
		importMails(ARTEM, "missing", body).andExpect(status().isNotFound());
		// not an account of the user's
		importMails(ARTEM, "notes", "{\"mails\": [{\"account\": \"work\", \"id\": \"1-1\"}]}")
				.andExpect(status().isNotFound());
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString();
	}

	// step 112, f20 step 1: Mail on the inbox page leads to the mail page

	@Test
	void theInboxPageLeadsToTheMailPage() throws Exception {
		final String html = page(ARTEM, "/notes/inbox/");

		assertThat(html).contains("<a class=\"button mail\" href=\"/notes/.mail/\" title=")
				.doesNotContain("<dialog id=\"mail\"").doesNotContain("/ui/mail/page.js");
	}

	@Test
	void noMailElsewhere() throws Exception {
		// another folder; a user without accounts; a repository without an inbox
		for (final String[] userAndUrl : new String[][] {{ARTEM, "/notes/inbox/sub/"}, {ARTEM, "/notes/"},
				{GUEST, "/notes/inbox/"}, {ARTEM, "/bare/projects/"}, {ARTEM, "/nobox/inbox/sub/"}}) {
			assertThat(page(userAndUrl[0], userAndUrl[1])).as(userAndUrl[1]).contains("<h1")
					.doesNotContain("class=\"button mail\"").doesNotContain("/.mail/");
		}
	}

	@Test
	void theMailPageHasOnlyTheImportAndTheWayBack() throws Exception {
		final String html = page(ARTEM, "/notes/.mail/");

		assertThat(html).contains("<h1>Mail</h1>")
				// the frame: the repository, then this page as a system page's chip (f23 D3)
				.contains("<a href=\"/notes/.mail/\" class=\"system\" title=\"Mail page of notes\" "
						+ "aria-label=\"Mail page of notes\"><span>.mail</span></a>")
				.contains("<section id=\"mail\" data-url=\"/notes/.mail\" data-inbox=\"/notes/inbox/\">")
				.contains("<form class=\"search\" role=\"search\">").contains("class=\"select-all\"")
				.contains("<ul class=\"progress\" hidden></ul>", "<ul class=\"mails\"></ul>").contains("class=\"primary import\"")
				.contains("<a class=\"button\" href=\"/notes/inbox/\" title=\"Back to the inbox\">")
				.contains("<script type=\"module\" src=\"/ui/mail/page.js\"></script>")
				// only the import: no folder of its own, no upload or new file
				.doesNotContain("id=\"new-file\"").doesNotContain("/ui/folder/page.js");
	}

	@Test
	void theMailPageOnlyForAUserWithAccountsWhoMayWriteInTheInbox() throws Exception {
		for (final String[] userAndUrl : new String[][] {{GUEST, "/notes/.mail/"}, {ARTEM, "/bare/.mail/"},
				{ARTEM, "/nobox/.mail/"}, {ARTEM, "/unknown/.mail/"}}) {
			mockMvc.perform(get(URI.create(userAndUrl[1])).with(loggedInAs(userAndUrl[0])).accept(MediaType.TEXT_HTML))
					.andExpect(status().isNotFound());
		}
	}

	@Test
	void notLoggedIn() throws Exception {
		mockMvc.perform(get("/notes/.mail").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
	}
}
