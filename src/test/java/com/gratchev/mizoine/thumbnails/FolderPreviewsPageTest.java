package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
 * Step 103 (BACKLOG §4, D140): the folder page shows its pictures, PDFs and picture folders as previews: a card with
 * a line of page thumbnails, each opening its file (a PDF at its page); missing or out of date said in words; and
 * Update previews in the toolbar, also for a user who may only read (D132).
 */
@SpringBootTest
@AutoConfigureMockMvc
class FolderPreviewsPageTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/photos/scans")
			.folder("notes/photos/trips")
			.folder("notes/fresh")
			.folder("notes/texts")
			.folder("notes/albums/summer")
			.folder("notes/mails/2026-12-02 Invoices")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [albums/summer]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.thumbnails.dir", () -> REPOSITORIES.path("thumbnails").toString());
	}

	@BeforeAll
	static void files() throws Exception {
		final Path photos = REPOSITORIES.path("notes/photos");
		Files.write(photos.resolve("beach.jpg"), encode(marked(400, 200), "jpg"));
		Files.writeString(photos.resolve("list.txt"), "a list");
		Files.write(photos.resolve("scans/001.png"), encode(marked(200, 300), "png"));
		Files.write(photos.resolve("scans/002.png"), encode(marked(200, 300), "png"));
		Files.writeString(photos.resolve("trips/README.md"), "# Trips\n");
		try (PDDocument pdf = new PDDocument()) {
			pdf.addPage(new PDPage(PDRectangle.A4));
			pdf.addPage(new PDPage(PDRectangle.A4));
			pdf.save(photos.resolve("letter.pdf").toFile());
		}
		Files.write(REPOSITORIES.path("notes/fresh/new.jpg"), encode(marked(40, 20), "jpg"));
		Files.writeString(REPOSITORIES.path("notes/texts/plan.md"), "# Plan\n");
		Files.write(REPOSITORIES.path("notes/albums/summer/sea.png"), encode(marked(40, 20), "png"));
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;
	private final Thumbnails thumbnails;

	FolderPreviewsPageTest(@Autowired final MockMvc mockMvc, @Autowired final Thumbnails thumbnails) {
		this.mockMvc = mockMvc;
		this.thumbnails = thumbnails;
	}

	private String page(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	/** The part of the page from the first occurrence of {@code start} to the next {@code end}. */
	private static String part(final String page, final String start, final String end) {
		final int from = page.indexOf(start);
		assertThat(from).as(start).isNotNegative();
		return page.substring(from, page.indexOf(end, from));
	}

	@Test
	void picturesPdfsAndPictureFoldersAreCardsWithTheirPages() throws Exception {
		for (final List<String> file : List.of(List.of("photos", "beach.jpg"), List.of("photos", "letter.pdf"),
				List.of("photos", "scans", "001.png"), List.of("photos", "scans", "002.png"))) {
			thumbnails.make(ARTEM, "notes", file);
		}

		final String page = page(ARTEM, "/notes/photos/");

		final String documents = part(page, "<ul class=\"documents\">", "</ul>");
		assertThat(documents).contains("<li data-file=\"beach.jpg\" class=\"card document\">",
				"<a href=\"beach.jpg\"><img src=\"/notes/.thumbnail/1/photos/beach.jpg\" width=\"400\" "
						+ "height=\"200\" loading=\"lazy\" alt=\"beach.jpg\" "
						+ "data-large=\"/notes/.thumbnail/1/photos/beach.jpg?size=large\"></a>");
		// a PDF: each page opens the document at that page
		assertThat(documents).contains("<a href=\"letter.pdf#page=2\"><img "
				+ "src=\"/notes/.thumbnail/2/photos/letter.pdf\" width=\"226\" height=\"320\" loading=\"lazy\" "
				+ "alt=\"letter.pdf, page 2\" data-large=\"/notes/.thumbnail/2/photos/letter.pdf?size=large\"></a>");
		// D140: the folder of only pictures as one document, each picture a page
		assertThat(documents).contains("<li data-folder=\"scans\" class=\"card document\">",
				"<a href=\"scans/002.png\"><img src=\"/notes/.thumbnail/1/photos/scans/002.png\"");
		// what is a preview is no line, nor an ordinary folder card
		assertThat(part(page, "<ul class=\"files\">", "</ul>")).contains("list.txt").doesNotContain("beach.jpg", "letter.pdf");
		assertThat(part(page, "<ul class=\"folders\">", "</ul>")).contains("trips").doesNotContain("scans");
		assertThat(documents).doesNotContain("class=\"state\"");
		// nothing to make: no Update previews
		assertThat(page).doesNotContain("Update previews");
		// f21: a page's thumbnail shows it large, over the page, for readers too
		assertThat(page).contains("<dialog id=\"lightbox\" class=\"lightbox\"",
				"<script type=\"module\" src=\"/ui/folder/lightbox.js\"></script>");
		assertThat(part(page, "<dialog id=\"lightbox\"", "</dialog>")).contains("data-go=\"previous\"",
				"data-go=\"next\"", "data-go=\"close\"", "<a class=\"button\" data-open", "Open the file");
	}

	@Test
	void missingPreviewsAreSaidAndCanBeMade() throws Exception {
		final String page = page(ARTEM, "/notes/fresh/");

		assertThat(part(page, "<ul class=\"documents\">", "</ul>")).contains("<p class=\"state\">No preview yet.</p>");
		assertThat(part(page, "<div class=\"toolbar\"", "</div>")).contains("<button type=\"button\" class=\"previews\" "
				+ "data-url=\"/notes/.thumbnails/fresh/\" title=\"Make the missing previews of this folder's pictures "
				+ "and documents\"><i class=\"fa-solid fa-images\" aria-hidden=\"true\"></i><span class=\"label\">Update "
				+ "previews</span></button>");
		assertThat(page).contains("<script type=\"module\" src=\"/ui/folder/previews.js\"></script>");
	}

	/**
	 * D132: whoever may read makes previews. Above a grant the user may not write (D4) and sees the granted folder: a
	 * folder of only pictures is a preview there, and the bar has only Update previews.
	 */
	@Test
	void aUserWhoMayNotWriteHereGetsTheToolbarWithOnlyUpdatePreviews() throws Exception {
		final String page = page(GUEST, "/notes/albums/");

		assertThat(part(page, "<ul class=\"documents\">", "</ul>")).contains("<li class=\"card document\">", "summer");

		assertThat(page).contains("Update previews", "<p class=\"notice\" role=\"status\"></p>",
				"<script type=\"module\" src=\"/ui/folder/previews.js\"></script>")
				.doesNotContain("New file", "/ui/folder/page.js");
	}

	/** f28 step 4 (D4): a mail unpacked before meta.yaml existed: the job adds its facts, so the page offers it. */
	@Test
	void aFolderUnpackedWithoutFactsOffersUpdatePreviews() throws Exception {
		final Path mail = REPOSITORIES.path("notes/mails/2026-12-02 Invoices");
		Files.writeString(mail.resolve(".tags"), "unpacked:email\n");
		Files.writeString(mail.resolve("2026-12-02 Invoices.eml"), "From: bob@example.com\r\nSubject: Invoices\r\n\r\nHi\r\n");

		assertThat(page(ARTEM, "/notes/mails/")).contains("Update previews", "previews.js");

		Files.writeString(mail.resolve("meta.yaml"), "subject: Invoices\n");
		assertThat(page(ARTEM, "/notes/mails/")).doesNotContain("Update previews", "previews.js");
	}

	@Test
	void aFolderWithoutPicturesOrDocumentsHasNoPreviewsNorTheirAction() throws Exception {
		final String page = page(ARTEM, "/notes/texts/");

		assertThat(page).doesNotContain("class=\"documents\"", "Update previews", "previews.js", "lightbox");
	}

	@Test
	void outOfDateFailedAndPartlyMadeAreSaid() {
		final Thumbnails.FileThumbnails out = new Thumbnails.FileThumbnails(ThumbnailCache.State.OUT_OF_DATE, List.of(), 0, null);
		final Thumbnails.FileThumbnails failed = new Thumbnails.FileThumbnails(ThumbnailCache.State.FAILED, List.of(), 0,
				"the PDF is protected by a password");
		final Thumbnails.FileThumbnails partly = new Thumbnails.FileThumbnails(ThumbnailCache.State.READY,
				List.of(new Thumbnails.PageImage(1, "/x", 1, 1, "/x?size=large")), 312, null);
		final Thumbnails.FileThumbnails ready = new Thumbnails.FileThumbnails(ThumbnailCache.State.READY,
				List.of(new Thumbnails.PageImage(1, "/x", 1, 1, "/x?size=large")), 1, null);

		assertThat(out.words()).isEqualTo("Preview out of date.");
		assertThat(failed.words()).isEqualTo("No preview: the PDF is protected by a password.");
		assertThat(partly.words()).isEqualTo("The first 1 of 312 pages.");
		assertThat(ready.words()).isNull();
	}
}
