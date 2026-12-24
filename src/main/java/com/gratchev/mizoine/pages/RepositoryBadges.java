package com.gratchev.mizoine.pages;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.gratchev.mizoine.git.GitCommands;
import com.gratchev.mizoine.git.GitException;
import com.gratchev.mizoine.git.GitStatus;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFiles;

/**
 * A repository's Git link with its number of changes (step 36a) and its inbox with its number of items (step 81), each
 * only where the user may use it: in the frame of its pages and on its card on the start page (step 97).
 */
@Component
public class RepositoryBadges {

	private static final Logger log = LoggerFactory.getLogger(RepositoryBadges.class);
	/** The number of changes is an extra on every page: no page waits long for it. */
	private static final Duration PATIENCE = Duration.ofSeconds(2);

	private final GitCommands git;
	private final Inbox inbox;

	RepositoryBadges(final GitCommands git, final Inbox inbox) {
		this.git = git.within(PATIENCE);
		this.inbox = inbox;
	}

	/** Only with Git access; without a number if the repository is no Git working tree, or Git fails or takes long. */
	public Optional<Frame.GitLink> git(final RepositoryFiles.Visible repository) {
		return repository.gitRoot().map(gitRoot -> new Frame.GitLink(Frame.root(repository.name()) + ".git/",
				changes(repository.name(), gitRoot)));
	}

	/** @return null for no number */
	private Integer changes(final String repository, final Path gitRoot) {
		try {
			return git.status(gitRoot).map(GitStatus::changes).map(List::size).orElse(null);
		} catch (final GitException e) {
			log.warn("No number of changes at the Git link of {}: {}", repository, e.getMessage());
			return null;
		}
	}

	/** Only where the user may write in the inbox (D108). */
	public Optional<Frame.InboxLink> inbox(final String user, final String repository) {
		return inbox.find(user, repository).map(found -> new Frame.InboxLink(found.url(), found.items()));
	}
}
