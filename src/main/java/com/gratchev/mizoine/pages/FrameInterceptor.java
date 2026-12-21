package com.gratchev.mizoine.pages;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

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

	private static final String UPLOAD_LINKS = "/.upload/";

	private final RepositoryFiles files;
	private final RepositoryBadges badges;

	FrameInterceptor(final RepositoryFiles files, final RepositoryBadges badges) {
		this.files = files;
		this.badges = badges;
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
			return new Frame(user, error ? List.of() : global(segments), "/.search", null, null, List.of());
		}
		final String root = Frame.root(repository.get().name());
		final List<Frame.Crumb> crumbs = new ArrayList<>(List.of(new Frame.Crumb(repository.get().name(), root, null)));
		if (!error) {
			crumbs.addAll(below(repository.get().name(), root, segments.subList(1, segments.size()), path.endsWith("/")));
		}
		final Frame.GitLink gitLink = badges.git(repository.get()).orElse(null);
		return new Frame(user, crumbs, root + ".search", gitLink, badges.inbox(user, repository.get().name()).orElse(null),
				pages(root, gitLink));
	}

	/** Step 94 (D125), f23 (D2): the repository's pages for the menu: Git only with Git access (as its link). */
	private static List<Frame.PageLink> pages(final String root, final Frame.GitLink gitLink) {
		final List<Frame.PageLink> pages = new ArrayList<>(List.of(
				new Frame.PageLink("Search", root + ".search", "fa-magnifying-glass"),
				new Frame.PageLink("Search index", root + ".search/index", "fa-database"),
				new Frame.PageLink("Tags", root + ".tags/", "fa-tags")));
		if (gitLink != null) {
			pages.add(new Frame.PageLink("Git", gitLink.href(), "fa-code-branch"));
		}
		return pages;
	}

	/** {@code /.search} and {@code /.search/index}: the search of all repositories. */
	private static List<Frame.Crumb> global(final List<String> segments) {
		return segments.isEmpty() || !".search".equals(segments.getFirst()) ? List.of()
				: below("all repositories", "/", segments, false);
	}

	/**
	 * The steps below {@code base}, each ending as its URL does: folders with '/', the last one as the URL ends.
	 *
	 * @param place whose pages they are, in words: the repository's name, or all repositories
	 */
	private static List<Frame.Crumb> below(final String place, final String base, final List<String> segments, final boolean folder) {
		final List<Frame.Crumb> crumbs = new ArrayList<>();
		String href = base;
		for (int i = 0; i < segments.size(); i++) {
			final boolean last = i == segments.size() - 1;
			final String step = href + encode(segments.get(i));
			href = step + (last && !folder ? "" : "/");
			crumbs.add(new Frame.Crumb(segments.get(i), switch (segments.getFirst()) {
				// the search page is .search without '/', also when the index below it is shown
				case ".search" -> step;
				// the steps of a diff (f22) have no pages of their own, and the file's may be of its staged side only
				case ".git" -> base + ".git/";
				default -> href;
			}, system(place, segments.subList(0, i + 1))));
		}
		return crumbs;
	}

	/**
	 * f23 (D3): what the system page at this way below the repository is, in words; null for a folder or file. Its first
	 * step tells: a name with a dot in front is hidden, so no folder can have it. (The tags file {@code .tags} is a
	 * download, never a page with a frame.)
	 */
	private static String system(final String place, final List<String> way) {
		final boolean itself = way.size() == 1;
		return switch (way.getFirst()) {
			case ".git" -> itself ? "Git page of " + place : changes(place, way.subList(2, way.size()));
			case ".search" -> (itself ? "Search page of " : "Search index of ") + place;
			case ".tags" -> "Tags page of " + place;
			case ".mail" -> "Mail page of " + place;
			default -> null;
		};
	}

	/** The way {@code .git/diff/…} to the changes of one file (f22): of the repository, its folder, the file. */
	private static String changes(final String place, final List<String> path) {
		return "Changes in " + (path.isEmpty() ? place : String.join("/", path));
	}

	private static List<String> segments(final String path) {
		return Arrays.stream(path.split("/")).filter(segment -> !segment.isEmpty())
				.map(segment -> UriUtils.decode(segment, StandardCharsets.UTF_8)).toList();
	}

	private static String encode(final String segment) {
		return UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8);
	}
}
