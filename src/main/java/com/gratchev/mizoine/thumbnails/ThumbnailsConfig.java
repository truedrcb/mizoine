package com.gratchev.mizoine.thumbnails;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.gratchev.mizoine.MizoineProperties;
import com.gratchev.mizoine.repositories.RepositoryChange;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.ShownFolders;
import com.gratchev.mizoine.unpack.UnpackedFacts;

/** Steps 99–106: thumbnails, a layer of its own on top of the files (BACKLOG §3). */
@Configuration
class ThumbnailsConfig implements WebMvcConfigurer {

	private final Thumbnails thumbnails;
	private final UnpackedFacts facts;

	/** Lazy: the interceptors are asked for before this configuration's own beans exist. */
	ThumbnailsConfig(@Lazy final Thumbnails thumbnails, @Lazy final UnpackedFacts facts) {
		this.thumbnails = thumbnails;
		this.facts = facts;
	}

	/** Step 103: the folder page's previews. */
	@Override
	public void addInterceptors(final InterceptorRegistry registry) {
		registry.addInterceptor(new PreviewsInterceptor(thumbnails, facts));
	}

	/** Step 104 (D141): Mizoine's own writes of pictures and PDFs get their thumbnails at once, in the background. */
	@Bean
	Updates thumbnailUpdates(final Thumbnails thumbnails, final ThumbnailJobs jobs) {
		return new Updates(thumbnails, jobs);
	}

	static final class Updates {

		private final Thumbnails thumbnails;
		private final ThumbnailJobs jobs;

		Updates(final Thumbnails thumbnails, final ThumbnailJobs jobs) {
			this.thumbnails = thumbnails;
			this.jobs = jobs;
		}

		@EventListener
		void changed(final RepositoryChange change) {
			thumbnails.written(change).ifPresent(real -> jobs.submit(null, change.repository(),
					List.of(new Thumbnails.Item(real.segments(), real.segments().getLast())),
					item -> thumbnails.make(change.repository(), real)));
		}
	}

	@Bean
	ThumbnailCache thumbnailCache(final MizoineProperties properties) {
		return new ThumbnailCache(properties.thumbnails().dirPath());
	}

	@Bean
	Thumbnails thumbnails(final RepositoryFiles files, final ShownFolders shownFolders, final ThumbnailCache cache,
			final MizoineProperties properties) {
		return new Thumbnails(files, shownFolders, cache, ThumbnailMaker.STANDARD, properties.maxFileSize().toBytes());
	}

	@Bean(destroyMethod = "close")
	ThumbnailJobs thumbnailJobs() {
		return new ThumbnailJobs();
	}
}
