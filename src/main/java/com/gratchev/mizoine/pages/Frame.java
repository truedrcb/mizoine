package com.gratchev.mizoine.pages;

import java.util.List;

/**
 * Step 36a (D90): the top bar of every server page: the place as breadcrumbs, where the search field searches, the
 * Git link with the number of changes, and the user (Log out). Nullable fields, for the templates.
 *
 * @param user the logged-in user; null on an error page without login
 * @param crumbs the way to the place, each a link to its own URL; empty on the start page
 * @param searchUrl the search of this repository, or of all repositories
 * @param git the Git link, where the user has Git access to this repository; else null
 * @param inbox the repository's inbox, where the user may write in it (step 81, D108); else null
 */
public record Frame(String user, List<Crumb> crumbs, String searchUrl, GitLink git, InboxLink inbox) {

	/** One step of the way: a name and its URL (encoded). */
	public record Crumb(String name, String href) {
	}

	/** @param changes the number of changed files; null if the repository is no Git working tree */
	public record GitLink(String href, Integer changes) {

		public String label() {
			return changes == null ? "Git" : "Git (" + changes + ")";
		}
	}

	/** @param items the number of things in the inbox, still to be sorted */
	public record InboxLink(String href, int items) {

		public String label() {
			return "Inbox (" + items + ")";
		}
	}
}
