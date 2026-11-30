package com.gratchev.mizoine.pages;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitStatus;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFiles;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Step 36a (D90): puts the {@link Frame} into every server page's model, so that no controller builds it. The place
 * comes from the URL; a repository is named only if the user may see it (D2), and on an error page only the
 * repository, never the rest of the requested path (D91).
 */
@Component
class FrameInterceptor implements HandlerInterceptor {

	/** The technical pages directly below a repository (or below {@code /}), by their name in the URL. */
	private static final Map<String, String> TECHNICAL = Map.of(".search", "Search", ".git", "Git", ".tags", "Tags");
	private static final String UPLOAD_LINKS = "/.upload/";

	private final RepositoryFiles files;
	private final GitCommands git;
	private final Inbox inbox;

	FrameInterceptor(final RepositoryFiles files, final GitCommands git, final Inbox inbox) {
		this.files = files;
		this.git = git;
		this.inbox = inbox;
	}

	@Override
	public void postHandle(final HttpServletRequest request, final HttpServletResponse response, final Object handler,
			final ModelAndView page) {
		if (page == null || page.getViewName() == null || page.getViewName().startsWith("redirect:")) {
			return;
		}
		final Object failed = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
		final String path = failed != null ? (String) failed : request.getRequestURI();
		// an upload link's page is for a person without login: no way into Mizoine from there
		if (!path.startsWith(UPLOAD_LINKS)) {
			page.addObject("frame", frame(user(), path, failed != null));
		}
	}

	private static String user() {
		final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication == null || authentication instanceof AnonymousAuthenticationToken || !authentication.isAuthenticated()
				? null : authentication.getName();
	}

	Frame frame(final String user, final String path, final boolean error) {
		final List<String> segments = segments(path);
		final Optional<RepositoryFiles.Visible> repository = user == null || segments.isEmpty() ? Optional.empty()
				: files.visible(user, segments.getFirst());
		if (repository.isEmpty()) {
			return new Frame(user, error ? List.of() : global(segments), "/.search", null, null);
		}
		final String root = "/" + encode(repository.get().name()) + "/";
		final List<Frame.Crumb> crumbs = new ArrayList<>(List.of(new Frame.Crumb(repository.get().name(), root)));
		if (!error) {
			crumbs.addAll(below(root, segments.subList(1, segments.size()), path.endsWith("/")));
		}
		return new Frame(user, crumbs, root + ".search", repository.get().gitRoot()
				.map(gitRoot -> new Frame.GitLink(root + ".git/", git.status(gitRoot).map(GitStatus::changes)
						.map(List::size).orElse(null)))
				.orElse(null), inbox.find(user, repository.get().name())
				.map(found -> new Frame.InboxLink(found.url(), found.items())).orElse(null));
	}

	/** {@code /.search} and {@code /.search/index}: the search of all repositories. */
	private static List<Frame.Crumb> global(final List<String> segments) {
		return segments.isEmpty() || !".search".equals(segments.getFirst()) ? List.of()
				: below("/", segments, false);
	}

	/** The steps below {@code base}, each ending as its URL does: folders with '/', the last one as the URL ends. */
	private static List<Frame.Crumb> below(final String base, final List<String> segments, final boolean folder) {
		final List<Frame.Crumb> crumbs = new ArrayList<>();
		String href = base;
		for (int i = 0; i < segments.size(); i++) {
			final boolean last = i == segments.size() - 1;
			final String step = href + encode(segments.get(i));
			href = step + (last && !folder ? "" : "/");
			// the search page is .search without '/', also when the index below it is shown
			crumbs.add(new Frame.Crumb(name(segments, i), i == 0 && ".search".equals(segments.get(i)) ? step : href));
		}
		return crumbs;
	}

	/**
	 * A technical page by its name ({@code .search} → Search, {@code .search/index} → Index), only directly below
	 * the repository. (The tags file {@code .tags} is a download, never a page with a frame.)
	 */
	private static String name(final List<String> segments, final int index) {
		final String segment = segments.get(index);
		if (index == 0 && TECHNICAL.containsKey(segment)) {
			return TECHNICAL.get(segment);
		}
		return index == 1 && ".search".equals(segments.getFirst()) && "index".equals(segment) ? "Index" : segment;
	}

	private static List<String> segments(final String path) {
		return Arrays.stream(path.split("/")).filter(segment -> !segment.isEmpty())
				.map(segment -> UriUtils.decode(segment, StandardCharsets.UTF_8)).toList();
	}

	private static String encode(final String segment) {
		return UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8);
	}
}
