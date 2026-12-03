package com.gratchev.mizoine.repositories;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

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
 * Steps 83–86 (D109–D115): the default layout of a folder page: its README rendered as description, a preview of
 * each other Markdown file and of each subfolder, then the other files as lines. artem may access everything in
 * {@code site}; guest only {@code site/sub}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FolderPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("site/README.md", "# Site\n\nHello <b>bold</b>\n\n![Picture](pic.png)\n\n## Topic\n")
			.file("site/a.md", "# A\n\nline 2\nline 3\n\nline 4\nline 5\nline 6\n")
			.file("site/b.md", "only line\n")
			.file("site/latin.md", "Über".getBytes(StandardCharsets.ISO_8859_1))
			.file("site/pic.png", new byte[] {(byte) 0x89, 'P', 'N', 'G'})
			.file("site/paper.pdf", "%PDF-1.7")
			.file("site/data.bin", new byte[] {0, 1, 2})
			.file("site/list.txt", "one\ntwo\n")
			.file("site/sub/README.md", "# Comment from Bob\n\nsee ![p](p.png) and [here](#t)\n")
			.file("site/sub/.tags", "status:open\n")
			.folder("site/plain")
			.file("site/plain/.tags", "project\n")
			.folder("site/empty")
			.file("site/large/README.md", "x".repeat((int) TextFile.MAX_BYTES + 1))
			.file("site/lower/readme.md", "# Lower case\n")
			.repository("site", "path: site\naccess:\n  artem: [\"/\"]\n  guest: [sub]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	FolderPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString();
	}

	/** A kind's icon before an entry's name (D129). */
	private static String icon(final String name) {
		return "<i class=\"fa-solid " + name + "\" aria-hidden=\"true\"></i>";
	}

	private static int count(final String text, final String part) {
		return (int) Pattern.compile(Pattern.quote(part)).matcher(text).results().count();
	}

	/** The part of the page from {@code start} up to the next {@code </li>}. */
	private static String item(final String page, final String start) {
		final int from = page.indexOf(start);
		assertThat(from).as(start).isNotNegative();
		return page.substring(from, page.indexOf("</li>", from));
	}

	// step 83: the description

	@Test
	void theReadmeIsRenderedAsTheDescription() throws Exception {
		final String page = page(ARTEM, "/site/");

		assertThat(page)
				.contains("<section class=\"description\">")
				.contains("<h1 id=\"site\">Site</h1>")
				// HTML written in it is text (D24); a relative picture is in this folder, as on its own page
				.contains("Hello &lt;b&gt;bold&lt;/b&gt;")
				.contains("<img src=\"pic.png\" alt=\"Picture\" />")
				.contains("<h2 id=\"topic\">Topic</h2>");
		// its title line with Edit, and nowhere else on the page
		assertThat(page).contains("<p class=\"title\" data-file=\"README.md\"><a href=\"README.md\">README.md</a> "
				+ "<a class=\"edit\" href=\"/ui/editor.html?file=/site/README.md\" aria-label=\"Edit\" title=\"Edit\"><i class=\"fa-solid fa-pen-to-square\" aria-hidden=\"true\"></i></a></p>");
		assertThat(count(page, "href=\"README.md\"")).isEqualTo(1);
	}

	@Test
	void theReadmeInAnyCaseIsTheDescription() throws Exception {
		assertThat(page(ARTEM, "/site/lower/")).contains("<h1 id=\"lower-case\">Lower case</h1>")
				.contains("<a href=\"readme.md\">readme.md</a>");
	}

	@Test
	void aFolderWithoutReadmeOffersToAddADescriptionWhereTheUserMayWrite() throws Exception {
		assertThat(page(ARTEM, "/site/empty/")).contains("<button type=\"button\" id=\"add-description\" title=\"Add a description: creates README.md in this folder\"")
				.doesNotContain("class=\"description\"");
		assertThat(page(ARTEM, "/site/")).doesNotContain("id=\"add-description\"");
	}

	@Test
	void aReadmeTooLargeToRenderStaysALineAndNeedsNoNewOne() throws Exception {
		final String page = page(ARTEM, "/site/large/");

		assertThat(page).doesNotContain("class=\"description\"").doesNotContain("id=\"add-description\"")
				.contains("<li data-file=\"README.md\" class=\"kind-text\">" + icon("fa-file-lines") + " <a href=\"README.md\">README.md</a>");
	}

	@Test
	void aboveAGrantThereIsNoDescriptionAndNothingToAdd() throws Exception {
		assertThat(page(GUEST, "/site/")).doesNotContain("class=\"description\"").doesNotContain("Hello")
				.doesNotContain("id=\"add-description\"");
	}

	// step 84: previews of the Markdown files

	@Test
	void eachOtherMarkdownFileIsAPreviewOfItsFirstLines() throws Exception {
		final String a = item(page(ARTEM, "/site/"), "<li data-file=\"a.md\"");

		assertThat(a)
				.contains("<span class=\"title\">" + icon("fa-file-lines") + " <a href=\"a.md\">a.md</a> <small class=\"details\">")
				.contains("<a class=\"edit\" href=\"/ui/editor.html?file=/site/a.md\" aria-label=\"Edit\" title=\"Edit\"><i class=\"fa-solid fa-pen-to-square\" aria-hidden=\"true\"></i></a>")
				.contains("<h1 id=\"a\">A</h1>").contains("line 5").doesNotContain("line 6")
				.contains("<a class=\"more\" href=\"a.md\">Read on</a>");
		assertThat(item(page(ARTEM, "/site/"), "<li data-file=\"b.md\"")).contains("only line").doesNotContain("class=\"more\"");
	}

	@Test
	void aMarkdownFileThatIsNoTextStaysALine() throws Exception {
		assertThat(item(page(ARTEM, "/site/"), "<li data-file=\"latin.md\"")).doesNotContain("class=\"excerpt\"");
	}

	// step 85: previews of the subfolders

	@Test
	void aSubfolderIsAPreviewOfItsReadmeWithItsLinksLeadingIntoIt() throws Exception {
		final String sub = item(page(ARTEM, "/site/"), "<li data-folder=\"sub\"");

		assertThat(sub)
				.contains(icon("fa-folder") + " <a href=\"sub/\">sub</a> <strong>Comment from Bob</strong>")
				.contains("<span class=\"tag\">status:open</span>")
				.contains("<img src=\"sub/p.png\" alt=\"p\" />")
				.contains("href=\"sub/README.md#t\"")
				// the heading is the title, not one of its lines
				.doesNotContain("<h1");
	}

	@Test
	void aSubfolderWithoutReadmeIsItsNameAndTags() throws Exception {
		assertThat(item(page(ARTEM, "/site/"), "<li data-folder=\"plain\""))
				.contains("<a href=\"plain/\">plain</a>").contains("<span class=\"tag\">project</span>")
				.doesNotContain("class=\"excerpt\"").doesNotContain("class=\"more\"");
	}

	@Test
	void theWayDownShowsWhatTheUserMayReadBelow() throws Exception {
		final String page = page(GUEST, "/site/");

		assertThat(page).contains("<strong>Comment from Bob</strong>").doesNotContain("plain");
	}

	// step 86: the other files and the order

	@Test
	void thePartsInOrderEachFileOnce() throws Exception {
		final String page = page(ARTEM, "/site/");

		assertThat(page.indexOf("class=\"description\"")).isLessThan(page.indexOf("data-file=\"a.md\""));
		assertThat(page.indexOf("data-file=\"a.md\"")).isLessThan(page.indexOf("data-folder=\"empty\""));
		assertThat(page.indexOf("data-folder=\"sub\"")).isLessThan(page.indexOf("data-file=\"pic.png\""));
		assertThat(count(page, "href=\"a.md\">a.md</a>")).isEqualTo(1);
		// step 103: a picture is a preview card, before the other files
		assertThat(page).contains("<li data-file=\"pic.png\" class=\"card document\"><span class=\"title\">"
				+ icon("fa-file-image") + " <a href=\"pic.png\">pic.png</a>");
	}

	// step 95: lists and previews

	@Test
	void eachEntryShowsTheIconOfItsKind() throws Exception {
		final String page = page(ARTEM, "/site/");

		assertThat(item(page, "<li data-file=\"paper.pdf\"")).contains(icon("fa-file-pdf"));
		assertThat(item(page, "<li data-file=\"data.bin\"")).contains(icon("fa-file"));
		assertThat(item(page, "<li data-file=\"list.txt\"")).contains(icon("fa-file-code"));
		assertThat(item(page, "<li data-folder=\"plain\"")).contains(icon("fa-folder"));
	}

	@Test
	void thePreviewsAreCardsTheFilesLinesWithTheirDetailsApart() throws Exception {
		final String page = page(ARTEM, "/site/");

		assertThat(page).contains("<li data-file=\"a.md\" class=\"card kind-text\">", "<li data-folder=\"sub\" class=\"card\">");
		assertThat(item(page, "<li data-file=\"list.txt\"")).containsPattern("</a> <small class=\"details\">[^<]+<time [^>]+>[^<]+</time></small>");
	}
}
