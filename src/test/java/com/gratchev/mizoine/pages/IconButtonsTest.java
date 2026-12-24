package com.gratchev.mizoine.pages;

import static com.gratchev.mizoine.TestUsers.ARTEM;
import static com.gratchev.mizoine.TestUsers.loggedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.gratchev.mizoine.git.TestGit;

/**
 * Step 88: icons on the buttons (Font Awesome Free, served by Mizoine itself: CSP 'self'); every icon named in the
 * pages and their scripts exists in the served icon font's stylesheet. Step 91 (D117–D119): every button holds one
 * icon and its name as a label (the stylesheet shows or hides the label by the room there is), with a tooltip
 * ({@code title}); only the frame's search button is its icon alone, named by {@code aria-label}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class IconButtonsTest {

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

	private static final String ICONS = "/ui/vendor/fontawesome/css/fontawesome.min.css";
	private static final Pattern BUTTON = Pattern.compile("<button\\b([^>]*)>(.*?)</button>", Pattern.DOTALL);
	private static final Pattern ICON = Pattern.compile(
			"^\\s*<i class=\"fa-solid (fa-[a-z0-9-]+)\" aria-hidden=\"true\"></i>(<span class=\"label\">([^<]+)</span>)?\\s*$");
	private static final Pattern ARIA_LABEL = Pattern.compile("aria-label=\"([^\"]+)\"");
	private static final Pattern TITLE = Pattern.compile("title=\"([^\"]+)\"");
	/** The buttons that are their icon alone: a field beside them says what they do. */
	private static final Set<String> ICON_ONLY = Set.of("Search");
	private static final Pattern ICON_NAME = Pattern.compile("\\bfa-(?!solid\\b)[a-z0-9-]+");

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.search.index-dir", () -> REPOSITORIES.path("search-index").toString());
	}

	/** A Git working tree with a staged and an unstaged change, so that the Git page shows all its buttons. */
	@BeforeAll
	static void gitWithChanges() throws Exception {
		final TestGit git = new TestGit(REPOSITORIES.path("home"));
		final Path notes = git.repository(REPOSITORIES.path("notes"));
		Files.createDirectories(notes.resolve("inbox"));
		Files.writeString(notes.resolve("inbox/photo.jpg"), "photo");
		Files.writeString(notes.resolve("plan.md"), "# Plan");
		git.git(notes, "add", ".");
		git.git(notes, "commit", "-q", "-m", "files");
		Files.writeString(notes.resolve("plan.md"), "# Plan, staged");
		git.git(notes, "add", "plan.md");
		Files.writeString(notes.resolve("plan.md"), "# Plan, changed again");
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	private final MockMvc mockMvc;

	IconButtonsTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private String page(final String url) throws Exception {
		return mockMvc.perform(get(URI.create(url)).with(loggedInAs(ARTEM)).accept(MediaType.TEXT_HTML))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	private String file(final String url) throws Exception {
		return mockMvc.perform(get(url)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	/** The pages with buttons: start, folder (all its forms), Git, search, the search index, the editor. */
	private static final List<String> PAGES = List.of("/", "/notes/", "/notes/.git/", "/notes/.search?q=plan",
			"/notes/.search/index", "/ui/editor.html", "/login");

	@Test
	void everyButtonIsOneIconWithItsLabelAndATooltip() throws Exception {
		int labelled = 0;
		for (final String url : PAGES) {
			final Matcher button = BUTTON.matcher(page(url));
			while (button.find()) {
				final String attributes = button.group(1);
				final Matcher content = ICON.matcher(button.group(2));
				assertThat(content.matches()).as("content of a button on %s: %s", url, button.group()).isTrue();
				assertThat(TITLE.matcher(attributes).find()).as("title of %s on %s", button.group(), url).isTrue();
				final Matcher ariaLabel = ARIA_LABEL.matcher(attributes);
				if (content.group(2) == null) {
					assertThat(ariaLabel.find()).as("aria-label of %s on %s", button.group(), url).isTrue();
					assertThat(ICON_ONLY).as("icon alone on %s", url).contains(ariaLabel.group(1));
				} else {
					labelled++;
					assertThat(ariaLabel.find()).as("no second name besides the label: %s on %s", button.group(), url)
							.isFalse();
				}
			}
		}
		// the folder page alone has more than ten
		assertThat(labelled).isGreaterThan(20);
	}

	@Test
	void theServerPagesLoadTheIconsFromMizoineItself() throws Exception {
		for (final String url : PAGES) {
			assertThat(page(url)).as(url).contains("<link rel=\"stylesheet\" href=\"" + ICONS + "\">")
					.contains("<link rel=\"stylesheet\" href=\"/ui/vendor/fontawesome/css/solid.min.css\">");
		}
		assertThat(mockMvc.perform(get("/ui/vendor/fontawesome/webfonts/fa-solid-900.woff2")).andReturn().getResponse()
				.getContentType()).isEqualTo("font/woff2");
	}

	@Test
	void everyIconNamedInThePagesAndScriptsExists() throws Exception {
		final Set<String> named = new TreeSet<>();
		for (final String url : PAGES) {
			ICON_NAME.matcher(page(url)).results().map(MatchResult::group).forEach(named::add);
		}
		for (final String script : List.of("frame.js", "folder/elements.js", "folder/inbox.js", "folder/items.js",
				"folder/page.js", "folder/tags.js", "folder/uploads.js")) {
			ICON_NAME.matcher(file("/ui/" + script)).results().map(MatchResult::group).forEach(named::add);
		}
		final String icons = file(ICONS);

		assertThat(named).contains("fa-floppy-disk", "fa-trash-can", "fa-ellipsis");
		assertThat(named).allSatisfy(icon -> assertThat(icons).as(icon).containsPattern("\\." + icon + "[,{]"));
	}
}
