package com.gratchev.mizoine.repositories;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;

import org.junit.jupiter.api.AfterAll;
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
 * Steps 80–81 (D102, D108): the inbox is the folder of the set name directly below a repository's root, with the
 * same permissions as any folder. Where the user may write in it, every other folder page they may write in offers
 * "Move here from inbox", and the frame shows "Inbox (n)". The name is set here ({@code mizoine.inbox-folder}) to
 * one that is not the default, so the setting is what counts.
 * <ul>
 * <li>{@code box}: artem everything; guest {@code projects} and the inbox</li>
 * <li>{@code nobox}: the same folder, guest only {@code projects}: no inbox for guest</li>
 * <li>{@code abovebox}: the same folder, guest {@code projects} and a folder inside the inbox: the inbox is above
 * guest's grant, so guest may not write in it (D4)</li>
 * <li>{@code empty}: no inbox folder at all</li>
 * <li>{@code broken}: configured wrongly (its root is missing)</li>
 * </ul>
 */
@SpringBootTest(properties = "mizoine.inbox-folder=Eingang")
@AutoConfigureMockMvc
class InboxTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("box/projects/plan")
			.folder("box/Eingang/sub")
			.file("box/Eingang/photo 1.jpg", "a photo")
			.file("box/Eingang/scan.txt", "a scan")
			.file("box/Eingang/.tags", "inbox\n")
			.folder("box/projects/Eingang")
			.folder("empty/projects")
			.repository("box", "path: box\naccess:\n  artem: [\"/\"]\n  guest: [projects, Eingang]\n")
			.repository("nobox", "path: box\naccess:\n  artem: [\"/\"]\n  guest: [projects]\n")
			.repository("abovebox", "path: box\naccess:\n  artem: [\"/\"]\n  guest: [projects, Eingang/sub]\n")
			.repository("empty", "path: empty\naccess:\n  artem: [\"/\"]\n")
			.repository("broken", "path: missing\naccess:\n  artem: [\"/\"]\n");

	private static final String CONTROL = "<section id=\"from-inbox\" hidden data-inbox=\"/box/Eingang/\">";

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	InboxTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString();
	}

	// step 80: "Move here from inbox"

	@Test
	void folderPagesWhereTheUserMayWriteOfferToMoveHereFromTheInbox() throws Exception {
		assertThat(page(ARTEM, "/box/projects/plan/")).contains(CONTROL);
		assertThat(page(ARTEM, "/box/")).contains(CONTROL);
		assertThat(page(GUEST, "/box/projects/")).contains(CONTROL);
	}

	/** Step 95: all items at once, as often everything in the inbox belongs to one place. */
	@Test
	void theItemsCanBeSelectedAllAtOnce() throws Exception {
		assertThat(page(ARTEM, "/box/projects/plan/")).contains("<label><input type=\"checkbox\" class=\"select-all\"> Select all</label>");
	}

	@Test
	void notOnTheInboxItselfButOnAFolderOfTheSameNameElsewhere() throws Exception {
		assertThat(page(ARTEM, "/box/Eingang/")).doesNotContain("id=\"from-inbox\"");
		assertThat(page(ARTEM, "/box/Eingang/sub/")).contains(CONTROL);
		assertThat(page(ARTEM, "/box/projects/Eingang/")).contains(CONTROL);
	}

	@Test
	void notWhereTheUserMayNotWriteInTheInbox() throws Exception {
		assertThat(page(GUEST, "/nobox/projects/")).doesNotContain("id=\"from-inbox\"");
		assertThat(page(GUEST, "/abovebox/projects/")).doesNotContain("id=\"from-inbox\"");
		assertThat(page(ARTEM, "/empty/projects/")).doesNotContain("id=\"from-inbox\"");
	}

	@Test
	void notAboveAGrant() throws Exception {
		// guest may write in the inbox, but not in the root (D4)
		assertThat(page(GUEST, "/box/")).doesNotContain("id=\"from-inbox\"");
	}

	// step 81: "Inbox (n)" in the frame

	@Test
	void theFrameLinksTheInboxWithItsNumberOfItems() throws Exception {
		// a subfolder and two files; the inbox's own tags file is no item
		// step 94 (D122): the number as a badge
		final String link = "<a class=\"inbox\" href=\"/box/Eingang/\" title=\"Inbox: 3 items to sort\"><i class=\"fa-solid fa-inbox\" "
				+ "aria-hidden=\"true\"></i><span class=\"label\">Inbox</span> <span class=\"badge\">3</span></a>";
		assertThat(page(ARTEM, "/box/projects/")).contains(link);
		assertThat(page(ARTEM, "/box/Eingang/")).contains(link);
		assertThat(page(GUEST, "/box/")).contains(link);
		assertThat(page(ARTEM, "/box/.search")).contains(link);
	}

	@Test
	void noInboxInTheFrameWhereTheUserMayNotWriteInIt() throws Exception {
		assertThat(page(ARTEM, "/empty/")).doesNotContain("class=\"inbox\"");
		assertThat(page(GUEST, "/nobox/projects/")).doesNotContain("class=\"inbox\"");
		assertThat(page(GUEST, "/abovebox/projects/")).doesNotContain("class=\"inbox\"");
		// the start page's frame (its cards show each repository's inbox, step 97)
		final String start = page(ARTEM, "/");
		assertThat(start.substring(0, start.indexOf("</header>"))).doesNotContain("class=\"inbox\"");
	}

	@Test
	void aRepositoryConfiguredWronglyStillShowsItsProblemPageWithoutInbox() throws Exception {
		final var response = mockMvc.perform(get(URI.create("/broken/")).with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse();
		assertThat(response.getStatus()).isEqualTo(500);
		assertThat(response.getContentAsString()).contains("class=\"frame\"").doesNotContain("class=\"inbox\"");
	}

	// the setting

	@Test
	void theInboxNameIsAPlainFolderName() {
		for (final String name : new String[] {"", ".inbox", "a/b", "50%", ".tags", ".."}) {
			assertThatThrownBy(() -> new Inbox(null, name)).isInstanceOf(IllegalArgumentException.class)
					.hasMessageContaining("mizoine.inbox-folder");
		}
	}
}
