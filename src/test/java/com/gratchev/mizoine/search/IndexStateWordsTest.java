package com.gratchev.mizoine.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Step 96: the state of a search index in words on the pages, with the kind of its badge; the codes stay in JSON. */
class IndexStateWordsTest {

	private static final Instant CHANGED = Instant.parse("2026-11-30T13:05:00Z");

	private static IndexReport report(final IndexStatus status, final Instant newestFile) {
		return new IndexReport("notes", status, Optional.empty(), true, false, true, Optional.empty(),
				Optional.of(CHANGED), Optional.of(CHANGED), Optional.ofNullable(newestFile), Optional.empty(),
				Optional.empty(), Optional.empty());
	}

	@Test
	void eachStateInWords() {
		assertThat(report(IndexStatus.NOT_INDEXED, null).stateWords()).isEqualTo("Not indexed yet");
		assertThat(report(IndexStatus.NEEDS_REINDEXING, null).stateWords()).isEqualTo("Needs reindexing");
		assertThat(report(IndexStatus.REINDEXING, null).stateWords()).isEqualTo("Being rebuilt");
		assertThat(report(IndexStatus.FAILED, null).stateWords()).isEqualTo("Failed");
		assertThat(report(IndexStatus.INDEXED, CHANGED).stateWords()).isEqualTo("Up to date");
	}

	@Test
	void anIndexWithAFileNewerThanItsLastChangeIsOutOfDate() {
		assertThat(report(IndexStatus.INDEXED, CHANGED.plusSeconds(1)).stateWords()).isEqualTo("Out of date");
		assertThat(report(IndexStatus.INDEXED, null).stateWords()).isEqualTo("Up to date");
		// files, but no change of the index known: nothing says it holds them
		final IndexReport unknown = new IndexReport("notes", IndexStatus.INDEXED, Optional.empty(), true, false, true,
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(CHANGED), Optional.empty(), Optional.empty(),
				Optional.empty());
		assertThat(unknown.stateWords()).isEqualTo("Out of date");
	}

	@Test
	void upToDateIsDoneBeingRebuiltNeutralTheRestToAct() {
		assertThat(report(IndexStatus.INDEXED, CHANGED).stateKind()).isEqualTo("done");
		assertThat(report(IndexStatus.REINDEXING, null).stateKind()).isEmpty();
		assertThat(report(IndexStatus.INDEXED, CHANGED.plusSeconds(1)).stateKind()).isEqualTo("refused");
		assertThat(report(IndexStatus.NOT_INDEXED, null).stateKind()).isEqualTo("refused");
	}
}
