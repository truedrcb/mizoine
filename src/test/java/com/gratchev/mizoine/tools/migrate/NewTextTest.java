package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** f29 step 1 (D4, D5): the Markdown text of a migrated description, comment or note. */
class NewTextTest {

	private static final String MAIL = "{\"title\": \"Re: Mail\", \"creationDate\": \"07-06-2018 10:41:26+0200\","
			+ " \"creator\": \"Alice\", \"messageId\": \"A1\"}";

	@Test
	void theTitleIsTheHeadingOfATextWithoutOne() {
		assertThat(NewText.description("See below\n", meta("{\"title\": \"Comments\"}"))).isEqualTo("# Comments\n\nSee below\n");
		assertThat(NewText.description("", meta("{\"title\": \"Comments\"}"))).isEqualTo("# Comments\n");
	}

	@Test
	void aTextWithAHeadingStays() {
		for (final String text : new String[] {"hello\n\n## Links\n", "Links\n=====\n", "#\tLinks\n"}) {
			assertThat(NewText.description(text, meta("{\"title\": \"T\"}"))).as(text).isEqualTo(text);
		}
	}

	@Test
	void whatOnlyLooksLikeAHeadingIsNone() {
		for (final String text : new String[] {"```bash\n# a comment\n```\n", "#hashtag\n", "~~~\n# a\n```\n# b\n~~~\n",
				"two\nlines\n", "\n===\n"}) {
			assertThat(NewText.description(text, meta("{\"title\": \"T\"}"))).as(text).isEqualTo("# T\n\n" + text);
		}
	}

	@Test
	void withoutATitleNothingIsAdded() {
		assertThat(NewText.description("text", OldMeta.NONE)).isEqualTo("text");
	}

	@Test
	void aCommentBeginsWithItsAuthorAndTime() {
		assertThat(NewText.comment("Hi\n", meta("{\"creator\": \"Alice\", \"creationDate\": \"29-04-2019 08:59:18+0200\"}")))
				.isEqualTo("*Alice, 2019-04-29 08:59*\n\nHi\n");
		assertThat(NewText.comment("Hi\n", meta("{\"creator\": \"A*B\"}"))).isEqualTo("*A\\*B*\n\nHi\n");
		assertThat(NewText.comment("Hi\n", OldMeta.NONE)).isEqualTo("Hi\n");
	}

	@Test
	void aCommentKeepsWhatElseWasKnown() {
		assertThat(NewText.comment("Hi", meta(MAIL))).isEqualTo("""
				*Alice, 2018-06-07 10:41*

				# Re: Mail

				Hi

				---

				- messageId: A1
				""");
	}

	@Test
	void aTitleThatIsNotTheHeadingIsKept() {
		assertThat(NewText.comment("# First\n", meta("{\"title\": \"Other\"}"))).isEqualTo("# First\n\n---\n\n- title: Other\n");
		assertThat(NewText.comment("## Other ##\n", meta("{\"title\": \"Other\"}"))).isEqualTo("## Other ##\n");
	}

	@Test
	void doneTwiceIsDoneOnce() {
		final String once = NewText.comment("## Hi\n", meta(MAIL));
		assertThat(NewText.comment(once, meta(MAIL))).isEqualTo(once);
		final String empty = NewText.comment("", meta(MAIL));
		assertThat(NewText.comment(empty, meta(MAIL))).isEqualTo(empty);
	}

	@Test
	void aNoteOfAnAttachmentKeepsATitleOfItsOwn() {
		final OldMeta named = meta("{\"title\": \"a.png\", \"upload\": {\"originalFileName\": \"a.png\"}}");
		assertThat(NewText.note("# x\n", named)).isEqualTo("# x\n");
		assertThat(NewText.note("", named)).isEmpty();
		assertThat(NewText.note("", meta("{\"title\": \"A PNG\", \"upload\": {\"originalFileName\": \"a.png\"}}")))
				.isEqualTo("# A PNG\n");
		assertThat(NewText.note("", meta("{\"title\": \"f.png\", \"fileName\": \"f.png\", \"creator\": \"bob\"}"))).isEmpty();
	}

	private static OldMeta meta(final String json) {
		return OldMeta.parse(json);
	}
}
