package com.gratchev.mizoine.repositories;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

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
 * f28 step 6 (D9): a folder's {@code meta.yaml} on its page, above its files, with a map where it has a position; in
 * its parent's list, the day and who wrote it under its name.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FolderFactsPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/beach/meta.yaml", "original-name: beach.jpg\ncamera: Google Pixel 9 <b>\n"
					+ "taken: 2026-07-14T15:32:01+02:00\nposition: [54.1234, 12.0567]\n")
			.file("notes/beach/beach.jpg", "not really")
			.file("notes/mail/meta.yaml", "type: message/rfc822\nfrom: bob@example.com\ndate: 2026-12-02T11:00:00+01:00\n")
			.file("notes/broken/meta.yaml", "just: [a broken\n")
			.file("notes/plain/README.md", "# Plain\n")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	FolderFactsPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	/** The part of the page from {@code start} up to the next {@code end}. */
	private static String part(final String page, final String start, final String end) {
		final int from = page.indexOf(start);
		assertThat(from).as(start).isNotNegative();
		return page.substring(from, page.indexOf(end, from) + end.length());
	}

	@Test
	void theFactsAreAboveTheFilesWithAMap() throws Exception {
		final String page = page("/notes/beach/");

		assertThat(part(page, "<dl class=\"facts\">", "</dl>")).isEqualTo("<dl class=\"facts\">"
				+ "<dt>original-name</dt><dd>beach.jpg</dd>"
				// what the file says is text, never HTML
				+ "<dt>camera</dt><dd>Google Pixel 9 &lt;b&gt;</dd>"
				+ "<dt>taken</dt><dd>2026-07-14T15:32:01+02:00</dd>"
				+ "<dt>position</dt><dd>54.1234, 12.0567 "
				+ "<a class=\"map\" href=\"https://www.openstreetmap.org/?mlat=54.1234&amp;mlon=12.0567#map=17/54.1234/12.0567\" "
				+ "target=\"_blank\" rel=\"noopener noreferrer\"><i class=\"fa-solid fa-map-location-dot\" aria-hidden=\"true\"></i> Map</a> "
				+ "<a class=\"geo\" href=\"geo:54.1234,12.0567\">Maps app</a></dd>"
				+ "</dl>");
		assertThat(page.indexOf("<dl class=\"facts\">")).isLessThan(page.indexOf("beach.jpg</a>"));
	}

	@Test
	void theListTellsTheDayAndWhoWroteIt() throws Exception {
		final String page = page("/notes/");

		assertThat(part(page, "<a href=\"mail/\">mail</a>", "</span>"))
				.contains("<small class=\"facts\">2026-12-02 · bob@example.com</small>");
		assertThat(part(page, "<a href=\"beach/\">beach</a>", "</span>"))
				.contains("<small class=\"facts\">2026-07-14</small>");
		assertThat(part(page, "<a href=\"plain/\">plain</a>", "</span>")).doesNotContain("class=\"facts\"");
	}

	@Test
	void withoutFactsOrWithBrokenOnesNothingIsShown() throws Exception {
		assertThat(page("/notes/plain/")).doesNotContain("class=\"facts\"");
		assertThat(page("/notes/broken/")).doesNotContain("class=\"facts\"");
	}
}
