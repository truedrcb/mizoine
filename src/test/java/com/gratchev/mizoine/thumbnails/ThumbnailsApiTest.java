package com.gratchev.mizoine.thumbnails;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static com.gratchev.mizoine.thumbnails.TestPictures.encode;
import static com.gratchev.mizoine.thumbnails.TestPictures.marked;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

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
import org.springframework.test.web.servlet.ResultActions;

import com.gratchev.mizoine.TestRepositories;
import com.jayway.jsonpath.JsonPath;

/**
 * Step 102 (D132, D133, D139): thumbnails over HTTP. The state and pages of a file, all previews of a folder's page
 * in one answer, the images, and jobs that make them in the background. Access as for the file (D2).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ThumbnailsApiTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/photos/scans")
			.folder("notes/photos/notes-folder")
			.folder("notes/photos/album")
			.folder("notes/photos/tagged")
			.folder("notes/private")
			.folder("notes/other")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [photos]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.thumbnails.dir", () -> REPOSITORIES.path("thumbnails").toString());
	}

	@BeforeAll
	static void files() throws Exception {
		final Path photos = REPOSITORIES.path("notes/photos");
		Files.write(photos.resolve("beach.jpg"), encode(marked(400, 200), "jpg"));
		Files.write(photos.resolve("broken.png"), "not a picture".getBytes());
		Files.writeString(photos.resolve("plan.md"), "# Plan\n");
		Files.write(photos.resolve("scans/001.png"), encode(marked(200, 300), "png"));
		Files.write(photos.resolve("scans/002.png"), encode(marked(200, 300), "png"));
		Files.writeString(photos.resolve("scans/.tags"), "letter\n");
		// f28 step 4: its facts, as of an unpacked picture, keep it a folder of pictures
		Files.writeString(photos.resolve("scans/meta.yaml"), "type: image/png\n");
		Files.write(photos.resolve("notes-folder/a.png"), encode(marked(10, 10), "png"));
		Files.writeString(photos.resolve("notes-folder/README.md"), "# Not only pictures\n");
		Files.write(photos.resolve("album/a.png"), encode(marked(10, 10), "png"));
		Files.createDirectories(photos.resolve("album/more"));
		Files.writeString(photos.resolve("tagged/.tags"), "empty\n");
		Files.write(REPOSITORIES.path("notes/private/secret.jpg"), encode(marked(10, 10), "jpg"));
		try (PDDocument pdf = new PDDocument()) {
			pdf.addPage(new PDPage(PDRectangle.A4));
			pdf.addPage(new PDPage(PDRectangle.A4));
			pdf.save(photos.resolve("letter.pdf").toFile());
		}
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	ThumbnailsApiTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private ResultActions read(final String user, final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(user)).accept(MediaType.APPLICATION_JSON));
	}

	private ResultActions start(final String user, final String url) throws Exception {
		return mockMvc.perform(post(URI.create(url)).with(loggedInAs(user)).contentType(MediaType.APPLICATION_JSON));
	}

	/** Starts a job and waits until it ends; its last state. */
	private String made(final String user, final String url) throws Exception {
		final String job = start(user, url).andExpect(status().isAccepted())
				.andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/notes/.thumbnail-jobs/")))
				.andReturn().getResponse().getHeader("Location");
		for (int i = 0; i < 200; i++) {
			final String state = read(user, job).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			if (!"queued".equals(JsonPath.read(state, "$.state")) && !"running".equals(JsonPath.read(state, "$.state"))) {
				return state;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("job did not end");
	}

	/** f28 step 4 (D4): a folder unpacked before meta.yaml existed gets it from the job, beside its thumbnails. */
	@Test
	void theJobAddsTheFactsOfAnUnpackedFolder() throws Exception {
		final Path beach = Files.createDirectories(REPOSITORIES.path("notes/unpacked-before/beach"));
		Files.writeString(beach.resolve(".tags"), "unpacked:picture\n");
		Files.write(beach.resolve("beach.png"), encode(marked(10, 8), "png"));

		final String job = made(ARTEM, "/notes/.thumbnails/unpacked-before/");

		// the picture's thumbnail and the folder's facts
		assertThat((Integer) JsonPath.read(job, "$.total")).isEqualTo(2);
		assertThat((Integer) JsonPath.read(job, "$.done")).isEqualTo(2);
		assertThat((java.util.List<?>) JsonPath.read(job, "$.failed")).isEmpty();
		assertThat(Files.readString(beach.resolve("meta.yaml")))
				.isEqualTo("original-name: beach.png\ntype: image/png\nwidth: 10\nheight: 8\n");
		// done once: the next job has only the thumbnail, made already
		assertThat((Integer) JsonPath.read(made(ARTEM, "/notes/.thumbnails/unpacked-before/"), "$.total")).isEqualTo(1);
	}

	@Test
	void aPictureIsMissingUntilMadeThenReadyWithItsImage() throws Exception {
		Files.write(REPOSITORIES.path("notes/other/sea.jpg"), encode(marked(400, 200), "jpg"));
		read(ARTEM, "/notes/.thumbnails/other/sea.jpg").andExpect(status().isOk())
				.andExpect(jsonPath("$.state").value("missing")).andExpect(jsonPath("$.pages").isEmpty());

		final String job = made(ARTEM, "/notes/.thumbnails/other/sea.jpg");

		assertThat((String) JsonPath.read(job, "$.state")).isEqualTo("done");
		assertThat((Integer) JsonPath.read(job, "$.done")).isEqualTo(1);
		assertThat((Integer) JsonPath.read(job, "$.total")).isEqualTo(1);
		read(ARTEM, "/notes/.thumbnails/other/sea.jpg").andExpect(status().isOk())
				.andExpect(jsonPath("$.state").value("ready")).andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.pages[0].page").value(1))
				.andExpect(jsonPath("$.pages[0].image").value("/notes/.thumbnail/1/other/sea.jpg"))
				// never enlarged: lower than 320 px, it keeps its size
				.andExpect(jsonPath("$.pages[0].width").value(400)).andExpect(jsonPath("$.pages[0].height").value(200));
		final String etag = mockMvc.perform(get("/notes/.thumbnail/1/other/sea.jpg").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG))
				.andExpect(header().string("Cache-Control", org.hamcrest.Matchers.allOf(
						org.hamcrest.Matchers.containsString("private"), org.hamcrest.Matchers.containsString("no-cache"))))
				.andReturn().getResponse().getHeader("ETag");
		assertThat(etag).isNotBlank();
		mockMvc.perform(get("/notes/.thumbnail/1/other/sea.jpg").with(loggedInAs(ARTEM)).header("If-None-Match", etag))
				.andExpect(status().isNotModified());
		mockMvc.perform(get("/notes/.thumbnail/2/other/sea.jpg").with(loggedInAs(ARTEM))).andExpect(status().isNotFound());
	}

	/** f21 step 2 (D3, D4): the large image, made with the thumbnail; its address in the description. */
	@Test
	void eachPageHasItsLargeImageToo() throws Exception {
		Files.write(REPOSITORIES.path("notes/other/wave.jpg"), encode(marked(4000, 2000), "jpg"));
		mockMvc.perform(get("/notes/.thumbnail/1/other/wave.jpg?size=large").with(loggedInAs(ARTEM)))
				.andExpect(status().isNotFound());

		made(ARTEM, "/notes/.thumbnails/other/wave.jpg");

		read(ARTEM, "/notes/.thumbnails/other/wave.jpg")
				.andExpect(jsonPath("$.pages[0].large").value("/notes/.thumbnail/1/other/wave.jpg?size=large"));
		final byte[] large = mockMvc.perform(get("/notes/.thumbnail/1/other/wave.jpg?size=large").with(loggedInAs(ARTEM)))
				.andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG))
				.andExpect(header().exists("ETag"))
				.andReturn().getResponse().getContentAsByteArray();
		final java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(large));
		assertThat(image.getWidth()).isEqualTo(1600);
		assertThat(image.getHeight()).isEqualTo(800);
		mockMvc.perform(get("/notes/.thumbnail/2/other/wave.jpg?size=large").with(loggedInAs(ARTEM)))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/notes/.thumbnail/1/other/wave.jpg?size=huge").with(loggedInAs(ARTEM)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void aFileChangedAfterwardsIsOutOfDate() throws Exception {
		final Path file = REPOSITORIES.path("notes/other/dune.jpg");
		Files.write(file, encode(marked(400, 200), "jpg"));
		made(ARTEM, "/notes/.thumbnails/other/dune.jpg");

		Files.write(file, encode(marked(200, 400), "jpg"));

		read(ARTEM, "/notes/.thumbnails/other/dune.jpg").andExpect(jsonPath("$.state").value("out-of-date"))
				.andExpect(jsonPath("$.pages[0].width").value(400));
	}

	@Test
	void aFolderJobMakesWhatItsPageShowsAndItsAnswerHasAllPreviews() throws Exception {
		final String job = made(ARTEM, "/notes/.thumbnails/photos/");

		// beach.jpg, broken.png, letter.pdf (two pages, one file), the picture folder's 001.png and 002.png
		assertThat((Integer) JsonPath.read(job, "$.total")).isEqualTo(5);
		assertThat((String) JsonPath.read(job, "$.state")).isEqualTo("done");
		assertThat(JsonPath.<java.util.List<String>>read(job, "$.failed")).containsExactly("broken.png");
		read(ARTEM, "/notes/.thumbnails/photos/").andExpect(status().isOk())
				.andExpect(jsonPath("$.files['beach.jpg'].state").value("ready"))
				.andExpect(jsonPath("$.files['letter.pdf'].state").value("ready"))
				.andExpect(jsonPath("$.files['letter.pdf'].total").value(2))
				.andExpect(jsonPath("$.files['letter.pdf'].pages[1].image").value("/notes/.thumbnail/2/photos/letter.pdf"))
				.andExpect(jsonPath("$.files['broken.png'].state").value("failed"))
				.andExpect(jsonPath("$.files['broken.png'].reason").value("not a picture this server can read"))
				.andExpect(jsonPath("$.files['plan.md']").doesNotExist())
				// D140: a folder of only pictures is one document; a README makes it an ordinary folder
				.andExpect(jsonPath("$.folders.scans['001.png'].state").value("ready"))
				.andExpect(jsonPath("$.folders.scans['002.png'].pages[0].image").value("/notes/.thumbnail/1/photos/scans/002.png"))
				.andExpect(jsonPath("$.folders['notes-folder']").doesNotExist())
				// nor one with a subfolder, nor one without pictures
				.andExpect(jsonPath("$.folders.album").doesNotExist())
				.andExpect(jsonPath("$.folders.tagged").doesNotExist());
	}

	@Test
	void nothingOfWhatAUserMayNotReadIsShownNorMade() throws Exception {
		made(ARTEM, "/notes/.thumbnails/private/secret.jpg");
		mockMvc.perform(get("/notes/.thumbnail/1/private/secret.jpg").with(loggedInAs(ARTEM))).andExpect(status().isOk());

		read(GUEST, "/notes/.thumbnails/private/secret.jpg").andExpect(status().isNotFound());
		read(GUEST, "/notes/.thumbnails/private/").andExpect(status().isNotFound());
		mockMvc.perform(get("/notes/.thumbnail/1/private/secret.jpg").with(loggedInAs(GUEST))).andExpect(status().isNotFound());
		mockMvc.perform(get("/notes/.thumbnail/1/private/secret.jpg?size=large").with(loggedInAs(GUEST)))
				.andExpect(status().isNotFound());
		start(GUEST, "/notes/.thumbnails/private/secret.jpg").andExpect(status().isNotFound());
		read(GUEST, "/notes/.thumbnails/photos/missing.jpg").andExpect(status().isNotFound());
		read(ARTEM, "/notes/.thumbnails/photos/plan.md").andExpect(status().isNotFound());
		read(ARTEM, "/unknown/.thumbnails/photos/beach.jpg").andExpect(status().isNotFound());
	}

	/** D132: whoever may read the file starts a job; its state is the starter's alone. */
	@Test
	void aReaderMayStartAJobWhichOnlyTheyCanFollow() throws Exception {
		final String job = start(GUEST, "/notes/.thumbnails/photos/beach.jpg").andExpect(status().isAccepted())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andReturn().getResponse().getHeader("Location");

		read(ARTEM, job).andExpect(status().isNotFound());
		read(GUEST, "/notes/.thumbnail-jobs/unknown").andExpect(status().isNotFound());
	}
}
