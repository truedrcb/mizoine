package com.gratchev.mizoine.pages;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitStatus;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFiles;

/**
 * A repository's Git link with its number of changes (step 36a) and its inbox with its number of items (step 81), each
 * only where the user may use it: in the frame of its pages and on its card on the start page (step 97).
 */
@Component
public class RepositoryBadges {

	private final GitCommands git;
	private final Inbox inbox;

	RepositoryBadges(final GitCommands git, final Inbox inbox) {
		this.git = git;
		this.inbox = inbox;
	}

	/** Only with Git access; without a number if the repository is no Git working tree. */
	public Optional<Frame.GitLink> git(final RepositoryFiles.Visible repository) {
		return repository.gitRoot().map(gitRoot -> new Frame.GitLink(Frame.root(repository.name()) + ".git/",
				git.status(gitRoot).map(GitStatus::changes).map(List::size).orElse(null)));
	}

	/** Only where the user may write in the inbox (D108). */
	public Optional<Frame.InboxLink> inbox(final String user, final String repository) {
		return inbox.find(user, repository).map(found -> new Frame.InboxLink(found.url(), found.items()));
	}
}
