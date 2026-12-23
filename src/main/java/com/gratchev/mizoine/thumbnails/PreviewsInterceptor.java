package com.gratchev.mizoine.thumbnails;

import java.security.Principal;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import com.gratchev.mizoine.files.FileSizes;
import com.gratchev.mizoine.repositories.FolderListing;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.unpack.UnpackedFacts;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Step 103: gives the folder page its previews ({@code previews}), as the frame gets its parts: the folder page knows
 * nothing of thumbnails, and without this layer it shows its lists as before (BACKLOG §3).
 */
class PreviewsInterceptor implements HandlerInterceptor {

	private final Thumbnails thumbnails;
	private final UnpackedFacts facts;

	PreviewsInterceptor(final Thumbnails thumbnails, final UnpackedFacts facts) {
		this.thumbnails = thumbnails;
		this.facts = facts;
	}

	@Override
	public void postHandle(final HttpServletRequest request, final HttpServletResponse response, final Object handler,
			final ModelAndView modelAndView) {
		final Principal principal = request.getUserPrincipal();
		if (modelAndView == null || principal == null) {
			return;
		}
		if ("search-index".equals(modelAndView.getViewName())
				&& modelAndView.getModel().get("repository") instanceof final String repository) {
			space(principal.getName(), repository, modelAndView);
		}
		if (!"folder".equals(modelAndView.getViewName())
				|| !(modelAndView.getModel().get("listing") instanceof final FolderListing listing)) {
			return;
		}
		final List<String> folder = RepositoryFiles.segments(listing.path());
		try {
			final Thumbnails.FolderThumbnails shown = thumbnails.folder(principal.getName(), listing.repository(), folder);
			final String url = RepositoryFiles.url(listing.repository(),
					Stream.concat(Stream.of(".thumbnails"), folder.stream()).toList(), true);
			modelAndView.addObject("previews", new FolderPreviews(shown, url,
					!facts.missing(principal.getName(), listing.repository(), folder).isEmpty()));
		} catch (final NotVisibleException e) {
			// the listing was just shown: changed meanwhile; the page shows its lists without previews
		}
	}

	/** What the page says about the space taken (step 106). */
	record Space(String words, boolean removable) {
	}

	/** Step 106: the repository's search index page, its technical page, shows the space its thumbnails take. */
	private void space(final String user, final String repository, final ModelAndView modelAndView) {
		try {
			final ThumbnailCache.Usage usage = thumbnails.usage(user, repository);
			final String words = "Thumbnails of " + usage.files() + (usage.files() == 1 ? " file, " : " files, ")
					+ FileSizes.words(usage.bytes()) + "."
					+ (usage.unused() > 0 ? " " + usage.unused() + " of them for files that are gone." : "");
			modelAndView.addObject("thumbnailSpace", new Space(words, usage.unused() > 0));
		} catch (final NotVisibleException e) {
			// only with the whole repository
		}
	}
}
