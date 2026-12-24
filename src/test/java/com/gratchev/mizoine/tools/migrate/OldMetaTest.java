package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.facts.MetaFile;

/** f29 step 1: a {@code meta.json} of the old Mizoine. */
class OldMetaTest {

	@Test
	void readsTitleCreatorAndDate() {
		final OldMeta meta = OldMeta.parse("""
				{"title": " Development ", "creationDate": "14-12-2017 17:13:00", "creator": "artem"}""");
		assertThat(meta.title()).contains("Development");
		assertThat(meta.creator()).contains("artem");
		assertThat(meta.created()).contains(LocalDateTime.of(2017, 12, 14, 17, 13));
		assertThat(meta.rest()).isEmpty();
	}

	@Test
	void missingAndNullAreNothing() {
		final OldMeta meta = OldMeta.parse("{\"title\": null}");
		assertThat(meta).isEqualTo(OldMeta.NONE);
	}

	@Test
	void aFoldersFactsAreMetaYaml() {
		assertThat(MetaFile.text(OldMeta.parse("""
				{"title": "Installation: how", "creationDate": "17-04-2019 15:56:52+0200", "creator": "amadeus",
				 "icon": "fas fa-flask", "order": 3}""").facts())).isEqualTo("""
				title: "Installation: how"
				author: amadeus
				created: 2019-04-17T15:56:52+02:00
				icon: fas fa-flask
				order: 3
				""");
	}

	@Test
	void aDateWithoutOffsetStaysWithoutOne() {
		assertThat(OldMeta.parse("{\"creationDate\": \"17-04-2019 15:56:52\"}").facts().values())
				.containsExactly(java.util.Map.entry("created", "2019-04-17T15:56:52"));
	}

	@Test
	void anUnreadableDateIsKeptAsWritten() {
		final OldMeta meta = OldMeta.parse("{\"creationDate\": \"yesterday\"}");
		assertThat(meta.created()).isEmpty();
		assertThat(meta.rest()).containsExactly(java.util.Map.entry("creationDate", "yesterday"));
	}

	@Test
	void whatElseItHoldsIsKeptFlat() {
		assertThat(OldMeta.parse("""
				{"messageId": "A1", "from": "x", "messageHeaders": {"from": "y", "to": "a\\nb"}, "list": ["p", "q"], "no": {}}""")
				.rest()).containsExactly(java.util.Map.entry("messageId", "A1"), java.util.Map.entry("from", "x"),
				java.util.Map.entry("messageHeaders.from", "y"), java.util.Map.entry("to", "a b"),
				java.util.Map.entry("list", "p, q"));
	}

	@Test
	void readsAnAttachmentsNames() {
		final OldMeta meta = OldMeta.parse("""
				{"fileName": "file a.png", "upload": {"originalFileName": "a.png", "name": "uploadFilesInput",
				 "contentType": "image/png", "size": 1107}}""");
		assertThat(meta.fileName()).contains("file a.png");
		assertThat(meta.originalName()).contains("a.png");
		assertThat(meta.contentType()).contains("image/png");
		assertThat(meta.rest()).isEmpty();
	}

	@Test
	void refusesWhatIsNoObject() {
		assertThatThrownBy(() -> OldMeta.parse("[1]")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> OldMeta.parse("{\"title\": ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> OldMeta.parse("")).isInstanceOf(IllegalArgumentException.class);
	}
}
