package com.gratchev.mizoine.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Step 90 (D123): the UI's building blocks, named once in {@code mizoine.css}, and a static gallery page that shows
 * each of them once, for the live check at every width and in both colour schemes.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GalleryPageTest {

	private static final Pattern CLASS_ATTRIBUTE = Pattern.compile("class=\"([^\"]+)\"");

	private final MockMvc mockMvc;

	GalleryPageTest(@Autowired final MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private MockHttpServletResponse get(final String url) throws Exception {
		return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)).andReturn()
				.getResponse();
	}

	private String gallery() throws Exception {
		return get("/ui/gallery.html").getContentAsString(StandardCharsets.UTF_8);
	}

	private String css() throws Exception {
		return get("/ui/mizoine.css").getContentAsString(StandardCharsets.UTF_8);
	}

	@Test
	void theGalleryIsServedWithoutLogin() throws Exception {
		final MockHttpServletResponse response = get("/ui/gallery.html");

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(response.getContentType()).startsWith("text/html");
	}

	@Test
	void theGalleryShowsEveryBuildingBlock() throws Exception {
		final Set<String> used = classes(gallery());

		assertThat(used).contains("toolbar", "primary", "danger", "card", "badge", "notice", "refused", "done", "busy",
				"label");
		assertThat(gallery()).contains("<link rel=\"stylesheet\" href=\"/ui/mizoine.css\">");
	}

	/** Step 98 (D121): the cards as a folder page lists them, enough to see the columns change with the width. */
	@Test
	void theGalleryShowsCardsSideBySideAsAFolderPageDoes() throws Exception {
		final String gallery = gallery();
		final int list = gallery.indexOf("<ul class=\"notes\">");

		assertThat(list).isNotNegative();
		assertThat(Pattern.compile("<li class=\"card\">").matcher(gallery.substring(list, gallery.indexOf("</ul>", list)))
				.results().count()).isEqualTo(5);
	}

	/** f15 step 112, f20: the mail page's list, with lines long enough to see them cut and wrap on the phone. */
	@Test
	void theGalleryShowsTheMailPage() throws Exception {
		assertThat(gallery()).contains("<section id=\"mail\">").contains("<ul class=\"progress\">", "<ul class=\"mails\">")
				.contains("<p class=\"result done\">").contains("Back to the inbox")
				.doesNotContain("<dialog id=\"mail\"");
	}

	/** f21: a page shown large, with its bar: previous, where, next, Open the file, close. */
	@Test
	void theGalleryShowsCommitsAndTheChangesOfAFile() throws Exception {
		assertThat(gallery()).contains("<ul class=\"commits\">", "not pushed", "<table class=\"diff\"",
				"<tr class=\"added\">", "<tr class=\"removed\">", "<span class=\"sign\">−</span>", "Binary file: not shown");
	}

	@Test
	void theGalleryShowsTheLightbox() throws Exception {
		assertThat(gallery()).contains("<div class=\"lightbox\">", "Page 2 of 3", "Open the file", "fa-chevron-left",
				"fa-chevron-right", "fa-xmark");
	}

	/**
	 * f21 step 4 (found in the live check): a toolbar is a size container, so it has no width of its own; centred in
	 * the lightbox's column it got none, and its buttons stood in a column. It takes the whole width instead.
	 */
	@Test
	void theLightboxBarTakesTheWholeWidth() throws Exception {
		assertThat(rule(".lightbox .toolbar {")).contains("align-self: stretch");
	}

	/** f16 (D2, f13 D130): the drop field only for a computer, as "Upload from phone"; shown in the gallery. */
	@Test
	void theDropFieldIsForAComputerOnly() throws Exception {
		final String css = css();
		final int phone = css.indexOf("@media (pointer: coarse), (hover: none), (max-width: 40em) {");

		assertThat(css.substring(phone, css.indexOf('}', phone))).contains(".drop");
		assertThat(gallery()).contains("<div class=\"drop\">").contains("<div class=\"drop over\">");
	}

	@Test
	void theGalleryUsesOnlyClassesThatTheStylesheetDefines() throws Exception {
		final String css = css();

		assertThat(classes(gallery())).filteredOn(name -> !name.startsWith("fa-"))
				.allSatisfy(name -> assertThat(css).as(name).containsPattern("\\." + Pattern.quote(name) + "\\b"));
	}

	/** f24 step 2 (D3, D4): the switch, on and off, the checkbox in its states, and the login page's card. */
	@Test
	void theGalleryShowsSwitchesCheckboxesAndTheLogin() throws Exception {
		assertThat(gallery()).contains("<label class=\"switch\"><input type=\"checkbox\" role=\"switch\">",
				"<label class=\"switch\"><input type=\"checkbox\" role=\"switch\" checked>", "<label class=\"field\">",
				"<label><input type=\"checkbox\" checked>", "<label><input type=\"checkbox\" disabled>");
	}

	/** f24 step 2: the boxes are drawn by the stylesheet: each state, and nothing moves for who asked for less motion. */
	@Test
	void theStylesheetDrawsEveryStateOfACheckbox() throws Exception {
		final String css = css();

		assertThat(css).contains("input[type=\"checkbox\"]:checked", "input[type=\"checkbox\"]:indeterminate",
				"input[type=\"checkbox\"]:disabled", "input[type=\"checkbox\"][role=\"switch\"]:checked");
		final int motion = css.indexOf("@media (prefers-reduced-motion: no-preference) {");
		assertThat(motion).isNotNegative();
		assertThat(css.substring(motion)).contains("transition:");
		assertThat(css.substring(0, motion)).doesNotContain("transition:");
	}

	/** f24 step 2: 44 px for a finger is the label's height; the rule for text fields must not stretch the drawn box. */
	@Test
	void theFingerSizeOfFieldsLeavesTheBoxesAlone() throws Exception {
		assertThat(css()).contains("input[name]:not([type=\"checkbox\"])").doesNotContain("input[name],");
	}

	/** f23: the frame with a folder's crumb beside a system page's chip, and its menu open. */
	@Test
	void theGalleryShowsTheFrameWithItsMenuOpen() throws Exception {
		assertThat(gallery()).contains("<header class=\"frame\">", "<details class=\"menu\" open>", "Log out alice",
				"<a href=\"#\">Git</a>", "<a href=\"#\" class=\"system\" title=\"Git page of notes\" "
						+ "aria-label=\"Git page of notes\"><span>.git</span></a>");
	}

	/**
	 * f23 step 1 (seen at 360 px): the menu opens to the left of its button, so the button stays at the right edge
	 * whatever stands before it, else the menu is cut off; and it opens over the cards' links (z-index 1).
	 */
	@Test
	void theOpenMenuIsInsideThePageAndOverItsContent() throws Exception {
		assertThat(rule("\ndetails.menu {")).contains("margin-left: auto");
		assertThat(rule("\ndetails.menu > div {")).contains("right: 0", "z-index: 2");
	}

	private String rule(final String selector) throws Exception {
		final String css = css();
		final int start = css.indexOf(selector);
		assertThat(start).as(selector).isNotNegative();
		return css.substring(start, css.indexOf('}', start));
	}

	/** f23 step 1: a narrow bar hides its buttons' words, but the menu's entries keep theirs. */
	@Test
	void theMenuKeepsItsWordsOnThePhone() throws Exception {
		assertThat(css()).contains(":is(button, a.button):not(.primary, .menu button) > .label");
	}

	@Test
	void theKeyboardFocusIsVisibleAndTheSizesAreNamedOnce() throws Exception {
		assertThat(css()).contains(":focus-visible").contains("--space-1:").contains("--space-2:").contains("--text-small:");
	}

	/**
	 * Issue 2026-12-03: the frame's band (its background and bottom line) reaches both edges of the window, also where
	 * the page itself is narrower (60em, 80em); its content stays in line with the page. Drawn outside the box only
	 * (a border image's outset), so the page never scrolls sideways. The look itself is for the live check.
	 */
	@Test
	void theFramesBandSpansTheWholeWindow() throws Exception {
		assertThat(rule("\nheader.frame {")).containsPattern("border-image:[^;]*\\bfill\\b[^;]*\\b100vw\\b");
	}

	private static Set<String> classes(final String html) {
		final Set<String> names = new TreeSet<>();
		CLASS_ATTRIBUTE.matcher(html).results()
				.forEach(match -> names.addAll(Arrays.asList(match.group(1).trim().split("\\s+"))));
		return names;
	}
}
