package com.gratchev.mizoine.thumbnails;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.thumbnails.ThumbnailJobs.JobStatus;

/** Step 102 (D133): jobs are kept in memory, the last 100 of them, so that a server running long does not fill up. */
class ThumbnailJobsTest {

	private final ThumbnailJobs jobs = new ThumbnailJobs();

	@AfterEach
	void close() {
		jobs.close();
	}

	@Test
	void theLastHundredJobsAreKept() {
		final List<JobStatus> started = IntStream.range(0, 101)
				.mapToObj(i -> jobs.submit("artem", "notes", List.of(), item -> true)).toList();

		assertThat(jobs.status("artem", "notes", started.getFirst().id())).isEmpty();
		assertThat(jobs.status("artem", "notes", started.get(1).id())).isPresent();
		assertThat(jobs.status("artem", "notes", started.getLast().id())).isPresent();
	}
}
