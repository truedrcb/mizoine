package com.gratchev.mizoine;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@code /favicon.ico}: the logo as an icon ({@code ui/favicon.ico}, compared with it in {@code pages.LogoTest}), without login, also on the login
 * page. Access rules for {@code /ui/**} in general: {@link UiResourcesTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FaviconTest {

	private final MockMvc mockMvc;

	FaviconTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void iconIsServedWithoutLogin() throws Exception {
		// Accept as a browser sends it for page loads: D6 must not turn it into HTML
		mockMvc.perform(get(WebConfig.FAVICON_PATH).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().contentType("image/x-icon"))
				.andExpect(content().bytes(Files.readAllBytes(Path.of("src/main/resources/ui/favicon.ico"))));
	}

	/**
	 * Fixed in use 2026-12-23 (f12 step 89): the pages name their icons, as mizoine.info does: the logo as SVG, which
	 * browsers prefer, and the bitmap. A browser keeps an icon it found by itself at /favicon.ico for long, whatever
	 * the server says: without these it went on showing the old logo.
	 */
	@Test
	void everyPageNamesItsIcons() throws Exception {
		final String icons = "<link rel=\"icon\" type=\"image/svg+xml\" href=\"/ui/mizoine.svg\">\n"
				+ "\t<link rel=\"icon\" href=\"/ui/favicon.ico\" sizes=\"16x16 32x32 48x48\">";
		// the server pages' one head, here the login page's
		mockMvc.perform(get("/login").accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(icons)));
		// the editor, a static page
		org.assertj.core.api.Assertions.assertThat(Files.readString(Path.of("src/main/resources/ui/editor.html")))
				.contains(icons);
	}

	@Test
	void browsersMayCacheTheIcon() throws Exception {
		mockMvc.perform(get(WebConfig.FAVICON_PATH))
				.andExpect(header().string("Cache-Control", "max-age=604800, public"));
	}
}
