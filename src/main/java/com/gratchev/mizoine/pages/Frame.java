package com.gratchev.mizoine.pages;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.web.util.UriUtils;

/**
 * Step 36a (D90): the top bar of every server page: the place as breadcrumbs, where the search field searches, the
 * Git link with the number of changes, and the user (Log out). Nullable fields, for the templates.
 *
 * @param user the logged-in user; null on an error page without login
 * @param crumbs the way to the place, each a link to its own URL; empty on the start page
 * @param searchUrl the search of this repository, or of all repositories
 * @param git the Git link, where the user has Git access to this repository; else null
 * @param inbox the repository's inbox, where the user may write in it (step 81, D108); else null
 * @param pages the repository's own pages the user may use, for its menu (step 94, D125); empty outside a repository
 */
public record Frame(String user, List<Crumb> crumbs, String searchUrl, GitLink git, InboxLink inbox, List<PageLink> pages) {

	/** One step of the way: a name and its URL (encoded). */
	public record Crumb(String name, String href) {
	}

	/** @param changes the number of changed files; null if the repository is no Git working tree */
	public record GitLink(String href, Integer changes) {

		/** Step 94: what the link's badge counts, in words. */
		public String title() {
			return changes == null ? "Git" : "Git: " + count(changes, "change");
		}
	}

	/** @param items the number of things in the inbox, still to be sorted */
	public record InboxLink(String href, int items) {

		/** Step 94: what the link's badge counts, in words. */
		public String title() {
			return "Inbox: " + count(items, "item") + " to sort";
		}
	}

	/** Step 94 (D125): one of a repository's pages in its menu, with its icon (a Font Awesome name). */
	public record PageLink(String name, String href, String icon) {
	}

	/** A repository's root URL: its name, encoded. */
	static String root(final String repository) {
		return "/" + UriUtils.encodePathSegment(repository, StandardCharsets.UTF_8) + "/";
	}

	private static String count(final int number, final String thing) {
		return number + " " + thing + (number == 1 ? "" : "s");
	}
}
