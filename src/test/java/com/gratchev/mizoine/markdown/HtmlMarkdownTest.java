package com.gratchev.mizoine.markdown;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

/**
 * f17 step 2 (D6): a mail's HTML as Markdown, so it reads as every Markdown file. Only the structure a mail's text
 * has; nothing of the HTML stays active (the Markdown is shown with HTML as text, f02 D24).
 */
class HtmlMarkdownTest {

	private static String md(final String html) {
		return HtmlMarkdown.of(html, Function.identity());
	}

	@Test
	void headingsAndParagraphs() {
		assertThat(md("<h1>Big sale</h1><p>All half price.</p><div>Until Sunday.</div><h3>Small print</h3>"))
				.isEqualTo("# Big sale\n\nAll half price.\n\nUntil Sunday.\n\n### Small print\n");
	}

	@Test
	void emphasisCodeAndStruckText() {
		assertThat(md("<p><b>bold</b>, <strong>strong</strong>, <i>it</i>, <em>em</em>, <code>x = 1</code>, <s>old</s></p>"))
				.isEqualTo("**bold**, **strong**, *it*, *em*, `x = 1`, ~~old~~\n");
	}

	@Test
	void whiteSpaceIsCollapsedAndLineBreaksKept() {
		assertThat(md("<p>Hello\n   Alice,<br>see   you<br/>Bob</p>")).isEqualTo("Hello Alice,\\\nsee you\\\nBob\n");
	}

	@Test
	void linksAndNoPicturesFromElsewhere() {
		// a picture from the web (or a tracking pixel) is not part of the mail: left out, as a link of nothing else
		assertThat(md("<p>See <a href=\"https://example.org/a b\">the shop</a>. <img src=\"https://x.example/p.png\" alt=\"Logo\">"
				+ "<a href=\"https://x.example/sale\"><img src=\"https://x.example/banner.png\"></a>"
				+ "<img src=\"data:image/png;base64,iVBO\" alt=\"inline\"><img src=\"//x.example/t.gif\"></p>"))
				.isEqualTo("See [the shop](<https://example.org/a b>).\n");
	}

	@Test
	void aPictureOfTheMailLeadsToItsFile() {
		final Map<String, String> files = Map.of("logo@example.com", "logo (2).png");

		assertThat(HtmlMarkdown.of("<p><img src=\"cid:logo@example.com\" alt=\"Logo\"><img src=\"cid:gone\"></p>",
				id -> files.getOrDefault(id, "")))
				.isEqualTo("![Logo](<logo (2).png>)\n");
	}

	@Test
	void aLinkWithoutAddressIsItsText() {
		assertThat(md("<p><a>plain</a> <a href=\"\">empty</a></p>")).isEqualTo("plain empty\n");
	}

	@Test
	void listsAlsoNested() {
		assertThat(md("<ul><li>one</li><li>two<ol><li>a</li><li>b</li></ol></li></ul>"))
				.isEqualTo("- one\n- two\n  1. a\n  2. b\n");
	}

	@Test
	void quotesCodeBlocksAndRules() {
		assertThat(md("<blockquote><p>You wrote:</p><p>yes</p></blockquote><hr><pre>a  b\n  c</pre>"))
				.isEqualTo("> You wrote:\n>\n> yes\n\n---\n\n```\na  b\n  c\n```\n");
	}

	@Test
	void aTableIsOneLinePerRow() {
		assertThat(md("<table><tr><th>Item</th><th>Price</th></tr><tr><td>Tea</td><td>3 €</td></tr></table>"))
				.isEqualTo("Item | Price\n\nTea | 3 €\n");
	}

	@Test
	void scriptsStylesAndTheHeadAreLeftOut() {
		assertThat(md("<html><head><title>T</title><style>p{}</style></head><body><script>alert(1)</script>"
				+ "<noscript>x</noscript><p>Text</p></body></html>")).isEqualTo("Text\n");
	}

	@Test
	void whatMarkdownWouldReadAsMarkupStaysText() {
		assertThat(md("<p>*not bold* _x_ [y](z) &lt;not a tag&gt; # 5 | ~a~ `c` \\</p>"))
				.isEqualTo("\\*not bold\\* \\_x\\_ [y\\](z) \\<not a tag> # 5 | \\~a\\~ \\`c\\` \\\\\n");
	}

	@Test
	void plainTextKeepsItsCharactersWithoutBackslashes() {
		// only what Markdown would read as markup is escaped: everyday text stays as written
		final String text = "snake_case, 5 * 3, a < b, A & B, [Unsubscribe], C:\\Users, #1, 50|60, 3.5 kg, -5 °C, ~ 2 h";
		assertThat(md("<p>" + text.replace("&", "&amp;").replace("<", "&lt;") + "</p>")).isEqualTo(text + "\n");
	}

	@Test
	void nothingReadableIsEmpty() {
		assertThat(md("<html><body><p> </p></body></html>")).isEmpty();
	}

	@Test
	void codeWithFencesInItKeepsItsFence() {
		assertThat(md("<pre>before\n```\nafter</pre><p>text</p>")).isEqualTo("````\nbefore\n```\nafter\n````\n\ntext\n");
	}

	@Test
	void whatALineStartsWithStaysText() {
		// a list, a rule or a heading's underline in Markdown, but text in the mail
		// a line of === under a text makes it a heading; with a line break after it, it is no underline
		assertThat(md("<p>2024. A good year<br>- not a list<br>+ nor this<br># no heading<br>&gt; no quote<br>===</p>"
				+ "<p>1) one</p><p>* star</p><p>===<br>x</p>"))
				.isEqualTo("2024\\. A good year\\\n\\- not a list\\\n\\+ nor this\\\n\\# no heading\\\n"
						+ "\\> no quote\\\n\\===\n\n1\\) one\n\n\\* star\n\n===\\\nx\n");
	}

	@Test
	void anEntityWrittenAsTextStaysText() {
		assertThat(md("<p>&amp;copy; Shop &amp; Co</p>")).isEqualTo("\\&copy; Shop & Co\n");
	}
}
