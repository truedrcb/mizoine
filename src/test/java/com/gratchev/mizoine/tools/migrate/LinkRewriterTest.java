package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** f29 step 1 (D8): links to the old places, in the text of {@code projects/P/issues/1/description.md}. */
class LinkRewriterTest {

	private static final String ISSUE = "projects/P/issues/1";
	private static final OldPlaces PLACES = new OldPlaces(Map.of(
			"projects/P", "P/",
			ISSUE, "P/P-1 One/",
			ISSUE + "/description.md", "P/P-1 One/README.md",
			ISSUE + "/attachments/abc12", "P/P-1 One/2020-01-02 my [old] pic.png",
			ISSUE + "/attachments/abc12/my pic.png", "P/P-1 One/2020-01-02 my [old] pic.png",
			ISSUE + "/attachments/doc34", "P/P-1 One/2020-01-02 a.pdf",
			ISSUE + "/comments/c1", "P/P-1 One/2020-01-02 1000 comment.md",
			"projects/P/issues/2", "P/P-2 Two/",
			"projects/P/issues/2/attachments/xyz99", "P/P-2 Two/2020-01-03 b (2).png"),
			Set.of("P/P-1 One/new.txt")::contains);

	private static final String PIC = "2020-01-02%20my%20%5Bold%5D%20pic.png";

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			![Logo][abc12]                                         | ![Logo](PIC)
			![Logo][abc12.lg]                                      | ![Logo](PIC)
			![abc12]                                               | ![2020-01-02 my \\[old\\] pic.png](PIC)
			![abc12] ![abc12]                                      | ![2020-01-02 my \\[old\\] pic.png](PIC) ![2020-01-02 my \\[old\\] pic.png](PIC)
			[text][abc12]                                          | [text](PIC)
			![Scan][doc34]                                         | [Scan](2020-01-02%20a.pdf)
			![x](/attachments/projects/P/issues/1/attachments/abc12/my%20pic.png) | ![x](PIC)
			![x](abc12/preview.jpg)                                | ![x](PIC)
			![x](attachments/abc12/preview.jpg)                    | ![x](PIC)
			![x](doc34/preview.jpg)                                | [x](2020-01-02%20a.pdf)
			[x](</attachments/projects/P/issues/1/attachments/abc12/my pic.png> "t") | [x](PIC "t")
			[x](/issue/P-1/abc12/preview.jpg)                      | [x](PIC)
			[x](/issue/P-1/attachment/abc12)                       | [x](PIC)
			[x](/attachment/P-1/abc12)                             | [x](PIC)
			[x](/issue/P-1/comment/c1)                             | [x](2020-01-02%201000%20comment.md)
			[x](/issue/P-2)                                        | [x](../P-2%20Two/)
			[x](/issue/P-2/xyz99/preview.jpg)                      | [x](../P-2%20Two/2020-01-03%20b%20%282%29.png)
			[P-2](issue)                                           | [P-2](../P-2%20Two/)
			[the other](issue-P-2)                                 | [the other](../P-2%20Two/)
			[x](/issue/P-1#top)                                    | [x](./#top)
			[x](/project/P)                                        | [x](../)
			[x](/issues/P/)                                        | [x](../)
			[x](../2/)                                             | [x](../P-2%20Two/)
			[x](description.md)                                    | [x](README.md)
			[![abc12]](/issue/P-2)                                 | [![2020-01-02 my \\[old\\] pic.png](PIC)](../P-2%20Two/)
			[ref]: /issue/P-2 "t"                                  | [ref]: ../P-2%20Two/ "t"
			<img src="/issue/P-1/abc12/preview.jpg" alt="a">       | <img src="PIC" alt="a">
			""")
	void rewrites(final String old, final String expected) {
		final LinkRewriter.Rewritten rewritten = rewrite(old + "\n");
		assertThat(rewritten.text()).isEqualTo(expected.replace("PIC", PIC) + "\n");
		assertThat(rewritten.unresolved()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"[a](https://example.com/issue/P-1)", "[a](mailto:a@b.c)", "[a](#top)", "[a](//host/x)", "[a]()",
			"`![abc12]` and ``[x](/issue/P-1)``", "```\n![abc12]\n```", "~~~md\n[x](/issue/P-1)\n~~~", "~~~[x](/issue/P-1)\ncode\n~~~", "- [ ] to do", "[abc]",
			"[a][b]\n\n[B]: https://example.com", "![b][]\n\n[b]: https://example.com", "[x](new.txt)", "[x](./new.txt#l1)"})
	void leaves(final String text) {
		final LinkRewriter.Rewritten rewritten = rewrite(text);
		assertThat(rewritten.text()).isEqualTo(text);
		assertThat(rewritten.unresolved()).isEmpty();
	}

	@Test
	void namesWhatItCannotResolve() {
		final String text = """
				[a](/swagger-ui.html) [b](/issue/P-9) [c](gone.txt) ![d][lost1]
				[e](%zz) [NO-1](issue) [f](a%00b) [g](%00) ![lost2]
				[link1]: /something
				""";
		final LinkRewriter.Rewritten rewritten = rewrite(text);
		assertThat(rewritten.text()).isEqualTo(text);
		assertThat(rewritten.unresolved()).containsExactly("/swagger-ui.html", "/issue/P-9", "gone.txt", "[lost1]", "%zz",
				"issue", "a%00b", "%00", "[lost2]", "/something");
	}

	@Test
	void aSecondTimeChangesNothing() {
		final String once = rewrite("![abc12] [x](/issue/P-2) [y](/issue/P-1/abc12/a.png)").text();
		final OldPlaces after = new OldPlaces(Map.of(), Set.of("P/P-2 Two", "P/P-1 One/2020-01-02 my [old] pic.png")::contains);
		final LinkRewriter.Rewritten again = new LinkRewriter(after).rewrite(once, ISSUE + "/description.md", "P/P-1 One/README.md");
		assertThat(again.text()).isEqualTo(once);
		assertThat(again.unresolved()).isEmpty();
	}

	@Test
	void fromACommentAndAProject() {
		assertThat(new LinkRewriter(PLACES).rewrite("![abc12] ![x](abc12/preview.jpg)", ISSUE + "/comments/c1/description.md",
				"P/P-1 One/2020-01-02 1000 comment.md").text()).endsWith("![x](" + PIC + ")").doesNotContain("[abc12]");
		assertThat(new LinkRewriter(PLACES).rewrite("[x](issues/1/)", "projects/P/description.md", "P/README.md").text())
				.isEqualTo("[x](P-1%20One/)");
	}

	private static LinkRewriter.Rewritten rewrite(final String text) {
		return new LinkRewriter(PLACES).rewrite(text, ISSUE + "/description.md", "P/P-1 One/README.md");
	}
}
