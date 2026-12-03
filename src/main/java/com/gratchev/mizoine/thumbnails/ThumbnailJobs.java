package com.gratchev.mizoine.thumbnails;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.search.ApiCode;
import com.gratchev.mizoine.thumbnails.Thumbnails.Item;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Step 102 (D133): the jobs that make thumbnails, one at a time for the whole server, the others queued in order.
 * In memory: a restart ends them, the thumbnails made stay. A job's state is for the user who started it only; the
 * last {@value #KEPT} jobs are kept.
 */
public class ThumbnailJobs {

	private static final Logger log = LoggerFactory.getLogger(ThumbnailJobs.class);
	private static final int KEPT = 100;

	@Schema(description = "State of a job")
	public enum JobState implements ApiCode {
		/** Waiting for the jobs before it. */
		QUEUED,
		/** Making thumbnails. */
		RUNNING,
		/** Ended; the files that failed are named. */
		DONE
	}

	@Schema(description = "A job that makes thumbnails in the background")
	public record JobStatus(@Schema(description = "The job's id") String id,
			@Schema(description = "queued, running or done") JobState state,
			@Schema(description = "Files dealt with") int done,
			@Schema(description = "Files to deal with") int total,
			@Schema(description = "Files without thumbnails, by their path below the folder the job was started for")
			List<String> failed) {
	}

	/** A job's state, changed by the worker only. */
	private static final class Job {

		private final String id = UUID.randomUUID().toString();
		private final String user;
		private final String repository;
		private final int total;
		private final List<String> failed = new ArrayList<>();
		private JobState state = JobState.QUEUED;
		private int done;

		Job(final String user, final String repository, final int total) {
			this.user = user;
			this.repository = repository;
			this.total = total;
		}

		synchronized JobStatus status() {
			return new JobStatus(id, state, done, total, List.copyOf(failed));
		}

		synchronized void running() {
			state = JobState.RUNNING;
		}

		synchronized void dealtWith(final Item item, final boolean made) {
			done++;
			if (!made) {
				failed.add(item.name());
			}
		}

		synchronized void done() {
			state = JobState.DONE;
		}
	}

	private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("thumbnails").factory());
	private final Map<String, Job> jobs = new LinkedHashMap<>() {
		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(final Map.Entry<String, Job> eldest) {
			return size() > KEPT;
		}
	};

	/**
	 * Queues a job: each item made in order by {@code make}, which says whether it has its thumbnails afterwards.
	 *
	 * @param user who started it; {@code null} for Mizoine itself (step 104), whose jobs nobody follows
	 */
	JobStatus submit(final String user, final String repository, final List<Item> items, final Predicate<Item> make) {
		final Job job = new Job(user, repository, items.size());
		if (user != null) {
			synchronized (jobs) {
				jobs.put(job.id, job);
			}
		}
		worker.execute(() -> run(job, items, make));
		return job.status();
	}

	private static void run(final Job job, final List<Item> items, final Predicate<Item> make) {
		job.running();
		try {
			for (final Item item : items) {
				if (Thread.currentThread().isInterrupted()) {
					return;
				}
				job.dealtWith(item, make.test(item));
			}
		} catch (final RuntimeException e) {
			log.error("Thumbnail job {} in {} ended early: {}", job.id, job.repository, e.toString());
		} finally {
			job.done();
		}
	}

	/** The state of a job, for the user who started it in this repository; anyone else: none (D2). */
	Optional<JobStatus> status(final String user, final String repository, final String id) {
		synchronized (jobs) {
			return Optional.ofNullable(jobs.get(id))
					.filter(job -> job.user.equals(user) && job.repository.equals(repository)).map(Job::status);
		}
	}

	/** Ends the running job between two files and drops the queued ones. */
	void close() {
		worker.shutdownNow();
		try {
			worker.awaitTermination(10, TimeUnit.SECONDS);
		} catch (final InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
