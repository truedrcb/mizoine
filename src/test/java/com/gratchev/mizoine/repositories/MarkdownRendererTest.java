package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.repositories.MarkdownRenderer.Document;

/** Step 38: Markdown → HTML for the browser (T3.2), with GitHub's features, heading IDs (D23) and safety (D24). */
class MarkdownRendererTest {

	private static String html(final String markdown) {
		return MarkdownRenderer.render(markdown, "doc.md").html();
	}

	// heading IDs (D23): GitHub's rules, so links written for GitHub keep working

	@Test
	void headingsGetGitHubStyleIds() {
		assertThat(html("## Costs and Risks")).contains("<h2 id=\"costs-and-risks\">Costs and Risks</h2>");
	}

	@Test
	void repeatedHeadingsAreNumbered() {
		assertThat(html("# Notes\n\n# Notes\n\n# Notes"))
				.contains("id=\"notes\"").contains("id=\"notes-1\"").contains("id=\"notes-2\"");
	}

	@Test
	void nonAsciiLettersStayInIds() {
		assertThat(html("## Über uns")).contains("id=\"über-uns\"");
		assertThat(html("## Мой дом")).contains("id=\"мой-дом\"");
	}

	@Test
	void punctuationIsRemovedFromIds() {
		assertThat(html("## What's new? (2026)")).contains("id=\"whats-new-2026\"");
	}

	// relative references stay as written: the browser resolves them against the document's folder

	@Test
	void picturesAndLinksAreKeptAsWritten() {
		final String html = html("![Diagram](images/a.png)\n\n[Part](other.md#part) [Folder](sub/) [Up](../x.md)");

		assertThat(html)
				.contains("<img src=\"images/a.png\" alt=\"Diagram\" />")
				.contains("href=\"other.md#part\">Part</a>")
				.contains("href=\"sub/\">Folder</a>")
				.contains("href=\"../x.md\">Up</a>");
	}

	/** Reported by the user: a link to another website opens in a new window; a link within Mizoine in the same. */
	@Test
	void linksToOtherWebsitesOpenInANewWindow() {
		final String html = html("[Web](https://example.org/a) [Plain](HTTP://example.org) [Any](//cdn.example/x) "
				+ "see https://auto.example\n\n[Here](other.md) [Root](/notes/x.md) [Topic](#topic) [Mail](mailto:a@b.c)");

		for (final String web : List.of("Web", "Plain", "Any", "https://auto.example")) {
			assertThat(link(html, web)).as(web).contains("target=\"_blank\"", "rel=\"nofollow noopener noreferrer\"");
		}
		for (final String here : List.of("Here", "Root", "Topic", "Mail")) {
			assertThat(link(html, here)).as(here).doesNotContain("target");
		}
	}

	/** The attributes of the link with that text. */
	private static String link(final String html, final String text) {
		final Matcher link = Pattern.compile("<a ([^>]*)>" + Pattern.quote(text) + "</a>").matcher(html);
		assertThat(link.find()).as("a link '%s' in %s", text, html).isTrue();
		return link.group(1);
	}

	@Test
	void linkToAHeadingOnTheSamePageMatchesItsId() {
		assertThat(html("[see](#costs-and-risks)\n\n## Costs and Risks"))
				.contains("href=\"#costs-and-risks\"").contains("id=\"costs-and-risks\"");
	}

	// GitHub's Markdown features

	@Test
	void tables() {
		assertThat(html("| a | b |\n|---|---|\n| 1 | 2 |")).contains("<table>").contains("<td>1</td>");
	}

	@Test
	void strikethroughTaskListsAndAutolinks() {
		assertThat(html("~~gone~~")).contains("<del>gone</del>");
		assertThat(html("- [x] done\n- [ ] open")).contains("checkbox").contains("checked");
		assertThat(html("see https://example.org")).contains("href=\"https://example.org\"").contains(">https://example.org</a>");
	}

	@Test
	void fencedCodeKeepsItsLanguageForHighlightingLater() {
		assertThat(html("```java\nint x = 1;\n```")).contains("<code class=\"language-java\">int x = 1;");
	}

	// safety (D24): the Markdown is not trusted

	@Test
	void htmlInsideMarkdownIsShownAsText() {
		final String html = html("<script>alert(1)</script>\n\n<img src=x onerror=alert(1)>");

		assertThat(html).doesNotContain("<script").doesNotContain("<img src=x").contains("&lt;script&gt;");
	}

	@Test
	void unsafeLinkSchemesAreDropped() {
		assertThat(html("[x](javascript:alert(1)) ![y](javascript:alert(2))")).doesNotContain("javascript:");
	}

	// title

	@Test
	void titleIsTheFirstHeading() {
		final Document document = MarkdownRenderer.render("Intro\n\n## Plan *2026*\n\n# Later", "plan.md");

		assertThat(document.title()).isEqualTo("Plan 2026");
	}

	@Test
	void titleWithoutHeadingIsTheFileName() {
		assertThat(MarkdownRenderer.render("just text", "notes.md").title()).isEqualTo("notes.md");
	}

	@Test
	void emptyFirstHeadingFallsBackToTheFileName() {
		assertThat(MarkdownRenderer.render("#\n\ntext", "notes.md").title()).isEqualTo("notes.md");
	}

	@Test
	void textStaysAsWritten() {
		assertThat(html("мой дом - Über")).contains("<p>мой дом - Über</p>");
	}

	// steps 84–85 (D111): a preview on another page: relative references lead where they do on the file's own page

	@Test
	void aPreviewsRelativeReferencesGoToTheFilesFolder() {
		final String html = MarkdownRenderer.preview("![Photo](<a b.png>) [Part](other.md#part) [Up](../x.md) [Topic](#topic)",
				"README.md", "comment%201/");

		assertThat(html)
				.contains("<img src=\"comment%201/a b.png\" alt=\"Photo\" />")
				.contains("href=\"comment%201/other.md#part\">Part</a>")
				.contains("href=\"comment%201/../x.md\">Up</a>")
				.contains("href=\"comment%201/README.md#topic\">Topic</a>");
	}

	@Test
	void aPreviewKeepsAbsoluteReferences() {
		final String html = MarkdownRenderer.preview("[Web](https://example.org/a) [Root](/notes/x.md) [Mail](mailto:a@b.c) "
				+ "![Pic](//cdn.example/p.png)", "README.md", "comment/");

		assertThat(html)
				.contains("href=\"https://example.org/a\"")
				.contains("href=\"/notes/x.md\"")
				.contains("href=\"mailto:a@b.c\"")
				.contains("src=\"//cdn.example/p.png\"");
	}

	@Test
	void aPreviewOpensLinksToOtherWebsitesInANewWindowToo() {
		final String html = MarkdownRenderer.preview("[Web](https://example.org) [Here](b.md)", "a.md", "sub/");

		assertThat(link(html, "Web")).contains("href=\"https://example.org\"", "target=\"_blank\"");
		assertThat(link(html, "Here")).contains("href=\"sub/b.md\"").doesNotContain("target");
	}

	@Test
	void aPreviewInTheSameFolderLeadsAnchorsToItsFile() {
		final String html = MarkdownRenderer.preview("[Topic](#topic) [Other](b.md)", "plan ü.md", "");

		assertThat(html).contains("href=\"plan%20%C3%BC.md#topic\"").contains("href=\"b.md\"");
	}

	@Test
	void aPreviewIsAsSafeAsThePage() {
		assertThat(MarkdownRenderer.preview("<script>x</script>\n\n[x](javascript:alert(1))", "a.md", "sub/"))
				.doesNotContain("<script").doesNotContain("javascript:");
	}
}
