package com.gratchev.mizoine.unpack;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.GUEST;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;

import org.junit.jupiter.api.AfterAll;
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

/** f17 step 4 (D1), f28 step 3 (D10): {@code POST …/name?unpack} of a mail, picture or PDF: the new folder's address, or the reason. */
@SpringBootTest
@AutoConfigureMockMvc
class UnpackWebTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.file("notes/inbox/Hello.eml", sample("plain.eml"))
			.file("notes/inbox/Taken.eml", sample("plain.eml"))
			.folder("notes/inbox/Taken")
			.file("notes/inbox/plan.md", "# Plan")
			.file("notes/inbox/photo.png", png())
			.file("notes/inbox/Broken.eml", "no header\n")
			.file("notes/private/Mine.eml", sample("plain.eml"))
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n  guest: [inbox]\n");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.search.index-dir", () -> REPOSITORIES.path("search-index").toString());
	}

	@AfterAll
	static void deleteTree() throws IOException {
		REPOSITORIES.delete();
	}

	private static byte[] png() {
		try {
			final java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
			javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 3, java.awt.image.BufferedImage.TYPE_INT_RGB),
					"png", png);
			return png.toByteArray();
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static byte[] sample(final String name) {
		try (InputStream in = UnpackWebTest.class.getResourceAsStream("/mails/" + name)) {
			return in.readAllBytes();
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private final MockMvc mockMvc;

	UnpackWebTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private ResultActions unpack(final String path, final String user) throws Exception {
		return mockMvc.perform(post(URI.create(path + "?unpack")).with(loggedInAs(user))
				.contentType(MediaType.APPLICATION_JSON));
	}

	@Test
	void theNewFolderIsAnswered() throws Exception {
		unpack("/notes/inbox/Hello.eml", GUEST)
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/notes/inbox/Hello/"))
				.andExpect(jsonPath("$.url").value("/notes/inbox/Hello/"));

		assertThat(REPOSITORIES.path("notes/inbox/Hello/Hello.eml")).exists();
		assertThat(Files.readString(REPOSITORIES.path("notes/inbox/Hello/README.md"))).startsWith("# Grüße aus Berlin\n");
	}

	@Test
	void aPictureBecomesAFolderWithItsFacts() throws Exception {
		unpack("/notes/inbox/photo.png", GUEST)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.url").value("/notes/inbox/photo/"));

		assertThat(REPOSITORIES.path("notes/inbox/photo/photo.png")).exists();
		assertThat(Files.readString(REPOSITORIES.path("notes/inbox/photo/meta.yaml")))
				.isEqualTo("original-name: photo.png\ntype: image/png\nwidth: 4\nheight: 3\n");
	}

	@Test
	void theReasonWhenNot() throws Exception {
		unpack("/notes/inbox/Taken.eml", ARTEM).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Taken is there already (a folder or a file of that name): nothing unpacked."));
		unpack("/notes/inbox/plan.md", ARTEM).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Only mails (.eml), pictures and PDFs are unpacked."));
		unpack("/notes/inbox/Broken.eml", ARTEM).andExpect(status().isBadRequest());
		unpack("/notes/inbox/", ARTEM).andExpect(status().isBadRequest());
	}

	@Test
	void notFoundWhereTheUserMayNotWrite() throws Exception {
		unpack("/notes/private/Mine.eml", GUEST).andExpect(status().isNotFound());
		unpack("/notes/inbox/Gone.eml", ARTEM).andExpect(status().isNotFound());
		assertThat(REPOSITORIES.path("notes/private/Mine")).doesNotExist();
	}

	@Test
	void onlyWhenLoggedIn() throws Exception {
		// a browser without a session is sent to the login, as everywhere; nothing is unpacked
		mockMvc.perform(post(URI.create("/notes/inbox/Taken.eml?unpack")).contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().is3xxRedirection());
		assertThat(REPOSITORIES.path("notes/inbox/Taken.eml")).exists();
	}
}
