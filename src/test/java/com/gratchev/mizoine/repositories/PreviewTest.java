package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Steps 84–85 (D110): what a preview shows of a Markdown file: its first five lines with text, and whether there is more. */
class PreviewTest {

	@Test
	void theFirstFiveNonEmptyLinesWithTheEmptyOnesBetween() {
		assertThat(Preview.lines("# Plan\n\none\n\ntwo\nthree\nfour\nfive\n", false))
				.isEqualTo(new Preview.Lines(null, "# Plan\n\none\n\ntwo\nthree\nfour", true));
	}

	@Test
	void fiveLinesAndNothingElseIsAll() {
		assertThat(Preview.lines("a\nb\n\nc\nd\ne\n\n\n", false)).isEqualTo(new Preview.Lines(null, "a\nb\n\nc\nd\ne", false));
		assertThat(Preview.lines("a\r\nb\r\n", false)).isEqualTo(new Preview.Lines(null, "a\nb", false));
		assertThat(Preview.lines("", false)).isEqualTo(new Preview.Lines(null, "", false));
	}

	@Test
	void aCutFileAlwaysHasMore() {
		assertThat(Preview.lines("one long line", true)).isEqualTo(new Preview.Lines(null, "one long line", true));
	}

	@Test
	void aSubfoldersPreviewTakesALeadingHeadingAsItsTitle() {
		assertThat(Preview.titled("\n# Comment *from* Bob #\n\nfirst\nsecond", false))
				.isEqualTo(new Preview.Lines("Comment from Bob", "first\nsecond", false));
		assertThat(Preview.titled("## Answer\na\nb\nc\nd\ne\nf", false))
				.isEqualTo(new Preview.Lines("Answer", "a\nb\nc\nd\ne", true));
	}

	@Test
	void withoutALeadingHeadingThereIsNoTitle() {
		assertThat(Preview.titled("text\n# Later", false)).isEqualTo(new Preview.Lines(null, "text\n# Later", false));
		// a hashtag is no heading
		assertThat(Preview.titled("#project\ntext", false)).isEqualTo(new Preview.Lines(null, "#project\ntext", false));
		// an empty heading is a heading without title
		assertThat(Preview.titled("#\ntext", false)).isEqualTo(new Preview.Lines(null, "text", false));
	}

	@Test
	void anEmptyReadmeHasNoTitleAndNoLines() {
		assertThat(Preview.titled("", false)).isEqualTo(new Preview.Lines(null, "", false));
		assertThat(Preview.titled("\n  \n", false)).isEqualTo(new Preview.Lines(null, "", false));
	}
}
